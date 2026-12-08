package app.pdfaudio.ui.summary

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import app.pdfaudio.data.SettingsStore
import app.pdfaudio.data.entities.SummaryLength
import app.pdfaudio.data.entities.SummarySource
import app.pdfaudio.data.summaryJobId
import app.pdfaudio.lang.AppLanguage
import app.pdfaudio.summary.Summarizer
import app.pdfaudio.summary.SummaryOutcome
import app.pdfaudio.tts.EngineKind
import app.pdfaudio.tts.Voice
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

@OptIn(ExperimentalCoroutinesApi::class)
class SummaryViewModelTest {
    @get:Rule val tmp = TemporaryFolder()
    private val voice = Voice("kokoro:af_heart", "af_heart", AppLanguage.EN, EngineKind.KOKORO)
    private val calls = mutableListOf<String>()
    private var summarizeCalls = 0
    private lateinit var settings: SettingsStore

    @Before fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        settings = SettingsStore(PreferenceDataStoreFactory.create { tmp.newFile("s.preferences_pb").also { it.delete() } })
    }
    @After fun tearDown() = Dispatchers.resetMain()

    private fun vm(summarizer: Summarizer) = SummaryViewModel(
        docId = "d1",
        loadInput = { SummaryInput("Rivers", "Long text about rivers.", AppLanguage.EN) },
        summarizer = { t, h, l, lang -> summarizeCalls++; summarizer.summarize(t, h, l, lang) },
        settings = settings,
        voiceFor = { voice },
        textDir = tmp.newFolder(),
        enqueue = { id, _, v, _ -> calls += "enqueue:$id:${v.id}" },
        play = { id, title -> calls += "play:$id:$title" },
        report = { id, reason -> calls += "report:$id:$reason" },
    )

    private val cloudOk = Summarizer { _, _, _, _ -> SummaryOutcome.Ok("Rivers summary.", SummarySource.CLOUD, "r1") }

    @Test fun usesDefaultLengthFromSettings() = runTest {
        settings.setDefaultSummaryLength(SummaryLength.DETAILED)
        var asked: SummaryLength? = null
        val m = vm { _, _, l, _ -> asked = l; SummaryOutcome.Ok("x", SummarySource.CLOUD, "r1") }
        m.state.first { it.text != null }
        assertEquals(SummaryLength.DETAILED, asked)
    }

    @Test fun consentAcceptedRetriesSummary() = runTest {
        val m = vm { t, h, l, lang -> if (settings.cloudConsent.first()) cloudOk.summarize(t, h, l, lang) else SummaryOutcome.NeedsConsent }
        assertTrue(m.state.first { !it.loading }.needsConsent)
        m.acceptConsent()
        val s = m.state.first { it.text != null }
        assertEquals("Rivers summary.", s.text)
        assertFalse(s.needsConsent)
        assertTrue(settings.cloudConsent.first())
    }

    @Test fun consentDeclinedStaysOnDeviceOnly() = runTest {
        val m = vm { _, _, _, _ -> SummaryOutcome.NeedsConsent }
        m.state.first { it.needsConsent }
        m.declineConsent()
        val s = m.state.first { !it.needsConsent }
        assertFalse(settings.cloudConsent.first())
        assertTrue(s.message!!.contains("on this phone"))
        assertEquals(1, summarizeCalls)
    }

    @Test fun quotaShowsUpsell() = runTest {
        val m = vm { _, _, _, _ -> SummaryOutcome.QuotaExhausted }
        assertTrue(m.state.first { !it.loading && it.message != null }.showUpsell)
    }

    @Test fun listenUsesSummaryJobId() = runTest {
        val m = vm(cloudOk)
        m.state.first { it.text != null }
        m.listen()
        // listen() writes a file on Dispatchers.IO and changes no state, so wait on the calls in real time.
        withContext(Dispatchers.Default) { withTimeout(5_000) { while (calls.size < 2) delay(10) } }
        val id = summaryJobId("r1", voice.id)
        assertEquals(listOf("enqueue:$id:${voice.id}", "play:$id:Rivers (summary)"), calls)
    }

    @Test fun reportCallsBackend() = runTest {
        val m = vm(cloudOk)
        m.state.first { it.text != null }
        m.report("Made things up")
        assertTrue(m.state.first { it.reported }.reported)
        assertEquals(listOf("report:r1:Made things up"), calls)
    }
}
