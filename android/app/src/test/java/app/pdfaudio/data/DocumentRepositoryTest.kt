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
    private val repo = DocumentRepository(context, db.documentDao(), PdfTextExtractor(context))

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
}
