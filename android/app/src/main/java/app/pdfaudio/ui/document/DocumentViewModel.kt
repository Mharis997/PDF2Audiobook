package app.pdfaudio.ui.document

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.pdfaudio.audio.ExportNotReady
import app.pdfaudio.data.SettingsStore
import app.pdfaudio.data.daos.DocumentDao
import app.pdfaudio.data.entities.DocumentEntity
import app.pdfaudio.data.jobId
import app.pdfaudio.data.textFileFor
import app.pdfaudio.lang.AppLanguage
import app.pdfaudio.pdf.PdfPasswordRequired
import app.pdfaudio.pdf.ReadResult
import app.pdfaudio.tts.FallbackReason
import app.pdfaudio.tts.TtsEngine
import app.pdfaudio.tts.Voice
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
    private val engineFor: suspend (AppLanguage?) -> Pair<TtsEngine, FallbackReason?>,
    private val settings: SettingsStore,
    private val textDir: File,
    private val enqueue: (String, File, Voice, AppLanguage?) -> Unit,
    private val play: (String, String) -> Unit,
    private val export: suspend (String, String) -> Uri,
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

    /** Read the selected pages (cached as a text file), then load voices for the detected language. */
    private suspend fun prepare() {
        if (ensureText(_state.value.pageRange) != null) loadVoices(_state.value.language)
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

    fun listen() = withVoiceAndText { id, _ -> play(id, _state.value.doc!!.title) }

    fun exportAudio() = withVoiceAndText { id, _ ->
        try {
            export(id, _state.value.doc!!.title)
            _state.update { it.copy(message = "Saved to Music/PDF Audio") }
        } catch (e: ExportNotReady) {
            _state.update { it.copy(message = "${e.message}. Export again when it's done.") }
        } catch (e: Exception) {
            _state.update { it.copy(error = e.message ?: "Export failed") }
        }
    }

    /** Makes sure the selected pages' text is cached (the summary screen reads it), then continues. */
    fun listenReady(then: () -> Unit) {
        viewModelScope.launch { if (ensureText(_state.value.pageRange) != null) then() }
    }

    fun clearMessages() = _state.update { it.copy(message = null, error = null) }

    private fun withVoiceAndText(then: suspend (String, File) -> Unit) {
        viewModelScope.launch {
            val s = _state.value
            val voice = s.selectedVoice ?: return@launch
            val text = ensureText(s.pageRange) ?: return@launch
            val id = jobId(docId, voice.id, s.pageRange)
            enqueue(id, text, voice, s.language)
            then(id, text)
        }
    }

    private suspend fun ensureText(range: IntRange): File? {
        val doc = _state.value.doc ?: return null
        val strip = settings.stripHeaders.first()
        val file = textFileFor(textDir, docId, range, strip)
        if (file.exists()) return file
        _state.update { it.copy(reading = 0f, error = null) }
        return try {
            val result = read(Uri.parse(doc.uri), range, password, strip) { p -> _state.update { it.copy(reading = p) } }
            withContext(Dispatchers.IO) { textDir.mkdirs(); file.writeText(result.text) }
            docs.setLanguage(docId, result.language?.tag)
            _state.update {
                it.copy(reading = null, needsPassword = false, language = result.language, lowConfidencePages = result.lowConfidencePages)
            }
            file
        } catch (e: PdfPasswordRequired) {
            _state.update { it.copy(reading = null, needsPassword = true, error = if (password != null) "Wrong password" else null) }
            null
        } catch (e: Exception) {
            _state.update { it.copy(reading = null, error = e.message ?: "Couldn't read this PDF") }
            null
        }
    }

    private suspend fun loadVoices(lang: AppLanguage?) {
        val (engine, reason) = engineFor(lang)
        val voices = engine.voices().filter { lang == null || it.language == lang }
        val preferred = lang?.let { settings.voiceFor(it).first() }
        _state.update {
            it.copy(voices = voices, fallback = reason, selectedVoice = voices.firstOrNull { v -> v.id == preferred } ?: voices.firstOrNull())
        }
    }
}
