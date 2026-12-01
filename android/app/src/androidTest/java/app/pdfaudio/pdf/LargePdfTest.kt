package app.pdfaudio.pdf

import android.content.Context
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/** Device test: run with ./gradlew :app:connectedDebugAndroidTest on a phone. */
@RunWith(AndroidJUnit4::class)
class LargePdfTest {
    @Test
    fun extracts1000PagesWithoutHoldingAll() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        PDFBoxResourceLoader.init(context)
        val file = File(context.cacheDir, "big.pdf")
        PDDocument().use { doc ->
            repeat(1000) { i ->
                val page = PDPage(); doc.addPage(page)
                PDPageContentStream(doc, page).use { cs ->
                    cs.beginText(); cs.setFont(PDType1Font.HELVETICA, 12f); cs.newLineAtOffset(72f, 700f)
                    cs.showText("Page $i of a very long book."); cs.endText()
                }
            }
            doc.save(file)
        }
        val rt = Runtime.getRuntime()
        var count = 0
        var peak = 0L
        PdfTextExtractor(context).pages(Uri.fromFile(file), 0..999).forEach {
            count++
            peak = maxOf(peak, rt.totalMemory() - rt.freeMemory())
        }
        assertEquals(1000, count)
        assertTrue("peak heap ${peak / 1_000_000} MB", peak < 150_000_000)
    }
}
