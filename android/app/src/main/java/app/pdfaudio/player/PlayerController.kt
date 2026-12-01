package app.pdfaudio.player

import android.content.ComponentName
import android.content.Context
import android.net.Uri
import androidx.core.content.ContextCompat
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import app.pdfaudio.data.SettingsStore
import app.pdfaudio.data.daos.ChunkDao
import app.pdfaudio.data.entities.ChunkEntity
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import java.io.File
import kotlin.coroutines.resume

data class PlayerUiState(
    val jobId: String? = null,
    val title: String? = null,
    val currentChunk: Int = 0,
    val isPlaying: Boolean = false,
    val positionMs: Long = 0,
    val generatedChunks: Int = 0,
    val totalChunks: Int = 0,
    /** Playback reached the last generated chunk while more are still being generated. */
    val waitingForAudio: Boolean = false,
)

/** Files to append so the playlist grows only through contiguous finished chunks (never skips a gap). */
fun syncPlaylist(current: List<String>, done: List<ChunkEntity>): List<String> {
    val byIndex = done.associateBy { it.index }
    val out = mutableListOf<String>()
    var i = current.size
    while (true) {
        val c = byIndex[i]?.takeIf { it.done && it.file != null } ?: break
        out += c.file!!
        i++
    }
    return out
}

/** App-scoped bridge from chunk generation to the playback service. Call from the main thread. */
class PlayerController(
    private val context: Context,
    private val chunks: ChunkDao,
    private val settings: SettingsStore,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val _state = MutableStateFlow(PlayerUiState())
    val state: StateFlow<PlayerUiState> = _state
    private var controller: MediaController? = null
    private var watch: Job? = null
    private val playlist = mutableListOf<String>()

    private suspend fun controller(): MediaController = controller ?: run {
        val future: ListenableFuture<MediaController> = MediaController.Builder(
            context, SessionToken(context, ComponentName(context, PlaybackService::class.java)),
        ).buildAsync()
        suspendCancellableCoroutine { cont ->
            future.addListener({ cont.resume(future.get()) }, ContextCompat.getMainExecutor(context))
        }.also { c ->
            controller = c
            c.addListener(object : Player.Listener {
                override fun onEvents(player: Player, events: Player.Events) = refresh()
            })
            scope.launch { // position ticker for the UI
                while (isActive) { refresh(); delay(500) }
            }
        }
    }

    fun play(jobId: String, title: String) {
        watch?.cancel()
        watch = scope.launch {
            val c = controller()
            c.playbackParameters = PlaybackParameters(settings.speed.first(), settings.pitch.first())
            if (_state.value.jobId != jobId) {
                c.clearMediaItems()
                playlist.clear()
                _state.value = PlayerUiState(jobId = jobId, title = title)
            }
            chunks.observe(jobId).collect { list ->
                val add = syncPlaylist(playlist, list)
                if (add.isNotEmpty()) {
                    val wasEnded = c.playbackState == Player.STATE_ENDED
                    c.addMediaItems(add.mapIndexed { k, f -> item(f, title, playlist.size + k + 1) })
                    playlist += add
                    if (c.mediaItemCount == add.size) { c.prepare(); c.play() }
                    else if (wasEnded) { c.seekTo(c.currentMediaItemIndex + 1, 0); c.play() }
                }
                _state.update { it.copy(generatedChunks = list.count { ch -> ch.done }, totalChunks = list.size) }
                refresh()
            }
        }
    }

    fun togglePause() = scope.launch { controller().run { if (isPlaying) pause() else play() } }

    fun seekTo(positionMs: Long) = scope.launch { controller().seekTo(positionMs) }

    fun skip(delta: Int) = scope.launch { controller().run { if (delta > 0) seekToNextMediaItem() else seekToPreviousMediaItem() } }

    fun setSpeed(speed: Float) = scope.launch {
        settings.setSpeed(speed)
        controller().run { playbackParameters = playbackParameters.withSpeed(settings.speed.first()) }
    }

    fun setPitch(pitch: Float) = scope.launch {
        settings.setPitch(pitch)
        controller().run { playbackParameters = PlaybackParameters(playbackParameters.speed, settings.pitch.first()) }
    }

    private fun refresh() {
        val c = controller ?: return
        _state.update {
            it.copy(
                isPlaying = c.isPlaying,
                positionMs = c.currentPosition,
                currentChunk = c.currentMediaItemIndex,
                waitingForAudio = c.playbackState == Player.STATE_ENDED && it.generatedChunks < it.totalChunks,
            )
        }
    }

    private fun item(file: String, title: String, part: Int) = MediaItem.Builder()
        .setUri(Uri.fromFile(File(file)))
        .setMediaId(file)
        .setMediaMetadata(MediaMetadata.Builder().setTitle(title).setSubtitle("Part $part").build())
        .build()
}
