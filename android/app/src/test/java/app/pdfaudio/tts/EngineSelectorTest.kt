package app.pdfaudio.tts

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import app.pdfaudio.data.SettingsStore
import app.pdfaudio.lang.AppLanguage
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException

class EngineSelectorTest {
    @get:Rule val tmp = TemporaryFolder()

    private class FakeEngine(override val kind: EngineKind, val voiceList: List<Voice> = emptyList()) : TtsEngine {
        var closed = false
        override suspend fun voices() = voiceList
        override suspend fun synthesizeToWav(text: String, voice: Voice, out: File) {}
        override fun close() { closed = true }
    }

    private val sysFr = Voice("system:fr-fr-x-abc", "fr-fr-x-abc", AppLanguage.FR, EngineKind.SYSTEM)
    private val sysEn = Voice("system:en-us-x-abc", "en-us-x-abc", AppLanguage.EN, EngineKind.SYSTEM)
    private val system = FakeEngine(EngineKind.SYSTEM, listOf(sysEn, sysFr))
    private val kokoro = FakeEngine(EngineKind.KOKORO)
    private var benchmarks = 0

    private fun TestScope.selector(
        pack: PackState = PackState.Ready(File("/pack")),
        rtf: Float = 0.4f,
        factory: (File, AppLanguage) -> TtsEngine = { _, _ -> kokoro },
    ): Pair<EngineSelector, SettingsStore> {
        val settings = SettingsStore(PreferenceDataStoreFactory.create(scope = backgroundScope) { tmp.newFile("s.preferences_pb").also { it.delete() } })
        return EngineSelector(MutableStateFlow(pack), system, factory, { benchmarks++; rtf }, settings) to settings
    }

    @Test fun unsupportedLanguageRoutesToSystem() = runTest {
        val (s, _) = selector()
        assertEquals(system to FallbackReason.LANGUAGE_UNSUPPORTED, s.engineFor(null))
        assertEquals(system to FallbackReason.LANGUAGE_UNSUPPORTED, s.engineFor(AppLanguage.JA))
    }

    @Test fun packMissingRoutesToSystem() = runTest {
        val (s, _) = selector(pack = PackState.NotInstalled)
        assertEquals(system to FallbackReason.PACK_NOT_READY, s.engineFor(AppLanguage.EN))
    }

    @Test fun loadFailureRoutesToSystem() = runTest {
        val (s, _) = selector(factory = { _, _ -> throw IOException("bad model") })
        assertEquals(system to FallbackReason.MODEL_LOAD_FAILED, s.engineFor(AppLanguage.FR))
    }

    @Test fun slowDeviceRoutesToSystem() = runTest {
        val (s, _) = selector(rtf = 1.4f)
        assertEquals(system to FallbackReason.DEVICE_TOO_SLOW, s.engineFor(AppLanguage.EN))
        assertEquals(true, kokoro.closed)
    }

    @Test fun fastDeviceUsesKokoro() = runTest {
        val (s, settings) = selector(rtf = 0.4f)
        val (engine, reason) = s.engineFor(AppLanguage.EN)
        assertSame(kokoro, engine)
        assertNull(reason)
        assertEquals(0.4f, settings.kokoroRtf.first())
    }

    @Test fun benchmarkRunsOnce() = runTest {
        val (s, _) = selector()
        s.engineFor(AppLanguage.EN)
        s.engineFor(AppLanguage.ES)
        assertEquals(1, benchmarks)
    }

    @Test fun switchingLanguageClosesPreviousEngine() = runTest {
        val made = mutableListOf<FakeEngine>()
        val (s, _) = selector(factory = { _, _ -> FakeEngine(EngineKind.KOKORO).also { made += it } })
        s.engineFor(AppLanguage.FR)
        s.engineFor(AppLanguage.FR)
        s.engineFor(AppLanguage.ES)
        assertEquals(2, made.size)
        assertEquals(listOf(true, false), made.map { it.closed })
    }

    @Test fun kokoroVoiceFallsBackToSystemVoiceOfSameLanguage() = runTest {
        val (s, _) = selector(pack = PackState.NotInstalled)
        val siwis = Voice("kokoro:ff_siwis", "ff_siwis", AppLanguage.FR, EngineKind.KOKORO)
        assertEquals(system to sysFr, resolveEngine(siwis, s, system))
    }

    @Test fun kokoroVoiceUsesKokoroWhenAvailable() = runTest {
        val (s, _) = selector()
        val siwis = Voice("kokoro:ff_siwis", "ff_siwis", AppLanguage.FR, EngineKind.KOKORO)
        assertEquals(kokoro to siwis, resolveEngine(siwis, s, system))
    }

    @Test fun systemVoiceUsesSystemEngine() = runTest {
        val (s, _) = selector()
        assertEquals(system to sysEn, resolveEngine(sysEn, s, system))
    }

    @Test fun previewDoesNotLoadKokoro() = runTest {
        var made = 0
        val (s, _) = selector(factory = { _, _ -> made++; kokoro })
        assertEquals(KokoroVoices.forLanguage(AppLanguage.FR) to null, s.preview(AppLanguage.FR))
        assertEquals(0, made)
    }

    @Test fun previewUsesSystemWhenStoredSpeedIsTooSlow() = runTest {
        val (s, settings) = selector()
        settings.setKokoroRtf(1.5f)
        assertEquals(listOf(sysFr) to FallbackReason.DEVICE_TOO_SLOW, s.preview(AppLanguage.FR))
    }

    @Test fun previewUnsupportedLanguageListsSystemVoices() = runTest {
        val (s, _) = selector()
        assertEquals(listOf(sysEn, sysFr) to FallbackReason.LANGUAGE_UNSUPPORTED, s.preview(null))
    }
}
