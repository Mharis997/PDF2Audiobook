package app.pdfaudio.audio

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.Data
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import app.pdfaudio.data.jobId
import kotlinx.coroutines.CancellationException

/** Everything needed to turn (part of) a PDF into audio in the background. [voiceId] null = the default voice. */
data class DocumentJob(
    val docId: String,
    val range: IntRange,
    val voiceId: String?,
    val password: String?,
    val export: Boolean,
    val title: String,
)

/** Listening shares the chunk job id (the player watches it); exports and batch items get their own names. */
fun DocumentJob.uniqueName(): String =
    if (voiceId == null) "batch|$docId" else jobId(docId, voiceId, range) + if (export) "|export" else ""

/**
 * Reads the PDF (text + OCR), voices it and optionally exports it, all in the background so leaving the screen
 * or the app being killed doesn't lose the work. [run] reports (title, done, total) for the notification.
 */
class DocumentJobWorker(
    context: Context,
    params: WorkerParameters,
    private val run: suspend (DocumentJob, progress: suspend (String, Int, Int) -> Unit) -> Unit,
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val job = inputData.toJob() ?: return Result.failure()
        val id = job.uniqueName().hashCode()
        return try {
            run(job) { title, done, total -> foregroundIfAllowed(progressNotification(applicationContext, id, title, done, total)) }
            if (job.export) notifyDone(applicationContext, id, job.title, "Saved to Music/PDF Audio")
            Result.success()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val message = e.message ?: "Couldn't create the audio"
            notifyDone(applicationContext, id, job.title, message)
            Result.failure(workDataOf(GenerationWorker.KEY_ERROR to message))
        }
    }

    companion object {
        private const val KEY_DOC = "doc"
        private const val KEY_FIRST = "first"
        private const val KEY_LAST = "last"
        private const val KEY_VOICE = "voice"
        // shortcut: a PDF password sits in WorkManager's app-private database until the job ends; acceptable for local files.
        private const val KEY_PASSWORD = "password"
        private const val KEY_EXPORT = "export"
        private const val KEY_TITLE = "title"

        fun input(job: DocumentJob): Data = workDataOf(
            KEY_DOC to job.docId, KEY_FIRST to job.range.first, KEY_LAST to job.range.last,
            KEY_VOICE to job.voiceId, KEY_PASSWORD to job.password, KEY_EXPORT to job.export, KEY_TITLE to job.title,
        )

        private fun Data.toJob(): DocumentJob? = DocumentJob(
            docId = getString(KEY_DOC) ?: return null,
            range = getInt(KEY_FIRST, 0)..getInt(KEY_LAST, 0),
            voiceId = getString(KEY_VOICE),
            password = getString(KEY_PASSWORD),
            export = getBoolean(KEY_EXPORT, false),
            title = getString(KEY_TITLE).orEmpty(),
        )
    }
}

fun enqueueDocumentJob(context: Context, job: DocumentJob) {
    val request = OneTimeWorkRequestBuilder<DocumentJobWorker>().setInputData(DocumentJobWorker.input(job)).build()
    WorkManager.getInstance(context).enqueueUniqueWork(job.uniqueName(), ExistingWorkPolicy.KEEP, request)
}
