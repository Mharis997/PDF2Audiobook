package app.pdfaudio.pdf

import android.content.Context
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File

@RunWith(RobolectricTestRunner::class)
class PdfTextExtractorTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val extractor = PdfTextExtractor(context)

    @Before fun init() = PDFBoxResourceLoader.init(context)

    private fun pdf(name: String, pages: List<String?>, password: String? = null): Uri =
        Uri.fromFile(PdfFixtures.write(File(context.cacheDir, name), pages, password))

    @Test
    fun readsTextPages() {
        val uri = pdf("text.pdf", listOf("Hello page one.", "Second page here."))
        assertEquals(2, extractor.pageCount(uri))
        val pages = extractor.pages(uri, 0..1).toList()
        assertEquals(listOf(0, 1), pages.map { it.index })
        assertTrue(pages[0].text.contains("Hello page one."))
        assertTrue(pages[1].text.contains("Second page here."))
    }

    @Test
    fun rangeSelectsPages() {
        val uri = pdf("range.pdf", listOf("A one.", "B two.", "C three."))
        val pages = extractor.pages(uri, 1..2).toList()
        assertEquals(listOf(1, 2), pages.map { it.index })
        assertTrue(pages[0].text.contains("B two."))
    }

    @Test
    fun emptyTextForImageOnlyPage() {
        val uri = pdf("image.pdf", listOf(null))
        assertTrue(extractor.pages(uri, 0..0).single().text.isBlank())
    }

    @Test
    fun encryptedNeedsPassword() {
        val uri = pdf("locked.pdf", listOf("Secret text."), password = "test")
        assertThrows(PdfPasswordRequired::class.java) { extractor.pageCount(uri) }
        assertThrows(PdfPasswordRequired::class.java) { extractor.pageCount(uri, "wrong") }
        assertTrue(extractor.pages(uri, 0..0, "test").single().text.contains("Secret text."))
    }

    @Test
    fun garbageFileIsUnreadable() {
        val f = File(context.cacheDir, "junk.pdf").apply { writeText("not a pdf") }
        assertThrows(PdfUnreadable::class.java) { extractor.pageCount(Uri.fromFile(f)) }
    }

    @Test
    fun deletedFileIsUnreadable() {
        val uri = pdf("gone.pdf", listOf("Text."))
        File(uri.path!!).delete()
        assertThrows(PdfUnreadable::class.java) { extractor.pageCount(uri) }
    }
}
