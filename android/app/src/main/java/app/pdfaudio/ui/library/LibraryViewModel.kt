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

class LibraryViewModel(private val repo: DocumentRepository) : ViewModel() {
    val documents: StateFlow<List<DocumentEntity>> = repo.documents.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val error = MutableStateFlow<String?>(null)

    init {
        viewModelScope.launch { repo.refreshAvailability() }
    }

    fun import(uri: Uri, onImported: (DocumentEntity) -> Unit) {
        viewModelScope.launch {
            runCatching { repo.import(uri) }
                .onSuccess(onImported)
                .onFailure { error.value = "Couldn't open this file" }
        }
    }
}
