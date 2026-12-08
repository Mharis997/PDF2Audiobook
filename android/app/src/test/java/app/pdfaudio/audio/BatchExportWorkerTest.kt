package app.pdfaudio.audio

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.work.ForegroundInfo
import androidx.work.ForegroundUpdater
import androidx.work.ListenableWorker
import androidx.work.WorkerFactory
import androidx.work.WorkerParameters
import androidx.work.testing.TestListenableWorkerBuilder
import androidx.work.workDataOf
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.util.UUID

@RunWith(RobolectricTestRunner::class)
class BatchExportWorkerTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()

    @Suppress("UNCHECKED_CAST")
    private fun done() = Futures.immediateVoidFuture() as ListenableFuture<Void>

    @Test
    fun exportsEachDocAndCountsFailures() = runTest {
        val seen = mutableListOf<String>()
        val worker = TestListenableWorkerBuilder.from(context, BatchExportWorker::class.java)
            .setInputData(workDataOf(BatchExportWorker.KEY_DOC_IDS to arrayOf("a", "b", "c")))
            .setWorkerFactory(object : WorkerFactory() {
                override fun createWorker(appContext: Context, workerClassName: String, workerParameters: WorkerParameters) =
                    BatchExportWorker(appContext, workerParameters) { id -> seen += id; if (id == "b") error("password needed") }
            })
            .setForegroundUpdater(object : ForegroundUpdater {
                override fun setForegroundAsync(c: Context, id: UUID, info: ForegroundInfo) = done()
            })
            .build()
        val result = worker.doWork()
        assertEquals(listOf("a", "b", "c"), seen)
        assertEquals(ListenableWorker.Result.success(workDataOf(BatchExportWorker.KEY_FAILED to 1)), result)
    }
}
