package app.pdfaudio.summary

import app.pdfaudio.data.entities.SummaryLength
import app.pdfaudio.data.entities.SummarySource
import app.pdfaudio.lang.AppLanguage

fun interface Summarizer {
    /** [docHash] is DocumentEntity.id. */
    suspend fun summarize(text: String, docHash: String, length: SummaryLength, lang: AppLanguage): SummaryOutcome
}

sealed interface SummaryOutcome {
    data class Ok(val text: String, val source: SummarySource, val remoteId: String?) : SummaryOutcome
    data object NeedsConsent : SummaryOutcome
    data object NeedsInternet : SummaryOutcome
    data object QuotaExhausted : SummaryOutcome
    data object Refused : SummaryOutcome
    data object TooLong : SummaryOutcome
    data class Failed(val message: String) : SummaryOutcome
}
