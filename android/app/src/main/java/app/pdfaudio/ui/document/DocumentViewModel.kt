package app.pdfaudio.ui.document

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.pdfaudio.audio.DocumentJob
import app.pdfaudio.data.SettingsStore
import app.pdfaudio.data.daos.DocumentDao
import app.pdfaudio.data.entities.DocumentEntity
import app.pdfaudio.data.jobId
import app.pdfaudio.data.textFileFor
import app.pdfaudio.lang.AppLanguage
import app.pdfaudio.pdf.PdfPasswordRequired
import app.pdfaudio.pdf.ReadResult
import app.pdfaudio.tts.FallbackReason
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

data class DocumentUiState(
    val doc: DocumentEntity? = null,
    val pageRange: IntRange = 0..0,
    val language: AppLanguage? = null,
    val voices: List<Voice> = emptyList(),
    val selectedVoice: Voice? = null,
    val fallback: FallbackReason? = null,
    val reading: Float? = null,
    val lowConfidencePages: List<Int> = emptyList(),
    val needsPassword: Boolean = false,
    val error: String? = null,
    val message: String? = null,
)

class DocumentViewModel(
    private val docId: String,
    private val docs: DocumentDao,
    private val read: suspend (Uri, IntRange, String?, Boolean, (Float) -> Unit) -> ReadResult,
    private val countPages: (Uri, String?) -> Int,
    private val voicesFor: suspend (AppLanguage?) -> Pair<List<Voice>, FallbackReason?>,
    private val settings: SettingsStore,
    private val textDir: File,
    private val enqueue: (DocumentJob) -> Unit,
    private val play: (String, String) -> Unit,
    private val deleteDoc: suspend () -> Unit = {},
) : ViewModel() {
    private val _state = MutableStateFlow(DocumentUiState())
    val state: StateFlow<DocumentUiState> = _state
    private var password: String? = null

    init {
        viewModelScope.launch {
            val doc = docs.get(docId) ?: return@launch _state.update { it.copy(error = "Document not found") }
            _state.update { it.copy(doc = doc, pageRange = 0..maxOf(0, doc.pageCount - 1), language = doc.language?.let(AppLanguage::fromTag)) }
            prepare()
        }
    }

    /** Detects the language from the first pages only (seconds, even for scanned books), then loads voices. */
    private suspend fun prepare() {
        val doc = _state.value.doc ?: return
        val sample = 0..minOf(SAMPLE_PAGES - 1, maxOf(0, doc.pageCount - 1))
        val result = readOrReport(sample) ?: return
        docs.setLanguage(docId, result.language?.tag)
        _state.update { it.copy(language = result.language, lowConfidencePages = result.lowConfidencePages) }
        loadVoices(result.language)
    }

    fun setRange(first: Int, last: Int) {
        val pages = _state.value.doc?.pageCount ?: return
        val from = first.coerceIn(0, maxOf(0, pages - 1))
        _state.update { it.copy(pageRange = from..last.coerceIn(from, maxOf(0, pages - 1))) }
    }

    fun selectVoice(voice: Voice) {
        _state.update { it.copy(selectedVoice = voice) }
        viewModelScope.launch { settings.setVoice(voice.language, voice.id) }
    }

    fun submitPassword(pw: String) {
        password = pw
        viewModelScope.launch {
            val doc = _state.value.doc ?: return@launch
            if (doc.pageCount == 0) {
                val pages = runCatching { withContext(Dispatchers.IO) { countPages(Uri.parse(doc.uri), pw) } }.getOrNull()
                    ?: return@launch _state.update { it.copy(needsPassword = true, error = "Wrong password") }
                docs.setPageCount(docId, pages)
                _state.update { it.copy(doc = doc.copy(pageCount = pages), pageRange = 0..maxOf(0, pages - 1)) }
            }
            prepare()
        }
    }

    /** Reading, OCR and voicing run in a background job; the player starts as soon as the first part is ready. */
    fun listen() {
        val job = job(export = false) ?: return
        enqueue(job)
        play(jobId(docId, job.voiceId!!, job.range), job.title)
    }

    fun exportAudio() {
        enqueue(job(export = true) ?: return)
        _state.update { it.copy(message = "Exporting in the background. The file will appear in Music/PDF Audio.") }
    }

    /** Makes sure the selected pages' text is cached (the summary screen reads it), then continues. */
    fun listenReady(then: () -> Unit) {
        viewModelScope.launch {
            val s = _state.value
            val strip = settings.stripHeaders.first()
            val file = textFileFor(textDir, docId, s.pageRange, strip)
            if (!file.exists()) {
                val result = readOrReport(s.pageRange) ?: return@launch
                withContext(Dispatchers.IO) { textDir.mkdirs(); file.writeText(result.text) }
            }
            then()
        }
    }

    fun delete(then: () -> Unit) {
        viewModelScope.launch { deleteDoc(); then() }
    }

    fun clearMessages() = _state.update { it.copy(message = null, error = null) }

    private fun job(export: Boolean): DocumentJob? {
        val s = _state.value
        val voice = s.selectedVoice ?: return null
        val doc = s.doc ?: return null
        return DocumentJob(docId, s.pageRange, voice.id, password, export, doc.title)
    }

    private suspend fun readOrReport(range: IntRange): ReadResult? {
        val doc = _state.value.doc ?: return null
        _state.update { it.copy(reading = 0f, error = null) }
        return try {
            read(Uri.parse(doc.uri), range, password, settings.stripHeaders.first()) { p -> _state.update { it.copy(reading = p) } }
                .also { _state.update { it.copy(reading = null, needsPassword = false) } }
        } catch (e: PdfPasswordRequired) {
            _state.update { it.copy(reading = null, needsPassword = true, error = if (password != null) "Wrong password" else null) }
            null
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            _state.update { it.copy(reading = null, error = e.message ?: "Couldn't read this PDF") }
            null
        }
    }

    private suspend fun loadVoices(lang: AppLanguage?) {
        val (voices, reason) = try {
            voicesFor(lang)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            return _state.update { it.copy(error = "No speech voice is available. Install a text-to-speech engine in Android settings, or download the natural voices in Settings.") }
        }
        val list = voices.filter { lang == null || it.language == lang }
        val preferred = lang?.let { settings.voiceFor(it).first() }
        _state.update {
            it.copy(voices = list, fallback = reason, selectedVoice = list.firstOrNull { v -> v.id == preferred } ?: list.firstOrNull())
        }
    }

    private companion object {
        const val SAMPLE_PAGES = 5
    }
}
