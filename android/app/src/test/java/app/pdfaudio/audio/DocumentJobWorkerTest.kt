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
class DocumentJobWorkerTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val job = DocumentJob("d1", 2..9, "kokoro:ff_siwis", "pw", export = true, title = "Livre")

    @Suppress("UNCHECKED_CAST")
    private fun done() = Futures.immediateVoidFuture() as ListenableFuture<Void>

    private fun worker(refuseForeground: Boolean = false, run: suspend (DocumentJob) -> Unit) =
        TestListenableWorkerBuilder.from(context, DocumentJobWorker::class.java)
            .setInputData(DocumentJobWorker.input(job))
            .setWorkerFactory(object : WorkerFactory() {
                override fun createWorker(appContext: Context, workerClassName: String, workerParameters: WorkerParameters) =
                    DocumentJobWorker(appContext, workerParameters) { j, _ -> run(j) }
            })
            .setForegroundUpdater(object : ForegroundUpdater {
                override fun setForegroundAsync(c: Context, id: UUID, info: ForegroundInfo): ListenableFuture<Void> {
                    if (refuseForeground) throw IllegalStateException("not allowed from background")
                    return done()
                }
            })
            .build()

    @Test fun passesJobFields() = runTest {
        var seen: DocumentJob? = null
        assertEquals(ListenableWorker.Result.success(), worker { seen = it }.doWork())
        assertEquals(job, seen)
    }

    @Test fun failureReportsError() = runTest {
        assertEquals(
            ListenableWorker.Result.failure(workDataOf(GenerationWorker.KEY_ERROR to "PDF needs a password")),
            worker { error("PDF needs a password") }.doWork(),
        )
    }

    @Test fun foregroundRefusedStillRuns() = runTest {
        var ran = false
        assertEquals(ListenableWorker.Result.success(), worker(refuseForeground = true) { ran = true }.doWork())
        assertEquals(true, ran)
    }

    @Test fun uniqueNames() {
        assertEquals("d1|kokoro:ff_siwis|2-9|export", job.uniqueName())
        assertEquals("d1|kokoro:ff_siwis|2-9", job.copy(export = false).uniqueName())
        assertEquals("batch|d1", job.copy(voiceId = null).uniqueName())
    }
}
