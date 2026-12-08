package app.pdfaudio.tts

import app.pdfaudio.data.SettingsStore
import app.pdfaudio.lang.AppLanguage
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.File

enum class FallbackReason { LANGUAGE_UNSUPPORTED, PACK_NOT_READY, DEVICE_TOO_SLOW, MODEL_LOAD_FAILED }

/** Picks Kokoro when it can run well, else the system engine plus the reason (shown to the user). */
class EngineSelector(
    private val pack: StateFlow<PackState>,
    private val system: TtsEngine,
    private val kokoroFactory: (File, AppLanguage) -> TtsEngine,
    /** Synthesis time ÷ audio duration for a fixed sentence; > 1.0 means slower than real time. */
    private val benchmark: suspend (TtsEngine) -> Float,
    private val settings: SettingsStore,
) {
    private val lock = Mutex()
    private var current: Pair<AppLanguage, TtsEngine>? = null

    /** The voices a user can pick, without loading the ~200 MB model (which may be busy in a running job). */
    suspend fun preview(lang: AppLanguage?): Pair<List<Voice>, FallbackReason?> {
        suspend fun systemVoices() = system.voices().filter { lang == null || it.language == lang }
        if (lang?.kokoroLang == null) return systemVoices() to FallbackReason.LANGUAGE_UNSUPPORTED
        if (pack.value !is PackState.Ready) return systemVoices() to FallbackReason.PACK_NOT_READY
        if ((settings.kokoroRtf.first() ?: 0f) > 1.0f) return systemVoices() to FallbackReason.DEVICE_TOO_SLOW
        return KokoroVoices.forLanguage(lang) to null
    }

    suspend fun engineFor(lang: AppLanguage?): Pair<TtsEngine, FallbackReason?> = lock.withLock {
        if (lang?.kokoroLang == null) return system to FallbackReason.LANGUAGE_UNSUPPORTED
        val ready = pack.value as? PackState.Ready ?: return system to FallbackReason.PACK_NOT_READY
        val engine = current?.takeIf { it.first == lang }?.second ?: run {
            current?.second?.close()
            current = null
            runCatching { kokoroFactory(ready.dir, lang) }.getOrElse { return system to FallbackReason.MODEL_LOAD_FAILED }
                .also { current = lang to it }
        }
        val rtf = settings.kokoroRtf.first() ?: benchmark(engine).also { settings.setKokoroRtf(it) }
        if (rtf > 1.0f) {
            engine.close()
            current = null
            return system to FallbackReason.DEVICE_TOO_SLOW
        }
        engine to null
    }
}

/** The engine and voice to actually use: a Kokoro voice falls back to a system voice of the same language. */
suspend fun resolveEngine(voice: Voice, selector: EngineSelector, system: TtsEngine): Pair<TtsEngine, Voice> {
    if (voice.engine == EngineKind.SYSTEM) return system to voice
    val (engine, _) = selector.engineFor(voice.language)
    if (engine.kind == EngineKind.KOKORO) return engine to voice
    val systemVoices = system.voices()
    val fallback = systemVoices.firstOrNull { it.language == voice.language } ?: systemVoices.firstOrNull()
        ?: throw java.io.IOException("No speech voice is installed on this phone")
    return system to fallback
}

/** Default benchmark: one fixed 20-word sentence with the engine's first voice. */
suspend fun kokoroBenchmark(engine: TtsEngine, cacheDir: File): Float {
    val voice = engine.voices().first()
    val out = File(cacheDir, "kokoro-benchmark.wav")
    val start = System.nanoTime()
    engine.synthesizeToWav(
        "The library opens at nine in the morning, and the reading room stays quiet until late in the evening every day.",
        voice, out,
    )
    val elapsedMs = (System.nanoTime() - start) / 1_000_000
    val audioMs = app.pdfaudio.audio.WavWriter.durationMs(out).coerceAtLeast(1)
    out.delete()
    return elapsedMs.toFloat() / audioMs
}
