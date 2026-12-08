package app.pdfaudio.tts

import android.content.Context
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import app.pdfaudio.lang.AppLanguage
import kotlinx.coroutines.CancellableContinuation
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.io.IOException
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

class SystemTtsEngine(context: Context) : TtsEngine {
    override val kind = EngineKind.SYSTEM

    private val ready = CompletableDeferred<Unit>()
    private val pending = ConcurrentHashMap<String, CancellableContinuation<Unit>>()
    private val tts = TextToSpeech(context.applicationContext) { status ->
        if (status == TextToSpeech.SUCCESS) ready.complete(Unit) else ready.completeExceptionally(IOException("TTS init failed: $status"))
    }

    init {
        tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String) {}
            override fun onDone(utteranceId: String) {
                pending.remove(utteranceId)?.resume(Unit)
            }
            @Deprecated("Deprecated in Java")
            override fun onError(utteranceId: String) = onError(utteranceId, TextToSpeech.ERROR)
            override fun onStop(utteranceId: String, interrupted: Boolean) {
                pending.remove(utteranceId)?.resumeWithException(IOException("Speech was interrupted"))
            }
            override fun onError(utteranceId: String, errorCode: Int) {
                pending.remove(utteranceId)?.resumeWithException(IOException("TTS synthesis error $errorCode"))
            }
        })
    }

    override suspend fun voices(): List<Voice> {
        ready.await()
        return tts.voices.orEmpty()
            .filter { !it.isNetworkConnectionRequired && TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED !in it.features }
            .mapNotNull { v -> AppLanguage.fromTag(v.locale.toLanguageTag())?.let { Voice("system:${v.name}", v.name, it, kind) } }
            .sortedBy { it.name }
    }

    override suspend fun synthesizeToWav(text: String, voice: Voice, out: File) {
        ready.await()
        val androidVoice = tts.voices.firstOrNull { "system:${it.name}" == voice.id }
            ?: throw IOException("System voice not available: ${voice.id}")
        val id = UUID.randomUUID().toString()
        // A crashed speech service never calls back; don't hold the (foreground) job forever.
        withTimeoutOrNull(TIMEOUT_MS) { synthesize(id, text, androidVoice, out) }
            ?: run { pending.remove(id); tts.stop(); throw IOException("The phone's speech engine stopped responding") }
    }

    private suspend fun synthesize(id: String, text: String, androidVoice: android.speech.tts.Voice, out: File) {
        suspendCancellableCoroutine { cont ->
            pending[id] = cont
            cont.invokeOnCancellation { pending.remove(id); tts.stop() }
            // TextToSpeech holds one voice; set it per utterance since calls are sequential per engine.
            tts.voice = androidVoice
            if (tts.synthesizeToFile(text, Bundle(), out, id) != TextToSpeech.SUCCESS) {
                pending.remove(id)
                cont.resumeWithException(IOException("TTS rejected the request"))
            }
        }
    }

    override fun close() = tts.shutdown()

    private companion object {
        const val TIMEOUT_MS = 120_000L
    }
}
