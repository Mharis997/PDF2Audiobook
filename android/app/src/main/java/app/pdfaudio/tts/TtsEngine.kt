package app.pdfaudio.tts

import app.pdfaudio.lang.AppLanguage
import java.io.File

enum class EngineKind { KOKORO, SYSTEM }

/** [id] is "kokoro:<speakerName>" or "system:<android voice name>". */
data class Voice(val id: String, val name: String, val language: AppLanguage, val engine: EngineKind)

interface TtsEngine : AutoCloseable {
    val kind: EngineKind
    suspend fun voices(): List<Voice>

    /** Writes a complete 16-bit mono PCM WAV to [out]. */
    suspend fun synthesizeToWav(text: String, voice: Voice, out: File)

    override fun close() {}
}
