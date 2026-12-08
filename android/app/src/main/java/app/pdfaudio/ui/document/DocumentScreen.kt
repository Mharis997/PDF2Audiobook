package app.pdfaudio.ui.document

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TextButton
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ExposedDropdownMenu
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedSecureTextField
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.pdfaudio.ui.fallbackText
import app.pdfaudio.ui.voiceLabel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DocumentScreen(vm: DocumentViewModel, onBack: () -> Unit, onPlayer: () -> Unit, onSummarize: (IntRange) -> Unit) {
    val s by vm.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val snackbar = remember { SnackbarHostState() }
    var confirmDelete by remember { mutableStateOf(false) }
    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Delete this document?") },
            text = { Text("Removes it from the library with its generated audio. Your PDF file and exported audio files are kept.") },
            confirmButton = { TextButton(onClick = { confirmDelete = false; vm.delete(onBack) }) { Text("Delete") } },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Cancel") } },
        )
    }
    LaunchedEffect(s.message, s.error) {
        (s.message ?: s.error?.takeIf { !s.needsPassword })?.let { snackbar.showSnackbar(it); vm.clearMessages() }
    }
    fun granted(p: String) = ContextCompat.checkSelfPermission(context, p) == PackageManager.PERMISSION_GRANTED
    // Listening works either way; the permission only makes the progress notification visible.
    val notifyPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { vm.listen(); onPlayer() }
    val storagePermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok -> if (ok) vm.exportAudio() }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(s.doc?.title ?: "") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back") } },
                actions = {
                    IconButton(onClick = { confirmDelete = true }) { Icon(Icons.Default.Delete, contentDescription = "Delete document") }
                },
            )
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        Column(
            Modifier.padding(padding).padding(16.dp).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            s.reading?.let { p ->
                Text("Reading pages… ${(p * 100).toInt()}%")
                LinearProgressIndicator(progress = { p }, modifier = Modifier.fillMaxWidth())
            }
            if (s.needsPassword) {
                val pw = rememberTextFieldState()
                Text("This PDF is password-protected.")
                OutlinedSecureTextField(
                    state = pw, label = { Text("Password") },
                    isError = s.error != null, supportingText = s.error?.let { { Text(it) } },
                    modifier = Modifier.fillMaxWidth(),
                )
                Button(onClick = { vm.submitPassword(pw.text.toString()) }) { Text("Unlock") }
            }
            s.fallback?.let { Card { Text(fallbackText(it), Modifier.padding(12.dp)) } }
            if (s.lowConfidencePages.isNotEmpty()) {
                Card {
                    Text(
                        "Some scanned pages were hard to read (page ${s.lowConfidencePages.joinToString { "${it + 1}" }}). The audio may contain mistakes.",
                        Modifier.padding(12.dp),
                    )
                }
            }
            s.doc?.takeIf { it.pageCount > 0 }?.let { doc ->
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    PageField("From page", s.pageRange.first + 1, Modifier.weight(1f)) { vm.setRange(it - 1, s.pageRange.last) }
                    PageField("To page", s.pageRange.last + 1, Modifier.weight(1f)) { vm.setRange(s.pageRange.first, it - 1) }
                }
                Text("${doc.pageCount} pages in total", style = MaterialTheme.typography.bodySmall)
            }
            if (s.voices.isNotEmpty()) VoicePicker(s, vm)
            Button(
                onClick = {
                    if (Build.VERSION.SDK_INT >= 33 && !granted(Manifest.permission.POST_NOTIFICATIONS)) {
                        notifyPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
                    } else { vm.listen(); onPlayer() }
                },
                enabled = s.selectedVoice != null && s.reading == null,
                modifier = Modifier.fillMaxWidth(),
            ) { Text("Listen") }
            OutlinedButton(
                onClick = {
                    if (Build.VERSION.SDK_INT < 29 && !granted(Manifest.permission.WRITE_EXTERNAL_STORAGE)) {
                        storagePermission.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
                    } else vm.exportAudio()
                },
                enabled = s.selectedVoice != null && s.reading == null,
                modifier = Modifier.fillMaxWidth(),
            ) { Text("Export audio file") }
            OutlinedButton(
                onClick = { vm.listenReady { onSummarize(s.pageRange) } },
                enabled = s.reading == null && !s.needsPassword && s.doc != null,
                modifier = Modifier.fillMaxWidth(),
            ) { Text("Summarize") }
        }
    }
}

@Composable
private fun PageField(label: String, value: Int, modifier: Modifier, onChange: (Int) -> Unit) {
    var text by remember(value) { mutableStateOf(value.toString()) }
    OutlinedTextField(
        value = text,
        onValueChange = { t -> text = t.filter(Char::isDigit).take(5); text.toIntOrNull()?.let(onChange) },
        label = { Text(label) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        modifier = modifier,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun VoicePicker(s: DocumentUiState, vm: DocumentViewModel) {
    var open by remember { mutableStateOf(false) }
    ExposedDropdownMenuBox(expanded = open, onExpandedChange = { open = it }) {
        OutlinedTextField(
            value = s.selectedVoice?.let(::voiceLabel) ?: "",
            onValueChange = {},
            readOnly = true,
            label = { Text("Voice") },
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = open) },
            modifier = Modifier.menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable).fillMaxWidth(),
        )
        ExposedDropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            s.voices.forEach { v ->
                DropdownMenuItem(text = { Text(voiceLabel(v)) }, onClick = { vm.selectVoice(v); open = false })
            }
        }
    }
}
