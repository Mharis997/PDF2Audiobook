package app.pdfaudio.summary

import app.pdfaudio.data.entities.SummaryLength
import app.pdfaudio.data.entities.SummarySource
import app.pdfaudio.lang.AppLanguage
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

class CloudSummarizerTest {
    private fun failing(code: String, reason: String? = null) = CloudSummarizer { throw CallError(code, "x", reason) }
    private suspend fun Summarizer.run() = summarize("text", "h".repeat(64), SummaryLength.MEDIUM, AppLanguage.EN)

    @Test fun okMapsResultAndSendsLowercaseLength() = runTest {
        var sent: Map<String, Any?> = emptyMap()
        val s = CloudSummarizer { sent = it; mapOf("summaryId" to "abc_medium_en", "text" to "A summary.", "cached" to false) }
        assertEquals(SummaryOutcome.Ok("A summary.", SummarySource.CLOUD, "abc_medium_en"), s.run())
        assertEquals("medium", sent["length"])
        assertEquals("en", sent["language"])
    }

    @Test fun mapsResourceExhausted() = runTest { assertEquals(SummaryOutcome.QuotaExhausted, failing("RESOURCE_EXHAUSTED").run()) }
    @Test fun mapsAbortedRefusal() = runTest { assertEquals(SummaryOutcome.Refused, failing("ABORTED", "refusal").run()) }
    @Test fun mapsOutOfRangeTooLong() = runTest { assertEquals(SummaryOutcome.TooLong, failing("OUT_OF_RANGE").run()) }
    @Test fun otherErrorsFail() = runTest { assert(failing("INTERNAL").run() is SummaryOutcome.Failed) }

    @Test fun retriesUnavailableThenSucceeds() = runTest {
        var calls = 0
        val s = CloudSummarizer {
            if (++calls < 3) throw CallError("UNAVAILABLE", "busy", null)
            mapOf("summaryId" to "id", "text" to "Done.")
        }
        assertEquals(SummaryOutcome.Ok("Done.", SummarySource.CLOUD, "id"), s.run())
        assertEquals(3, calls)
    }

    @Test fun givesUpAfterFourAttempts() = runTest {
        var calls = 0
        val s = CloudSummarizer { calls++; throw CallError("UNAVAILABLE", "busy", null) }
        assert(s.run() is SummaryOutcome.Failed)
        assertEquals(4, calls)
    }

    @Test fun unexpectedExceptionBecomesFailed() = runTest {
        val s = CloudSummarizer { throw IllegalStateException("anonymous sign-in disabled") }
        assert(s.run() is SummaryOutcome.Failed)
    }
}
