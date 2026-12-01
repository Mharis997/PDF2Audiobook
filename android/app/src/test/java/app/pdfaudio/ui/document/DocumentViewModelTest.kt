package app.pdfaudio.ui.document

import android.content.Context
import android.net.Uri
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.pdfaudio.data.AppDatabase
import app.pdfaudio.data.SettingsStore
import app.pdfaudio.data.entities.DocumentEntity
import app.pdfaudio.data.jobId
import app.pdfaudio.lang.AppLanguage
import app.pdfaudio.pdf.PdfPasswordRequired
import app.pdfaudio.pdf.ReadResult
import app.pdfaudio.tts.EngineKind
import app.pdfaudio.tts.FallbackReason
import app.pdfaudio.tts.TtsEngine
import app.pdfaudio.tts.Voice
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class DocumentViewModelTest {
    @get:Rule val tmp = TemporaryFolder()
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
    private val doc = DocumentEntity("d1", "file:///x.pdf", "My Book", 3, null, true, 0)
    private val heart = Voice("kokoro:af_heart", "af_heart", AppLanguage.EN, EngineKind.KOKORO)
    private val sysJa = Voice("system:ja-jp-x-a", "ja-jp-x-a", AppLanguage.JA, EngineKind.SYSTEM)
    private val sysEn = Voice("system:en-us-x-a", "en-us-x-a", AppLanguage.EN, EngineKind.SYSTEM)
    private val calls = mutableListOf<String>()

    private class FakeEngine(override val kind: EngineKind, val list: List<Voice>) : TtsEngine {
        override suspend fun voices() = list
        override suspend fun synthesizeToWav(text: String, voice: Voice, out: File) {}
    }

    @Before fun setUp() { Dispatchers.setMain(UnconfinedTestDispatcher()) }
    @After fun tearDown() { Dispatchers.resetMain(); db.close() }

    private suspend fun vm(
        read: suspend (Uri, IntRange, String?, Boolean, (Float) -> Unit) -> ReadResult = { _, _, _, _, _ -> ReadResult("Hello world.", AppLanguage.EN, emptyList(), emptyList()) },
        engine: Pair<TtsEngine, FallbackReason?> = FakeEngine(EngineKind.KOKORO, listOf(heart)) to null,
    ): DocumentViewModel {
        db.documentDao().insert(doc)
        val settings = SettingsStore(PreferenceDataStoreFactory.create { tmp.newFile("s.preferences_pb").also { it.delete() } })
        return DocumentViewModel(
            docId = "d1",
            docs = db.documentDao(),
            read = read,
            countPages = { _, _ -> 3 },
            engineFor = { engine },
            settings = settings,
            textDir = tmp.newFolder(),
            enqueue = { id, _, v, _ -> calls += "enqueue:$id:${v.id}" },
            play = { id, title -> calls += "play:$id:$title" },
            export = { _, _ -> Uri.EMPTY },
        )
    }

    @Test fun passwordErrorSetsNeedsPassword() = runTest {
        val m = vm(read = { _, _, pw, _, _ -> if (pw == "pw") ReadResult("Secret.", AppLanguage.EN, emptyList(), emptyList()) else throw PdfPasswordRequired() })
        val locked = m.state.first { it.needsPassword }
        assertTrue(locked.voices.isEmpty())
        m.submitPassword("pw")
        val s = m.state.first { !it.needsPassword && it.voices.isNotEmpty() }
        assertEquals(heart, s.selectedVoice)
    }

    @Test fun fallbackReasonShownForJapanese() = runTest {
        val m = vm(
            read = { _, _, _, _, _ -> ReadResult("日本語の本です。", AppLanguage.JA, emptyList(), emptyList()) },
            engine = FakeEngine(EngineKind.SYSTEM, listOf(sysEn, sysJa)) to FallbackReason.LANGUAGE_UNSUPPORTED,
        )
        val s = m.state.first { it.voices.isNotEmpty() }
        assertEquals(FallbackReason.LANGUAGE_UNSUPPORTED, s.fallback)
        assertEquals(listOf(sysJa), s.voices)
    }

    @Test fun listenEnqueuesThenPlays() = runTest {
        val m = vm()
        m.state.first { it.selectedVoice != null }
        m.listen()
        m.state.first { calls.size == 2 }
        val id = jobId("d1", heart.id, 0..2)
        assertEquals(listOf("enqueue:$id:${heart.id}", "play:$id:My Book"), calls)
    }

    @Test fun lowConfidencePagesExposed() = runTest {
        val m = vm(read = { _, _, _, _, _ -> ReadResult("Scanned.", AppLanguage.EN, listOf(1), listOf(1)) })
        assertEquals(listOf(1), m.state.first { it.voices.isNotEmpty() }.lowConfidencePages)
    }
}
