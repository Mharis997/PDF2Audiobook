package app.pdfaudio.ui.library

import android.content.Context
import android.net.Uri
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.pdfaudio.data.AppDatabase
import app.pdfaudio.data.DocumentRepository
import app.pdfaudio.pdf.PdfFixtures
import app.pdfaudio.pdf.PdfTextExtractor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class LibraryViewModelTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
    private val repo = DocumentRepository(context, db.documentDao(), PdfTextExtractor(context))

    @Before fun setUp() { Dispatchers.setMain(UnconfinedTestDispatcher()) }
    @After fun tearDown() { Dispatchers.resetMain(); db.close() }

    @Test fun missingUriMarksDocumentUnavailable() = runTest {
        val file = PdfFixtures.write(File(context.cacheDir, "moved.pdf"), listOf("Text page."))
        repo.import(Uri.fromFile(file))
        file.delete()
        val vm = LibraryViewModel(repo)
        val docs = vm.documents.first { it.isNotEmpty() && !it[0].available }
        assertFalse(docs[0].available)
    }
}
