package app.pdfaudio.summary

import app.pdfaudio.data.entities.SummaryLength
import app.pdfaudio.data.entities.SummarySource
import app.pdfaudio.lang.AppLanguage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import java.io.IOException

/** A callable-function failure; [code] is the Firebase Functions code name (e.g. "RESOURCE_EXHAUSTED"). */
class CallError(val code: String, message: String, val reason: String?) : Exception(message)

class CloudSummarizer(private val call: suspend (Map<String, Any?>) -> Any?) : Summarizer {
    override suspend fun summarize(text: String, docHash: String, length: SummaryLength, lang: AppLanguage): SummaryOutcome {
        val data = mapOf("text" to text, "docHash" to docHash, "length" to length.name.lowercase(), "language" to lang.tag)
        var attempt = 0
        while (true) {
            try {
                val res = call(data) as? Map<*, *> ?: return SummaryOutcome.Failed("Unexpected reply from the server")
                val summary = res["text"] as? String ?: return SummaryOutcome.Failed("Unexpected reply from the server")
                return SummaryOutcome.Ok(summary, SummarySource.CLOUD, res["summaryId"] as? String)
            } catch (e: CallError) {
                when (e.code) {
                    "RESOURCE_EXHAUSTED" -> return SummaryOutcome.QuotaExhausted
                    "ABORTED" -> return if (e.reason == "refusal") SummaryOutcome.Refused else SummaryOutcome.Failed(e.message ?: "Summary failed")
                    "OUT_OF_RANGE" -> return SummaryOutcome.TooLong
                    "UNAVAILABLE", "DEADLINE_EXCEEDED" ->
                        if (attempt == RETRIES) return SummaryOutcome.Failed("The summary service is busy. Try again in a minute.")
                    else -> return SummaryOutcome.Failed(e.message ?: "Summary failed")
                }
            } catch (e: IOException) {
                if (attempt == RETRIES) return SummaryOutcome.NeedsInternet
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) { // e.g. anonymous sign-in disabled or throttled: report, don't crash the screen
                return SummaryOutcome.Failed(e.message ?: "Summary failed")
            }
            delay(2_000L shl attempt) // 2 s, 4 s, 8 s
            attempt++
        }
    }

    private companion object {
        const val RETRIES = 3
    }
}
