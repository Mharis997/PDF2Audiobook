package app.pdfaudio.data

import android.content.Context
import android.net.Uri
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.pdfaudio.data.entities.ChunkEntity
import app.pdfaudio.data.entities.SummaryLength
import app.pdfaudio.lang.AppLanguage
import app.pdfaudio.pdf.PdfFixtures
import app.pdfaudio.pdf.PdfTextExtractor
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File

@RunWith(RobolectricTestRunner::class)
class DocumentRepositoryTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
    private val repo = DocumentRepository(context, db.documentDao(), PdfTextExtractor(context), db.chunkDao())

    @After fun close() = db.close()

    private fun pdfFile(name: String) = PdfFixtures.write(File(context.cacheDir, name), listOf("One page.", "Two page."))

    @Test
    fun importIsIdempotent() = runTest {
        val uri = Uri.fromFile(pdfFile("book.pdf"))
        val first = repo.import(uri)
        val second = repo.import(uri)
        assertEquals(first, second)
        assertEquals(1, db.documentDao().all().first().size)
        assertEquals("book", first.title)
        assertEquals(2, first.pageCount)
        assertTrue(first.available)
    }

    @Test
    fun missingUriMarksDocumentUnavailable() = runTest {
        val file = pdfFile("gone.pdf")
        val doc = repo.import(Uri.fromFile(file))
        file.delete()
        repo.refreshAvailability()
        assertFalse(db.documentDao().get(doc.id)!!.available)
    }

    @Test
    fun chunkFlowEmitsOnMarkDone() = runTest {
        val dao = db.chunkDao()
        val job = jobId("doc", "kokoro:af_heart", 0..9)
        dao.insertAll(listOf(ChunkEntity(job, 0, "a", null, false), ChunkEntity(job, 1, "b", null, false)))
        assertTrue(dao.observe(job).first().none { it.done })
        dao.markDone(job, 1, "/x/1.wav")
        val chunks = dao.observe(job).first()
        assertEquals(listOf(false, true), chunks.map { it.done })
        assertEquals("/x/1.wav", chunks[1].file)
    }

    @Test
    fun jobIdFormat() {
        assertEquals("d|v|0-9", jobId("d", "v", 0..9))
        assertEquals("sum:s1|v", summaryJobId("s1", "v"))
    }

    @Test
    fun settingsDefaultsAndClamp() = runTest {
        val store = SettingsStore(
            PreferenceDataStoreFactory.create(scope = TestScope(testScheduler).backgroundScope) {
                File(context.cacheDir, "s-${System.nanoTime()}.preferences_pb")
            }
        )
        assertEquals(1.0f, store.speed.first())
        assertEquals(1.0f, store.pitch.first())
        assertTrue(store.stripHeaders.first())
        assertEquals(SummaryLength.MEDIUM, store.defaultSummaryLength.first())
        assertFalse(store.cloudConsent.first())
        assertNull(store.kokoroRtf.first())
        assertNull(store.voiceFor(AppLanguage.FR).first())
        store.setSpeed(5f)
        store.setPitch(0.1f)
        store.setVoice(AppLanguage.FR, "kokoro:ff_siwis")
        assertEquals(3.0f, store.speed.first())
        assertEquals(0.5f, store.pitch.first())
        assertEquals("kokoro:ff_siwis", store.voiceFor(AppLanguage.FR).first())
    }

    @Test
    fun importOfMovedFileRestoresAvailability() = runTest {
        val original = pdfFile("moved.pdf")
        val doc = repo.import(Uri.fromFile(original))
        val moved = File(context.cacheDir, "elsewhere.pdf")
        original.copyTo(moved); original.delete()
        repo.refreshAvailability()
        assertFalse(db.documentDao().get(doc.id)!!.available)
        val again = repo.import(Uri.fromFile(moved))
        assertEquals(doc.id, again.id)
        assertTrue(again.available)
        assertEquals(Uri.fromFile(moved).toString(), db.documentDao().get(doc.id)!!.uri)
    }

    @Test
    fun deleteRemovesRowChunksAndFiles() = runTest {
        val doc = repo.import(Uri.fromFile(pdfFile("del.pdf")))
        val job = jobId(doc.id, "kokoro:af_heart", 0..1)
        val audio = app.pdfaudio.audio.GenerationWorker.audioDir(context, job).apply { mkdirs() }
        File(audio, "0.wav").writeText("x")
        db.chunkDao().insertAll(listOf(ChunkEntity(job, 0, "a", File(audio, "0.wav").absolutePath, true)))
        db.chunkDao().insertAll(listOf(ChunkEntity("other|v|0-0", 0, "b", null, false)))
        val textDir = File(context.filesDir, "text").apply { mkdirs() }
        val text = File(textDir, "${doc.id}-0-1-true.txt").apply { writeText("t") }
        val cancelled = mutableListOf<String>()
        repo.delete(doc.id, textDir) { cancelled += it }
        assertEquals(null, db.documentDao().get(doc.id))
        assertTrue(db.chunkDao().list(job).isEmpty())
        assertEquals(1, db.chunkDao().list("other|v|0-0").size)
        assertFalse(audio.exists())
        assertFalse(text.exists())
        assertTrue(job in cancelled)
    }

    @Test
    fun playbackPositionRoundTrip() = runTest {
        val store = SettingsStore(PreferenceDataStoreFactory.create(scope = TestScope(testScheduler).backgroundScope) {
            File(context.cacheDir, "p-${System.nanoTime()}.preferences_pb")
        })
        assertEquals(null, store.position("job1").first())
        store.savePosition("job1", 7, 12_345L)
        assertEquals(7 to 12_345L, store.position("job1").first())
    }
}
