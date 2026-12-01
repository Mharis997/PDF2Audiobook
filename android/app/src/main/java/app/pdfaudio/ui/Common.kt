package app.pdfaudio.ui

import androidx.compose.material.icons.materialIcon
import androidx.compose.material.icons.materialPath
import androidx.compose.ui.graphics.vector.ImageVector
import app.pdfaudio.tts.EngineKind
import app.pdfaudio.tts.FallbackReason
import app.pdfaudio.tts.Voice

/** "Heart · US · female" for Kokoro voices; Android's own name for system voices. */
fun voiceLabel(v: Voice): String {
    if (v.engine == EngineKind.SYSTEM) return "${v.name} (phone voice)"
    val (prefix, rest) = v.name.split('_', limit = 2).let { it[0] to it.getOrElse(1) { "" } }
    val accent = when (prefix.first()) { 'a' -> " · US"; 'b' -> " · UK"; else -> "" }
    val gender = if (prefix.getOrNull(1) == 'm') "male" else "female"
    return "${rest.replaceFirstChar { it.uppercase() }}$accent · $gender"
}

fun fallbackText(reason: FallbackReason) = when (reason) {
    FallbackReason.LANGUAGE_UNSUPPORTED -> "Natural voices don't support this language yet, so your phone's built-in voice is used."
    FallbackReason.PACK_NOT_READY -> "Natural voices aren't downloaded yet, so your phone's voice is used. Download them in Settings."
    FallbackReason.DEVICE_TOO_SLOW -> "This phone is too slow for natural voices, so its built-in voice is used."
    FallbackReason.MODEL_LOAD_FAILED -> "Natural voices couldn't start, so your phone's built-in voice is used."
}

// material-icons-core has no Pause icon.
val PauseIcon: ImageVector = materialIcon(name = "Filled.Pause") {
    materialPath {
        moveTo(6f, 19f); horizontalLineToRelative(4f); verticalLineTo(5f); horizontalLineTo(6f); close()
        moveTo(14f, 5f); verticalLineToRelative(14f); horizontalLineToRelative(4f); verticalLineTo(5f); close()
    }
}
