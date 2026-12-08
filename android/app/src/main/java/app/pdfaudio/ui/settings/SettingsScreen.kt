package app.pdfaudio.ui.settings

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.pdfaudio.billing.BillingRepository
import app.pdfaudio.data.SettingsStore
import app.pdfaudio.data.entities.SummaryLength
import app.pdfaudio.tts.PackState
import app.pdfaudio.tts.VoicePackManager
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(settings: SettingsStore, voicePack: VoicePackManager, billing: BillingRepository, onBack: () -> Unit) {
    val scope = rememberCoroutineScope()
    val pack by voicePack.state.collectAsStateWithLifecycle()
    val strip by settings.stripHeaders.collectAsStateWithLifecycle(true)
    val length by settings.defaultSummaryLength.collectAsStateWithLifecycle(SummaryLength.MEDIUM)
    val consent by settings.cloudConsent.collectAsStateWithLifecycle(false)
    val confirm = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) {}

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Settings") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back") } },
            )
        },
    ) { padding ->
        Column(
            Modifier.padding(padding).padding(16.dp).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            ProSection(billing)
            HorizontalDivider()
            Text("Natural voices", style = MaterialTheme.typography.titleMedium)
            when (val p = pack) {
                PackState.NotInstalled -> {
                    Text("Download the natural voices once (about 160 MB). They then work offline.")
                    Button(onClick = voicePack::request) { Text("Download natural voices") }
                }
                is PackState.Downloading -> {
                    Text("Downloading… ${(p.fraction * 100).toInt()}%")
                    LinearProgressIndicator(progress = { p.fraction }, modifier = Modifier.fillMaxWidth())
                }
                is PackState.Ready -> Text("Natural voices are installed.")
                is PackState.Failed -> {
                    Text(p.reason, color = MaterialTheme.colorScheme.error)
                    Button(onClick = voicePack::request) { Text("Try again") }
                }
                PackState.NeedsWifiConfirmation -> {
                    Text("The download is waiting for Wi-Fi.")
                    Button(onClick = { voicePack.confirm(confirm) }) { Text("Download on mobile data") }
                }
            }
            HorizontalDivider()
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Skip repeated headers and page numbers", Modifier.weight(1f))
                Switch(checked = strip, onCheckedChange = { scope.launch { settings.setStripHeaders(it) } })
            }
            HorizontalDivider()
            Text("Default summary length", style = MaterialTheme.typography.titleMedium)
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                SummaryLength.entries.forEachIndexed { i, l ->
                    SegmentedButton(
                        selected = l == length,
                        onClick = { scope.launch { settings.setDefaultSummaryLength(l) } },
                        shape = SegmentedButtonDefaults.itemShape(i, SummaryLength.entries.size),
                    ) { Text(l.name.lowercase().replaceFirstChar { it.uppercase() }) }
                }
            }
            if (consent) {
                HorizontalDivider()
                Text("Cloud summaries are allowed: document text is sent to our server and Anthropic to create summaries.")
                TextButton(onClick = { scope.launch { settings.setCloudConsent(false) } }) { Text("Stop using cloud summaries") }
            }
        }
    }
}
