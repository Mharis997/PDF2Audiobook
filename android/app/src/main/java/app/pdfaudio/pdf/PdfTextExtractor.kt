package app.pdfaudio.pdf

import android.content.Context
import android.net.Uri
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.io.MemoryUsageSetting
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.encryption.InvalidPasswordException
import com.tom_roush.pdfbox.text.PDFTextStripper
import java.io.IOException

data class PageText(val index: Int, val text: String)

class PdfPasswordRequired : Exception("PDF needs a password")
class PdfUnreadable(cause: Throwable? = null) : Exception("This file can't be read. It may have been moved or deleted.", cause)

class PdfTextExtractor(private val context: Context) {
    init {
        PDFBoxResourceLoader.init(context.applicationContext)
    }

    fun pageCount(uri: Uri, password: String? = null): Int = open(uri, password).use { it.numberOfPages }

    /** Lazy: one page's text in memory at a time. The document closes when the sequence is fully consumed. */
    fun pages(uri: Uri, range: IntRange, password: String? = null): Sequence<PageText> = sequence {
        // shortcut: an abandoned (partly consumed) sequence leaves the document open until GC; fine for current callers, which always drain it.
        open(uri, password).use { doc ->
            val stripper = PDFTextStripper()
            for (i in range.first..minOf(range.last, doc.numberOfPages - 1)) {
                stripper.startPage = i + 1
                stripper.endPage = i + 1
                yield(PageText(i, stripper.getText(doc)))
            }
        }
    }

    private fun open(uri: Uri, password: String?): PDDocument {
        val input = try {
            context.contentResolver.openInputStream(uri)
        } catch (e: Exception) { // FileNotFoundException, SecurityException (permission revoked)
            throw PdfUnreadable(e)
        } ?: throw PdfUnreadable()
        return try {
            input.use {
                // Temp-file scratch keeps memory flat for very large files.
                PDDocument.load(it, password ?: "", MemoryUsageSetting.setupTempFileOnly().setTempDir(context.cacheDir))
            }
        } catch (e: InvalidPasswordException) {
            throw PdfPasswordRequired()
        } catch (e: IOException) {
            throw PdfUnreadable(e)
        }
    }
}
