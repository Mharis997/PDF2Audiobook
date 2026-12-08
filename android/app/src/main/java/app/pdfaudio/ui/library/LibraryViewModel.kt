package app.pdfaudio.ui.library

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.pdfaudio.data.DocumentRepository
import app.pdfaudio.data.entities.DocumentEntity
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class LibraryViewModel(
    private val repo: DocumentRepository,
    private val isPro: StateFlow<Boolean>,
    private val batchExport: (List<String>) -> Unit,
) : ViewModel() {
    val documents: StateFlow<List<DocumentEntity>> = repo.documents.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val error = MutableStateFlow<String?>(null)
    val showUpsell = MutableStateFlow(false)

    init {
        viewModelScope.launch { repo.refreshAvailability() }
    }

    /** Batch export is a Pro feature. */
    fun exportAll(docIds: List<String>) {
        if (!isPro.value) showUpsell.value = true else batchExport(docIds)
    }

    fun import(uri: Uri, onImported: (DocumentEntity) -> Unit) {
        viewModelScope.launch {
            runCatching { repo.import(uri) }
                .onSuccess(onImported)
                .onFailure { error.value = "Couldn't open this file" }
        }
    }
}
