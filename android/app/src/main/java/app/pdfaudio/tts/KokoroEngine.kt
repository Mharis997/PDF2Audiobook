package app.pdfaudio.tts

import app.pdfaudio.audio.WavWriter
import app.pdfaudio.lang.AppLanguage
import com.k2fsa.sherpa.onnx.OfflineTts
import com.k2fsa.sherpa.onnx.OfflineTtsConfig
import com.k2fsa.sherpa.onnx.OfflineTtsKokoroModelConfig
import com.k2fsa.sherpa.onnx.OfflineTtsModelConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException

/** One native Kokoro instance for one language; ~200 MB RAM, so callers keep at most one alive. */
class KokoroEngine(packDir: File, private val lang: AppLanguage) : TtsEngine {
    override val kind = EngineKind.KOKORO
    private val tts: OfflineTts

    init {
        val kokoroLang = lang.kokoroLang ?: throw IOException("Kokoro doesn't support ${lang.tag}")
        val required = listOf("model.int8.onnx", "voices.bin", "tokens.txt", "espeak-ng-data")
        required.firstOrNull { !File(packDir, it).exists() }?.let { throw IOException("Voice pack missing $it") }
        fun path(name: String) = File(packDir, name).absolutePath
        // EN: misaki lexicon first, espeak for unknown words; ZH: lexicons only; others: espeak.
        val lexicon = when (lang) {
            AppLanguage.EN -> path("lexicon-us-en.txt")
            AppLanguage.ZH -> "${path("lexicon-us-en.txt")},${path("lexicon-zh.txt")}"
            else -> ""
        }
        tts = OfflineTts(
            null, // null asset manager: paths are on the filesystem (asset pack location)
            OfflineTtsConfig(
                model = OfflineTtsModelConfig(
                    kokoro = OfflineTtsKokoroModelConfig(
                        model = path("model.int8.onnx"),
                        voices = path("voices.bin"),
                        tokens = path("tokens.txt"),
                        dataDir = path("espeak-ng-data"),
                        lexicon = lexicon,
                        lang = kokoroLang,
                    ),
                    numThreads = minOf(4, Runtime.getRuntime().availableProcessors()),
                ),
                ruleFsts = if (lang == AppLanguage.ZH) listOf("date-zh.fst", "number-zh.fst", "phone-zh.fst").joinToString(",") { path(it) } else "",
            ),
        )
    }

    override suspend fun voices(): List<Voice> = KokoroVoices.forLanguage(lang)

    override suspend fun synthesizeToWav(text: String, voice: Voice, out: File) = withContext(Dispatchers.Default) {
        val sid = KokoroVoices.sid(voice.name)
        require(sid >= 0) { "Unknown Kokoro voice ${voice.id}" }
        val audio = synchronized(tts) { tts.generate(text, sid, 1.0f) }
        // Symbols-only or wrong-script text yields no audio; a short pause keeps one odd chunk from failing the book.
        val rate = if (audio.sampleRate > 0) audio.sampleRate else tts.sampleRate()
        WavWriter.write(if (audio.samples.isEmpty()) FloatArray(rate * 3 / 10) else audio.samples, rate, out)
    }

    override fun close() = tts.release()
}
