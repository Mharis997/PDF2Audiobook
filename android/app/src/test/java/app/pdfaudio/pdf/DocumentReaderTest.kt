package app.pdfaudio.pdf

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import app.pdfaudio.lang.AppLanguage
import app.pdfaudio.lang.LanguageDetector
import app.pdfaudio.lang.OcrScript
import app.pdfaudio.ocr.OcrEngine
import app.pdfaudio.ocr.OcrResult
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File

@RunWith(RobolectricTestRunner::class)
class DocumentReaderTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()

    private class FakeOcr(val byScript: Map<OcrScript, OcrResult>) : OcrEngine {
        val calls = mutableListOf<OcrScript>()
        override suspend fun recognize(bitmap: Bitmap, script: OcrScript): OcrResult {
            calls += script
            return byScript[script] ?: OcrResult("", 0f)
        }
    }

    private class FakeDetector(val result: AppLanguage?) : LanguageDetector {
        override suspend fun detect(text: String) = result
    }

    private var rendered = 0
    private fun reader(ocr: OcrEngine, lang: AppLanguage? = AppLanguage.EN) = DocumentReader(
        PdfTextExtractor(context),
        rasterize = { _, _ -> rendered++; Bitmap.createBitmap(10, 10, Bitmap.Config.ARGB_8888) },
        ocr = ocr,
        detector = FakeDetector(lang),
    )

    private fun pdf(name: String, pages: List<String?>): Uri =
        Uri.fromFile(PdfFixtures.write(File(context.cacheDir, name), pages))

    @Test
    fun textPagesSkipOcr() = runTest {
        val ocr = FakeOcr(emptyMap())
        val result = reader(ocr).read(pdf("t.pdf", listOf("A full page of readable text here.")), 0..0, null, stripHeaders = false)
        assertTrue(ocr.calls.isEmpty())
        assertEquals(0, rendered)
        assertTrue(result.text.contains("readable text"))
        assertEquals(emptyList<Int>(), result.ocrPages)
        assertEquals(AppLanguage.EN, result.language)
    }

    @Test
    fun blankPageGetsOcr() = runTest {
        val ocr = FakeOcr(mapOf(OcrScript.LATIN to OcrResult("Scanned words appear.", 0.9f)))
        val result = reader(ocr).read(pdf("b.pdf", listOf("A full page of readable text here.", null)), 0..1, null, stripHeaders = false)
        assertEquals(listOf(1), result.ocrPages)
        assertEquals(listOf(OcrScript.LATIN), ocr.calls)
        assertTrue(result.text.contains("Scanned words appear."))
    }

    @Test
    fun fullyScannedPicksBestScript() = runTest {
        val ocr = FakeOcr(
            mapOf(
                OcrScript.LATIN to OcrResult("x", 0.3f),
                OcrScript.CHINESE to OcrResult("今天下雨了我们在家读书", 0.9f),
            )
        )
        val result = reader(ocr, AppLanguage.ZH).read(pdf("s.pdf", listOf(null, null)), 0..1, null, stripHeaders = false)
        assertEquals(listOf(0, 1), result.ocrPages)
        // page 0 tries all 4 scripts and keeps the winner's result; page 1 uses only the winner (CHINESE)
        assertEquals(OcrScript.entries.size + 1, ocr.calls.size)
        assertEquals(OcrScript.CHINESE, ocr.calls.last())
        assertTrue(result.text.contains("今天下雨"))
        assertEquals(AppLanguage.ZH, result.language)
    }

    @Test
    fun lowConfidenceFlagged() = runTest {
        val ocr = FakeOcr(mapOf(OcrScript.LATIN to OcrResult("Blurry scanned words.", 0.5f)))
        val result = reader(ocr).read(pdf("l.pdf", listOf("A full page of readable text here.", null)), 0..1, null, stripHeaders = false)
        assertEquals(listOf(1), result.lowConfidencePages)
    }

    @Test
    fun progressReachesOne() = runTest {
        val seen = mutableListOf<Float>()
        reader(FakeOcr(emptyMap())).read(pdf("p.pdf", listOf("Page one text is here.", "Page two text is here.")), 0..1, null, false) { seen += it }
        assertEquals(1f, seen.last())
    }
}
