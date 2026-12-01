package app.pdfaudio.audio

import android.content.ContentValues
import android.content.Context
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.audio.SonicAudioProcessor
import androidx.media3.transformer.Composition
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.EditedMediaItemSequence
import androidx.media3.transformer.Effects
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.ProgressHolder
import androidx.media3.transformer.Transformer
import app.pdfaudio.data.daos.ChunkDao
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

class ExportNotReady(val done: Int, val total: Int) : Exception("Audio is still being created ($done of $total parts)")

/** Joins a job's chunk WAVs into one AAC .m4a with speed and pitch baked in, saved to Music/PDF Audio. */
class Exporter(private val context: Context, private val chunks: ChunkDao) {

    suspend fun export(jobId: String, title: String, speed: Float, pitch: Float, onProgress: (Float) -> Unit): Uri {
        val list = chunks.list(jobId)
        val ready = list.filter { it.done && it.file != null && File(it.file).exists() }
        if (list.isEmpty() || ready.size < list.size) throw ExportNotReady(ready.size, list.size)

        val tmp = File(context.cacheDir, "export-${System.nanoTime()}.m4a")
        try {
            val sonic = SonicAudioProcessor().apply { setSpeed(speed); setPitch(pitch) }
            val items = ready.map { EditedMediaItem.Builder(MediaItem.fromUri(Uri.fromFile(File(it.file!!)))).build() }
            val composition = Composition.Builder(EditedMediaItemSequence.Builder(setOf(C.TRACK_TYPE_AUDIO)).addItems(items).build())
                .setEffects(Effects(listOf(sonic), emptyList()))
                .build()
            withContext(Dispatchers.Main) { transform(composition, tmp, onProgress) }
            return withContext(Dispatchers.IO) { publish(tmp, title) }
        } finally {
            tmp.delete()
        }
    }

    // Transformer must run on a Looper thread; progress is polled.
    private suspend fun transform(composition: Composition, out: File, onProgress: (Float) -> Unit) =
        suspendCancellableCoroutine { cont ->
            val handler = Handler(Looper.getMainLooper())
            lateinit var transformer: Transformer
            val holder = ProgressHolder()
            val poll = object : Runnable {
                override fun run() {
                    if (transformer.getProgress(holder) == Transformer.PROGRESS_STATE_AVAILABLE) onProgress(holder.progress / 100f)
                    handler.postDelayed(this, 500)
                }
            }
            transformer = Transformer.Builder(context)
                .setAudioMimeType(MimeTypes.AUDIO_AAC)
                .addListener(object : Transformer.Listener {
                    override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                        handler.removeCallbacks(poll)
                        onProgress(1f)
                        cont.resume(Unit)
                    }

                    override fun onError(composition: Composition, exportResult: ExportResult, exportException: ExportException) {
                        handler.removeCallbacks(poll)
                        cont.resumeWithException(IOException("Export failed", exportException))
                    }
                })
                .build()
            cont.invokeOnCancellation { handler.post { handler.removeCallbacks(poll); transformer.cancel() } }
            transformer.start(composition, out.absolutePath)
            handler.post(poll)
        }

    private fun publish(file: File, title: String): Uri {
        val name = title.replace(Regex("""[\\/:*?"<>|]"""), "_").take(100) + ".m4a"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val resolver = context.contentResolver
            val values = ContentValues().apply {
                put(MediaStore.Audio.Media.DISPLAY_NAME, name)
                put(MediaStore.Audio.Media.MIME_TYPE, "audio/mp4")
                put(MediaStore.Audio.Media.RELATIVE_PATH, "${Environment.DIRECTORY_MUSIC}/PDF Audio")
                put(MediaStore.Audio.Media.IS_PENDING, 1)
            }
            val uri = resolver.insert(MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY), values)
                ?: throw IOException("Couldn't create the audio file")
            try {
                resolver.openOutputStream(uri)!!.use { out -> file.inputStream().use { it.copyTo(out) } }
                resolver.update(uri, ContentValues().apply { put(MediaStore.Audio.Media.IS_PENDING, 0) }, null, null)
            } catch (e: Exception) {
                resolver.delete(uri, null, null)
                throw e
            }
            return uri
        }
        // shortcut: Android 8–9 writes to public Music with WRITE_EXTERNAL_STORAGE (requested by the UI); drop when minSdk ≥ 29.
        @Suppress("DEPRECATION")
        val dir = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MUSIC), "PDF Audio").apply { mkdirs() }
        val dest = File(dir, name)
        file.copyTo(dest, overwrite = true)
        MediaScannerConnection.scanFile(context, arrayOf(dest.absolutePath), arrayOf("audio/mp4"), null)
        return Uri.fromFile(dest)
    }
}
