package app.pdfaudio.ui.library

import android.app.Activity
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.TextButton
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LibraryScreen(vm: LibraryViewModel, onOpen: (String) -> Unit, onPlayer: () -> Unit, onSettings: () -> Unit, onUpgrade: (Activity) -> Unit) {
    val docs by vm.documents.collectAsStateWithLifecycle()
    val error by vm.error.collectAsStateWithLifecycle()
    val upsell by vm.showUpsell.collectAsStateWithLifecycle()
    val activity = LocalActivity.current
    var selecting by remember { mutableStateOf(false) }
    val selected = remember { mutableStateListOf<String>() }
    val snackbar = remember { SnackbarHostState() }
    LaunchedEffect(error) { error?.let { snackbar.showSnackbar(it); vm.error.value = null } }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let { vm.import(it) { doc -> onOpen(doc.id) } }
    }
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("PDF Audio") },
                actions = {
                    if (selecting) {
                        TextButton(onClick = { vm.exportAll(selected.toList()); selecting = false; selected.clear() }, enabled = selected.isNotEmpty()) {
                            Text("Export ${selected.size}")
                        }
                        TextButton(onClick = { selecting = false; selected.clear() }) { Text("Cancel") }
                    } else if (docs.size > 1) {
                        TextButton(onClick = { selecting = true }) { Text("Select") }
                    }
                    IconButton(onClick = onPlayer) { Icon(Icons.Default.PlayArrow, contentDescription = "Now playing") }
                    IconButton(onClick = onSettings) { Icon(Icons.Default.Settings, contentDescription = "Settings") }
                },
            )
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { picker.launch(arrayOf("application/pdf")) },
                icon = { Icon(Icons.Default.Add, contentDescription = null) },
                text = { Text("Open PDF") },
            )
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        if (upsell) {
            AlertDialog(
                onDismissRequest = { vm.showUpsell.value = false },
                title = { Text("Batch export is part of Pro") },
                text = { Text("Pro exports several PDFs at once and allows up to 100 cloud summaries a month.") },
                confirmButton = { TextButton(onClick = { vm.showUpsell.value = false; activity?.let(onUpgrade) }) { Text("Get Pro") } },
                dismissButton = { TextButton(onClick = { vm.showUpsell.value = false }) { Text("Not now") } },
            )
        }
        if (docs.isEmpty()) {
            Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                Text("Open a PDF to start listening.")
            }
        } else {
            LazyColumn(Modifier.padding(padding)) {
                items(docs, key = { it.id }) { doc ->
                    ListItem(
                        onClick = {
                            if (!selecting) onOpen(doc.id)
                            else if (!selected.remove(doc.id)) selected += doc.id
                        },
                        enabled = doc.available,
                        leadingContent = if (selecting) {
                            { Checkbox(checked = doc.id in selected, onCheckedChange = null) }
                        } else null,
                        supportingContent = {
                            Text(if (doc.available) "${doc.pageCount} pages" else "File no longer available")
                        },
                    ) { Text(doc.title) }
                }
            }
        }
    }
}
