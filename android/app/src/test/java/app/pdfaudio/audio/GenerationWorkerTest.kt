package app.pdfaudio.audio

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.work.ForegroundInfo
import androidx.work.ForegroundUpdater
import androidx.work.ListenableWorker
import androidx.work.ProgressUpdater
import androidx.work.WorkerFactory
import androidx.work.WorkerParameters
import androidx.work.testing.TestListenableWorkerBuilder
import app.pdfaudio.data.AppDatabase
import app.pdfaudio.data.entities.ChunkEntity
import app.pdfaudio.lang.AppLanguage
import app.pdfaudio.tts.EngineKind
import app.pdfaudio.tts.TtsEngine
import app.pdfaudio.tts.Voice
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File
import java.util.UUID

@RunWith(RobolectricTestRunner::class)
class GenerationWorkerTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
    private val voice = Voice("kokoro:af_heart", "af_heart", AppLanguage.EN, EngineKind.KOKORO)
    private val jobId = "doc|${voice.id}|0-9"

    @After fun close() = db.close()

    private class FakeEngine : TtsEngine {
        override val kind = EngineKind.KOKORO
        val spoken = mutableListOf<String>()
        var onSynth: suspend (Int) -> Unit = {}
        override suspend fun voices() = emptyList<Voice>()
        override suspend fun synthesizeToWav(text: String, voice: Voice, out: File) {
            onSynth(spoken.size)
            spoken += text
            WavWriter.write(FloatArray(2400), 24_000, out)
        }
    }

    private val engine = FakeEngine()
    private var foregroundCalls = 0
    private var refuseForeground = false

    private fun worker(text: String = List(10) { "Sentence $it is a full sentence of text." }.joinToString(" ")): GenerationWorker {
        val textFile = File(context.filesDir, "t-${UUID.randomUUID()}.txt").apply { writeText(text) }
        return TestListenableWorkerBuilder.from(context, GenerationWorker::class.java)
            .setInputData(GenerationWorker.input(jobId, textFile, voice, AppLanguage.EN))
            .setWorkerFactory(object : WorkerFactory() {
                override fun createWorker(appContext: Context, workerClassName: String, workerParameters: WorkerParameters) =
                    GenerationWorker(appContext, workerParameters, db.chunkDao()) { _, _ -> engine to voice }
            })
            .setForegroundUpdater(object : ForegroundUpdater {
                override fun setForegroundAsync(c: Context, id: UUID, info: ForegroundInfo): ListenableFuture<Void> {
                    foregroundCalls++
                    if (refuseForeground) throw IllegalStateException("ForegroundServiceStartNotAllowedException")
                    return done()
                }
            })
            .setProgressUpdater(object : ProgressUpdater {
                override fun updateProgress(c: Context, id: UUID, data: androidx.work.Data): ListenableFuture<Void> = done()
            })
            .build()
    }

    // WorkManager's updater interfaces declare a non-null ListenableFuture<Void>; Guava's is nullable.
    @Suppress("UNCHECKED_CAST")
    private fun done() = Futures.immediateVoidFuture() as ListenableFuture<Void>

    private val dir get() = GenerationWorker.audioDir(context, jobId)

    @Test
    fun generatesAllChunksAndMarksDone() = runTest {
        assertEquals(ListenableWorker.Result.success(), worker().doWork())
        val chunks = db.chunkDao().list(jobId)
        assertTrue(chunks.size >= 2)
        assertTrue(chunks.all { it.done && File(it.file!!).exists() })
        assertEquals(chunks.size, engine.spoken.size)
    }

    @Test
    fun resumeSkipsCompletedChunks() = runTest {
        dir.mkdirs()
        val pre = (0..4).map { i ->
            val f = File(dir, "$i.wav").also { if (i < 3) WavWriter.write(FloatArray(10), 24_000, it) }
            ChunkEntity(jobId, i, "chunk $i.", if (i < 3) f.absolutePath else null, i < 3)
        }
        db.chunkDao().insertAll(pre)
        worker().doWork()
        assertEquals(listOf("chunk 3.", "chunk 4."), engine.spoken)
    }

    @Test
    fun partialTmpFileIgnored() = runTest {
        dir.mkdirs()
        db.chunkDao().insertAll(listOf(ChunkEntity(jobId, 0, "only chunk.", null, false)))
        val tmp = File(dir, "0.wav.tmp").apply { writeText("half written") }
        worker().doWork()
        assertFalse(tmp.exists())
        assertEquals(listOf("only chunk."), engine.spoken)
        assertTrue(WavWriter.durationMs(File(dir, "0.wav")) > 0)
    }

    @Test
    fun doneChunkWithMissingFileIsRegenerated() = runTest {
        db.chunkDao().insertAll(listOf(ChunkEntity(jobId, 0, "lost.", File(dir, "0.wav").absolutePath, true)))
        worker().doWork()
        assertEquals(listOf("lost."), engine.spoken)
    }

    @Test
    fun cancelStopsBetweenChunks() = runTest {
        val firstDone = CompletableDeferred<Unit>()
        val hold = CompletableDeferred<Unit>()
        engine.onSynth = { i -> if (i == 1) { firstDone.complete(Unit); hold.await() } }
        val w = worker()
        val run = async { runCatching { w.doWork() } }
        firstDone.await()
        run.cancel()
        run.join()
        val chunks = db.chunkDao().list(jobId)
        assertTrue(chunks[0].done)
        assertFalse(chunks[1].done)
        assertEquals(1, engine.spoken.size)
        assertFalse(dir.listFiles()!!.any { it.name.endsWith(".tmp") })
    }

    @Test
    fun progressNotificationUpdates() = runTest {
        worker().doWork()
        assertTrue(foregroundCalls >= 2)
    }

    @Test
    fun foregroundRefusedStillCompletes() = runTest {
        refuseForeground = true
        assertEquals(ListenableWorker.Result.success(), worker().doWork())
        assertTrue(db.chunkDao().list(jobId).all { it.done })
    }

    @Test
    fun concurrentGenerationsAreSerialized() = runTest {
        var active = 0
        var maxActive = 0
        val slow = object : TtsEngine {
            override val kind = EngineKind.KOKORO
            override suspend fun voices() = emptyList<Voice>()
            override suspend fun synthesizeToWav(text: String, voice: Voice, out: File) {
                active++; maxActive = maxOf(maxActive, active)
                kotlinx.coroutines.delay(20)
                WavWriter.write(FloatArray(10), 24_000, out)
                active--
            }
        }
        val text = File(context.filesDir, "c.txt").apply { writeText(List(6) { "Sentence $it here." }.joinToString(" ")) }
        val jobs = listOf("a|v|0-0", "b|v|0-0").map { id ->
            async { generateChunks(context, db.chunkDao(), id, text, voice, AppLanguage.EN, { _, _ -> slow to voice }) { _, _ -> } }
        }
        jobs.forEach { assertEquals(null, it.await()) }
        assertEquals(1, maxActive)
    }
}
