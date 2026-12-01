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
import java.io.File
import java.security.MessageDigest

/**
 * Turns a text file into numbered WAV chunks. Resumable: finished chunks are skipped, and a chunk
 * only counts as done after its .tmp file is renamed, so a killed job never leaves a half file to play.
 */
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

        val dir = audioDir(applicationContext, jobId).apply { mkdirs() }
        dir.listFiles { f -> f.name.endsWith(".tmp") }?.forEach { it.delete() }

        var list = chunks.list(jobId)
        if (list.isEmpty()) {
            if (!textFile.exists()) return Result.failure(workDataOf(KEY_ERROR to "Text is missing"))
            val planned = ChunkPlanner.plan(SentenceSplitter.split(textFile.readText(), lang ?: AppLanguage.EN))
            chunks.insertAll(planned.mapIndexed { i, t -> ChunkEntity(jobId, i, t, null, false) })
            list = chunks.list(jobId)
        }
        fun ChunkEntity.ready() = done && file != null && File(file).exists()
        val total = list.size
        var done = list.count { it.ready() }
        if (done == total) return Result.success()

        setForeground(foregroundInfo(done, total))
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
                return Result.failure(workDataOf(KEY_ERROR to (e.message ?: "Speech generation failed")))
            }
            out.delete()
            if (!tmp.renameTo(out)) return Result.failure(workDataOf(KEY_ERROR to "Couldn't save audio"))
            chunks.markDone(jobId, chunk.index, out.absolutePath)
            done++
            setProgress(workDataOf(KEY_DONE to done, KEY_TOTAL to total))
            setForeground(foregroundInfo(done, total))
        }
        return Result.success()
    }

    private fun foregroundInfo(done: Int, total: Int): ForegroundInfo {
        val nm = applicationContext.getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            nm.createNotificationChannel(NotificationChannel(CHANNEL, "Audio generation", NotificationManager.IMPORTANCE_LOW))
        }
        val notification = NotificationCompat.Builder(applicationContext, CHANNEL)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle("Creating audio")
            .setContentText("Part $done of $total")
            .setProgress(total, done, false)
            .setOngoing(true)
            .setSilent(true)
            .build()
        val notificationId = inputData.getString(KEY_JOB_ID).hashCode()
        return when {
            Build.VERSION.SDK_INT >= 35 -> ForegroundInfo(notificationId, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROCESSING)
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q -> ForegroundInfo(notificationId, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
            else -> ForegroundInfo(notificationId, notification)
        }
    }

    companion object {
        const val KEY_JOB_ID = "jobId"
        const val KEY_TEXT_FILE = "textFile"
        const val KEY_VOICE_ID = "voiceId"
        const val KEY_LANG = "lang"
        const val KEY_DONE = "done"
        const val KEY_TOTAL = "total"
        const val KEY_ERROR = "error"
        private const val CHANNEL = "generation"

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

/** Starts (or keeps running) generation for [jobId]; safe to call repeatedly. */
fun enqueueGeneration(context: Context, jobId: String, textFile: File, voice: Voice, lang: AppLanguage?) {
    val request = OneTimeWorkRequestBuilder<GenerationWorker>()
        .setInputData(GenerationWorker.input(jobId, textFile, voice, lang))
        .build()
    WorkManager.getInstance(context).enqueueUniqueWork(jobId, ExistingWorkPolicy.KEEP, request)
}
