package app.pdfaudio.ui.library

import android.content.Context
import android.net.Uri
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import app.pdfaudio.data.AppDatabase
import app.pdfaudio.data.DocumentRepository
import app.pdfaudio.pdf.PdfFixtures
import app.pdfaudio.pdf.PdfTextExtractor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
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
    private val repo = DocumentRepository(context, db.documentDao(), PdfTextExtractor(context), db.chunkDao())

    @Before fun setUp() { Dispatchers.setMain(UnconfinedTestDispatcher()) }
    private val store = ViewModelStore()

    // ViewModels must be cleared (cancelling their work) before the database closes.
    @After fun tearDown() { store.clear(); Dispatchers.resetMain(); db.close() }

    private fun vm(isPro: MutableStateFlow<Boolean> = MutableStateFlow(false), export: (List<String>) -> Unit = {}) =
        ViewModelProvider.create(store, viewModelFactory { initializer { LibraryViewModel(repo, isPro, export) } })[LibraryViewModel::class]

    @Test fun missingUriMarksDocumentUnavailable() = runTest {
        val file = PdfFixtures.write(File(context.cacheDir, "moved.pdf"), listOf("Text page."))
        repo.import(Uri.fromFile(file))
        file.delete()
        val vm = vm()
        val docs = vm.documents.first { it.isNotEmpty() && !it[0].available }
        assertFalse(docs[0].available)
    }

    @Test fun batchExportRequiresPro() = runTest {
        val exported = mutableListOf<List<String>>()
        val pro = MutableStateFlow(false)
        val vm = vm(pro) { exported += it }
        vm.exportAll(listOf("a", "b"))
        assertTrue(vm.showUpsell.value)
        assertEquals(emptyList<List<String>>(), exported)
        pro.value = true
        vm.exportAll(listOf("a", "b"))
        assertEquals(listOf(listOf("a", "b")), exported)
    }
}
