package app.pdfaudio.ui.summary

import android.app.Activity
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.pdfaudio.data.entities.SummaryLength
import app.pdfaudio.data.entities.SummarySource

const val CONSENT_TEXT = "Text from this PDF is sent to our server and Anthropic to create the summary. It isn't used to train models."

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SummaryScreen(vm: SummaryViewModel, onBack: () -> Unit, onPlayer: () -> Unit, onUpgrade: (Activity) -> Unit) {
    val s by vm.state.collectAsStateWithLifecycle()
    val activity = LocalActivity.current
    var menu by remember { mutableStateOf(false) }
    var reporting by remember { mutableStateOf(false) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Summary") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back") } },
                actions = {
                    if (s.text != null) {
                        IconButton(onClick = { menu = true }) { Icon(Icons.Default.MoreVert, contentDescription = "More options") }
                        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                            DropdownMenuItem(text = { Text("Report this summary") }, enabled = !s.reported, onClick = { menu = false; reporting = true })
                        }
                    }
                },
            )
        },
    ) { padding ->
        Column(
            Modifier.padding(padding).padding(16.dp).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                SummaryLength.entries.forEachIndexed { i, l ->
                    SegmentedButton(
                        selected = l == s.length,
                        onClick = { vm.selectLength(l) },
                        enabled = !s.loading,
                        shape = SegmentedButtonDefaults.itemShape(i, SummaryLength.entries.size),
                    ) { Text(l.name.lowercase().replaceFirstChar { it.uppercase() }) }
                }
            }
            if (s.loading) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    CircularProgressIndicator()
                    Text("Creating summary…")
                }
            }
            s.message?.let { Text(it) }
            if (s.showUpsell && activity != null) Button(onClick = { onUpgrade(activity) }) { Text("Upgrade to Pro") }
            s.text?.let { text ->
                Text(
                    if (s.source == SummarySource.ON_DEVICE) "Made on this phone" else "Made in the cloud",
                    style = MaterialTheme.typography.labelMedium,
                )
                Button(onClick = { vm.listen(); onPlayer() }, modifier = Modifier.fillMaxWidth()) { Text("Listen to summary") }
                Text(text)
            }
        }
    }

    if (s.needsConsent) {
        AlertDialog(
            onDismissRequest = vm::declineConsent,
            title = { Text("Use cloud summaries?") },
            text = { Text(CONSENT_TEXT) },
            confirmButton = { TextButton(onClick = vm::acceptConsent) { Text("Allow") } },
            dismissButton = { TextButton(onClick = vm::declineConsent) { Text("Not now") } },
        )
    }
    if (reporting) {
        var reason by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { reporting = false },
            title = { Text("Report this summary") },
            text = { OutlinedTextField(value = reason, onValueChange = { reason = it.take(500) }, label = { Text("What's wrong?") }) },
            confirmButton = { TextButton(onClick = { vm.report(reason); reporting = false }) { Text("Send") } },
            dismissButton = { TextButton(onClick = { reporting = false }) { Text("Cancel") } },
        )
    }
}
