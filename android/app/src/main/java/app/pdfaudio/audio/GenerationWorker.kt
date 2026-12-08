package app.pdfaudio.audio

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.ServiceInfo
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.work.CoroutineWorker
import androidx.work.Data
import androidx.work.ExistingWorkPolicy
import androidx.work.ForegroundInfo
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import app.pdfaudio.data.daos.ChunkDao
import app.pdfaudio.data.entities.ChunkEntity
import app.pdfaudio.lang.AppLanguage
import app.pdfaudio.lang.SentenceSplitter
import app.pdfaudio.tts.EngineKind
import app.pdfaudio.tts.KokoroVoices
import app.pdfaudio.tts.TtsEngine
import app.pdfaudio.tts.Voice
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.File
import java.security.MessageDigest

/** Background job wrapper around [generateChunks]. */
class GenerationWorker(
    context: Context,
    params: WorkerParameters,
    private val chunks: ChunkDao,
    private val resolve: suspend (Voice, AppLanguage?) -> Pair<TtsEngine, Voice>,
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val jobId = inputData.getString(KEY_JOB_ID) ?: return Result.failure()
        val textFile = inputData.getString(KEY_TEXT_FILE)?.let(::File) ?: return Result.failure()
        val lang = inputData.getString(KEY_LANG)?.let(AppLanguage::fromTag)
        val voice = inputData.getString(KEY_VOICE_ID)?.let { voiceFromId(it, lang) } ?: return Result.failure()
        val error = generateChunks(applicationContext, chunks, jobId, textFile, voice, lang, resolve) { done, total ->
            if (done > 0) setProgress(workDataOf(KEY_DONE to done, KEY_TOTAL to total))
            foregroundIfAllowed(progressNotification(applicationContext, jobId.hashCode(), "Creating audio", done, total))
        }
        return if (error == null) Result.success() else Result.failure(workDataOf(KEY_ERROR to error))
    }

    companion object {
        const val KEY_JOB_ID = "jobId"
        const val KEY_TEXT_FILE = "textFile"
        const val KEY_VOICE_ID = "voiceId"
        const val KEY_LANG = "lang"
        const val KEY_DONE = "done"
        const val KEY_TOTAL = "total"
        const val KEY_ERROR = "error"

        fun input(jobId: String, textFile: File, voice: Voice, lang: AppLanguage?): Data = workDataOf(
            KEY_JOB_ID to jobId,
            KEY_TEXT_FILE to textFile.absolutePath,
            KEY_VOICE_ID to voice.id,
            KEY_LANG to (lang ?: voice.language).tag,
        )

        fun audioDir(context: Context, jobId: String): File {
            val hash = MessageDigest.getInstance("SHA-1").digest(jobId.toByteArray()).joinToString("") { "%02x".format(it) }
            return File(context.filesDir, "audio/$hash")
        }

        fun voiceFromId(id: String, lang: AppLanguage?): Voice? {
            val name = id.substringAfter(':', "")
            if (name.isEmpty()) return null
            return when (id.substringBefore(':')) {
                "kokoro" -> KokoroVoices.language(name)?.let { Voice(id, name, it, EngineKind.KOKORO) }
                "system" -> Voice(id, name, lang ?: AppLanguage.EN, EngineKind.SYSTEM)
                else -> null
            }
        }
    }
}

/**
 * Creates every missing WAV chunk for [jobId]. Resumable: finished chunks are skipped, and a chunk only counts as
 * done after its .tmp file is renamed. Returns null on success or a user-facing error. [onProgress] runs first with
 * the starting count, then after each chunk.
 */
