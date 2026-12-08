package app.pdfaudio.ui.player

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.pdfaudio.data.SettingsStore
import app.pdfaudio.player.PlayerController
import app.pdfaudio.ui.PauseIcon

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlayerScreen(player: PlayerController, settings: SettingsStore, onBack: () -> Unit) {
    val s by player.state.collectAsStateWithLifecycle()
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(s.title ?: "Now playing") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back") } },
            )
        },
    ) { padding ->
        Column(Modifier.padding(padding).padding(16.dp), verticalArrangement = Arrangement.spacedBy(20.dp)) {
            if (s.jobId == null) {
                Text("Nothing playing yet. Open a PDF and tap Listen.")
                return@Column
            }
            if (s.totalChunks > 0) Text("Part ${s.currentChunk + 1} of ${s.totalChunks}", style = MaterialTheme.typography.titleMedium)
            if (s.generatedChunks < s.totalChunks) Text("Creating audio: ${s.generatedChunks} of ${s.totalChunks} parts ready")
            s.error?.let { Text("Couldn't create the audio: $it", color = MaterialTheme.colorScheme.error) }
            if (s.waitingForAudio && s.error == null) Text("Waiting for the next part to be created…")
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { player.skip(-1) }) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = "Previous part") }
                FilledIconButton(onClick = { player.togglePause() }) {
                    Icon(if (s.isPlaying) PauseIcon else Icons.Default.PlayArrow, contentDescription = if (s.isPlaying) "Pause" else "Play")
                }
                IconButton(onClick = { player.skip(1) }) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = "Next part") }
            }
            val savedSpeed by settings.speed.collectAsStateWithLifecycle(1f)
            val savedPitch by settings.pitch.collectAsStateWithLifecycle(1f)
            SettingSlider("Speed", savedSpeed, 0.5f..3.0f, steps = 9) { player.setSpeed(it) }
            SettingSlider("Pitch", savedPitch, 0.5f..2.0f, steps = 5) { player.setPitch(it) }
        }
    }
}

@Composable
private fun SettingSlider(label: String, saved: Float, range: ClosedFloatingPointRange<Float>, steps: Int, onDone: (Float) -> Unit) {
    val state = remember(saved) { SliderState(saved, steps, range) }
    Column {
        Text("$label ${"%.2f".format(state.value)}×")
        Slider(state = state, onValueChange = { state.value = it }, onValueChangeFinished = { onDone(state.value) })
    }
}
