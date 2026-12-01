package app.pdfaudio.pdf

import android.graphics.Bitmap
import android.net.Uri
import app.pdfaudio.lang.AppLanguage
import app.pdfaudio.lang.LanguageDetector
import app.pdfaudio.lang.OcrScript
import app.pdfaudio.ocr.OcrEngine
import app.pdfaudio.ocr.OcrResult

data class ReadResult(
    val text: String,
    val language: AppLanguage?,
    val ocrPages: List<Int>,
    val lowConfidencePages: List<Int>,
)

class DocumentReader(
    private val extractor: PdfTextExtractor,
    private val rasterize: (Uri, Int) -> Bitmap,
    private val ocr: OcrEngine,
    private val detector: LanguageDetector,
) {
    suspend fun read(
        uri: Uri,
        range: IntRange,
        password: String?,
        stripHeaders: Boolean,
        onProgress: (Float) -> Unit = {},
    ): ReadResult {
        // Page text is small; only bitmaps must never pile up, so collect text, then OCR one page at a time.
        val pages = extractor.pages(uri, range, password).toMutableList()
        val needsOcr = pages.filter { it.text.count { c -> !c.isWhitespace() } < MIN_TEXT_CHARS }.map { it.index }
        val total = pages.size.coerceAtLeast(1)
        var done = pages.size - needsOcr.size
        onProgress(done.toFloat() / total)

        val lowConfidence = mutableListOf<Int>()
        if (needsOcr.isNotEmpty()) {
            val textSample = pages.filter { it.index !in needsOcr }.joinToString("\n") { it.text }.take(SAMPLE_CHARS)
            var script: OcrScript? = if (textSample.isNotBlank()) detector.detect(textSample)?.ocrScript ?: OcrScript.LATIN else null
            for (index in needsOcr) {
                val bmp = rasterize(uri, index)
                val result = try {
                    script?.let { ocr.recognize(bmp, it) } ?: bestScript(bmp).also { script = it.first }.second
                } finally {
                    bmp.recycle()
                }
                if (result.confidence < LOW_CONFIDENCE) lowConfidence += index
                pages[pages.indexOfFirst { it.index == index }] = PageText(index, result.text)
                done++
                onProgress(done.toFloat() / total)
            }
        }

        val text = TextCleaner.clean(pages, stripHeaders).joinToString("\n\n") { it.text }.trim()
        onProgress(1f)
        return ReadResult(text, detector.detect(text.take(SAMPLE_CHARS)), needsOcr, lowConfidence)
    }

    private suspend fun bestScript(bmp: Bitmap): Pair<OcrScript, OcrResult> =
        OcrScript.entries.map { it to ocr.recognize(bmp, it) }
            .maxBy { (_, r) -> r.text.count { !it.isWhitespace() } * r.confidence }

    private companion object {
        const val MIN_TEXT_CHARS = 20
        const val SAMPLE_CHARS = 5000
        const val LOW_CONFIDENCE = 0.6f
    }
}