suspend fun generateChunks(
    context: Context,
    chunks: ChunkDao,
    jobId: String,
    textFile: File,
    voice: Voice,
    lang: AppLanguage?,
    resolve: suspend (Voice, AppLanguage?) -> Pair<TtsEngine, Voice>,
    onProgress: suspend (done: Int, total: Int) -> Unit,
): String? = synthesisLock.withLock {
    val dir = GenerationWorker.audioDir(context, jobId).apply { mkdirs() }
    dir.listFiles { f -> f.name.endsWith(".tmp") }?.forEach { it.delete() }

    var list = chunks.list(jobId)
    if (list.isEmpty()) {
        if (!textFile.exists()) return@withLock "Text is missing"
        val planned = ChunkPlanner.plan(SentenceSplitter.split(textFile.readText(), lang ?: AppLanguage.EN))
        chunks.insertAll(planned.mapIndexed { i, t -> ChunkEntity(jobId, i, t, null, false) })
        list = chunks.list(jobId)
    }
    fun ChunkEntity.ready() = done && file != null && File(file).exists()
    val total = list.size
    var done = list.count { it.ready() }
    if (done == total) return@withLock null

    onProgress(done, total)
    val (engine, effectiveVoice) = resolve(voice, lang)
    for (chunk in list) {
        if (chunk.ready()) continue
        currentCoroutineContext().ensureActive()
        val tmp = File(dir, "${chunk.index}.wav.tmp")
        val out = File(dir, "${chunk.index}.wav")
        try {
            engine.synthesizeToWav(chunk.text, effectiveVoice, tmp)
        } catch (e: CancellationException) {
            tmp.delete()
            throw e
        } catch (e: Exception) {
            tmp.delete()
            return@withLock e.message ?: "Speech generation failed"
        }
        out.delete()
        if (!tmp.renameTo(out)) return@withLock "Couldn't save audio"
        chunks.markDone(jobId, chunk.index, out.absolutePath)
        done++
        onProgress(done, total)
    }
    null
}

fun progressNotification(context: Context, id: Int, title: String, done: Int, total: Int): ForegroundInfo {
    val nm = context.getSystemService(NotificationManager::class.java)
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        nm.createNotificationChannel(NotificationChannel(CHANNEL, "Audio generation", NotificationManager.IMPORTANCE_LOW))
    }
    val notification = NotificationCompat.Builder(context, CHANNEL)
        .setSmallIcon(app.pdfaudio.R.drawable.ic_stat_audio)
        .setContentTitle(title)
        .setContentText("Part $done of $total")
        .setProgress(total, done, false)
        .setOngoing(true)
        .setSilent(true)
        .build()
    return when {
        Build.VERSION.SDK_INT >= 35 -> ForegroundInfo(id, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROCESSING)
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q -> ForegroundInfo(id, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        else -> ForegroundInfo(id, notification)
    }
}

private const val CHANNEL = "generation"

/**
 * Android 12+ refuses to start a foreground service from the background (e.g. a job resumed after a reboot).
 * The work still runs, just without the ongoing notification, instead of failing.
 */
suspend fun CoroutineWorker.foregroundIfAllowed(info: ForegroundInfo) {
    try {
        setForeground(info)
    } catch (_: IllegalStateException) {
    }
}

/** One synthesis at a time, app-wide: engines hold one ~200 MB model and must not be swapped mid-job. */
private val synthesisLock = Mutex()

/** A finished/failed notice that stays after the job ends, so failures aren't silent. */
fun notifyDone(context: Context, id: Int, title: String, text: String) {
    val nm = context.getSystemService(NotificationManager::class.java)
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        nm.createNotificationChannel(NotificationChannel(CHANNEL, "Audio generation", NotificationManager.IMPORTANCE_LOW))
    }
    runCatching { // posting can be refused when notifications are off; the job result still records the outcome
        nm.notify(id + 1, NotificationCompat.Builder(context, CHANNEL).setSmallIcon(app.pdfaudio.R.drawable.ic_stat_audio)
            .setContentTitle(title).setContentText(text).setAutoCancel(true).build())
    }
}

/** Starts (or keeps running) generation for [jobId]; safe to call repeatedly. */
fun enqueueGeneration(context: Context, jobId: String, textFile: File, voice: Voice, lang: AppLanguage?) {
    val request = OneTimeWorkRequestBuilder<GenerationWorker>()
        .setInputData(GenerationWorker.input(jobId, textFile, voice, lang))
        .build()
    WorkManager.getInstance(context).enqueueUniqueWork(jobId, ExistingWorkPolicy.KEEP, request)
}
