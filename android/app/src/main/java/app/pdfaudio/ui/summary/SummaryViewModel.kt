package app.pdfaudio.ui.summary

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.pdfaudio.data.SettingsStore
import app.pdfaudio.data.entities.SummaryLength
import app.pdfaudio.data.entities.SummarySource
import app.pdfaudio.data.summaryJobId
import app.pdfaudio.lang.AppLanguage
import app.pdfaudio.summary.Summarizer
import app.pdfaudio.summary.SummaryOutcome
import app.pdfaudio.summary.SummaryRouter
import app.pdfaudio.tts.Voice
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

data class SummaryInput(val title: String, val text: String, val language: AppLanguage?)

data class SummaryUiState(
    val length: SummaryLength = SummaryLength.MEDIUM,
    val loading: Boolean = true,
    val text: String? = null,
    val source: SummarySource? = null,
    val summaryId: String? = null,
    val needsConsent: Boolean = false,
    val showUpsell: Boolean = false,
    val message: String? = null,
    val reported: Boolean = false,
)

class SummaryViewModel(
    private val docId: String,
    private val loadInput: suspend () -> SummaryInput?,
    private val summarizer: Summarizer,
    private val settings: SettingsStore,
    private val voiceFor: suspend (AppLanguage) -> Voice?,
    private val textDir: File,
    private val enqueue: (String, File, Voice, AppLanguage?) -> Unit,
    private val play: (String, String) -> Unit,
    private val report: suspend (String, String) -> Unit,
) : ViewModel() {
    private val _state = MutableStateFlow(SummaryUiState())
    val state: StateFlow<SummaryUiState> = _state
    private var input: SummaryInput? = null

    init {
        viewModelScope.launch {
            _state.update { it.copy(length = settings.defaultSummaryLength.first()) }
            run()
        }
    }

    fun selectLength(length: SummaryLength) {
        if (length == _state.value.length && _state.value.text != null) return
        _state.update { it.copy(length = length) }
        viewModelScope.launch { run() }
    }

    fun acceptConsent() {
        viewModelScope.launch {
            settings.setCloudConsent(true)
            run()
        }
    }

    fun declineConsent() = _state.update {
        it.copy(needsConsent = false, message = "Cloud summaries are off. Short summaries of short English or Japanese documents can still be made on this phone.")
    }

    fun listen() {
        viewModelScope.launch {
            val s = _state.value
            val text = s.text ?: return@launch
            val id = s.summaryId ?: return@launch
            val lang = input?.language ?: AppLanguage.EN
            val voice = voiceFor(lang) ?: return@launch _state.update { it.copy(message = "No voice is available for this language.") }
            val file = File(textDir, "summary-$id.txt")
            withContext(Dispatchers.IO) { textDir.mkdirs(); file.writeText(text) }
            val jobId = summaryJobId(id, voice.id)
            enqueue(jobId, file, voice, lang)
            play(jobId, "${input?.title} (summary)")
        }
    }

    fun report(reason: String) {
        viewModelScope.launch {
            val id = _state.value.summaryId ?: return@launch
            try {
                report(id, reason)
                _state.update { it.copy(reported = true, message = "Thanks. We'll review this summary.") }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                _state.update { it.copy(message = "Couldn't send the report. Try again later.") }
            }
        }
    }

    private suspend fun run() {
        val inp = input ?: loadInput()?.also { input = it }
            ?: return _state.update { it.copy(loading = false, message = "Open the document first so its text can be read.") }
        _state.update { it.copy(loading = true, text = null, message = null, needsConsent = false, showUpsell = false, reported = false) }
        val length = _state.value.length
        val lang = inp.language ?: AppLanguage.EN
        val out = summarizer.summarize(inp.text, docId, length, lang)
        _state.update {
            when (out) {
                is SummaryOutcome.Ok -> it.copy(loading = false, text = out.text, source = out.source, summaryId = SummaryRouter.summaryKey(out.remoteId, docId, length, lang))
                SummaryOutcome.NeedsConsent -> it.copy(loading = false, needsConsent = true)
                SummaryOutcome.NeedsInternet -> it.copy(loading = false, message = "Connect to the internet to create this summary.")
                SummaryOutcome.QuotaExhausted -> it.copy(loading = false, showUpsell = true, message = "You've used this month's free cloud summaries.")
                SummaryOutcome.Refused -> it.copy(loading = false, message = "This document can't be summarized.")
                SummaryOutcome.TooLong -> it.copy(loading = false, message = "This document is too long to summarize in one go. Choose fewer pages.")
                is SummaryOutcome.Failed -> it.copy(loading = false, message = out.message)
            }
        }
    }
}
