package app.pdfaudio.tts

import android.content.Context
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.IntentSenderRequest
import com.google.android.play.core.assetpacks.AssetPackManager
import com.google.android.play.core.assetpacks.AssetPackManagerFactory
import com.google.android.play.core.assetpacks.AssetPackStateUpdateListener
import com.google.android.play.core.assetpacks.model.AssetPackStatus
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.io.File

sealed interface PackState {
    data object NotInstalled : PackState
    data class Downloading(val fraction: Float) : PackState
    data class Ready(val dir: File) : PackState
    data class Failed(val reason: String) : PackState
    data object NeedsWifiConfirmation : PackState
}

/** The Kokoro model ships as the on-demand Play asset pack "voicepack" (works for Play installs and bundletool --local-testing). */
class VoicePackManager(
    context: Context,
    private val manager: AssetPackManager = AssetPackManagerFactory.getInstance(context.applicationContext),
) {
    private val _state = MutableStateFlow(
        manager.getPackLocation(PACK)?.assetsPath()?.let { PackState.Ready(File(it, DIR)) } ?: PackState.NotInstalled
    )
    val state: StateFlow<PackState> = _state

    private val listener = AssetPackStateUpdateListener { s ->
        if (s.name() == PACK) {
            _state.value = toPackState(
                s.status(), s.bytesDownloaded(), s.totalBytesToDownload(), s.errorCode(),
                manager.getPackLocation(PACK)?.assetsPath(),
            )
        }
    }

    init {
        manager.registerListener(listener)
    }

    fun request() {
        manager.fetch(listOf(PACK))
    }

    /** Asks the user to allow a large download over mobile data. */
    fun confirm(launcher: ActivityResultLauncher<IntentSenderRequest>) {
        manager.showConfirmationDialog(launcher)
    }

    companion object {
        const val PACK = "voicepack"
        private const val DIR = "kokoro"

        fun toPackState(status: Int, downloaded: Long, total: Long, errorCode: Int, assetsPath: String?): PackState = when (status) {
            AssetPackStatus.COMPLETED -> assetsPath?.let { PackState.Ready(File(it, DIR)) } ?: PackState.NotInstalled
            AssetPackStatus.PENDING, AssetPackStatus.DOWNLOADING, AssetPackStatus.TRANSFERRING ->
                PackState.Downloading(if (total > 0) downloaded.toFloat() / total else 0f)
            AssetPackStatus.WAITING_FOR_WIFI, AssetPackStatus.REQUIRES_USER_CONFIRMATION -> PackState.NeedsWifiConfirmation
            AssetPackStatus.FAILED -> PackState.Failed("Voice download failed (error $errorCode)")
            else -> PackState.NotInstalled
        }
    }
}
