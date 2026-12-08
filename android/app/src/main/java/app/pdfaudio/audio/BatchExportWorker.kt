package app.pdfaudio.audio

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import kotlinx.coroutines.CancellationException

/** Pro: read, voice and export several PDFs one after another; one failure doesn't stop the rest. */
class BatchExportWorker(
    context: Context,
    params: WorkerParameters,
    private val exportOne: suspend (docId: String) -> Unit,
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val ids = inputData.getNullableStringArray(KEY_DOC_IDS).orEmpty().filterNotNull()
        var failed = 0
        ids.forEachIndexed { i, id ->
            setForeground(progressNotification(applicationContext, NOTIFICATION_ID, "Exporting PDFs", i, ids.size))
            try {
                exportOne(id)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                failed++
            }
        }
        return Result.success(workDataOf(KEY_FAILED to failed))
    }

    companion object {
        const val KEY_DOC_IDS = "docIds"
        const val KEY_FAILED = "failed"
        private const val NOTIFICATION_ID = 4242
    }
}

fun enqueueBatchExport(context: Context, docIds: List<String>) {
    val request = OneTimeWorkRequestBuilder<BatchExportWorker>().setInputData(workDataOf(BatchExportWorker.KEY_DOC_IDS to docIds.toTypedArray())).build()
    WorkManager.getInstance(context).enqueueUniqueWork("batch-export", ExistingWorkPolicy.APPEND_OR_REPLACE, request)
}
