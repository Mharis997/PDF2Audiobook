package app.pdfaudio.ocr

import android.graphics.Bitmap
import app.pdfaudio.lang.OcrScript
import app.pdfaudio.util.await
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.TextRecognizer
import com.google.mlkit.vision.text.chinese.ChineseTextRecognizerOptions
import com.google.mlkit.vision.text.devanagari.DevanagariTextRecognizerOptions
import com.google.mlkit.vision.text.japanese.JapaneseTextRecognizerOptions
import com.google.mlkit.vision.text.latin.TextRecognizerOptions

data class OcrResult(val text: String, val confidence: Float)

interface OcrEngine {
    suspend fun recognize(bitmap: Bitmap, script: OcrScript): OcrResult
}

class MlKitOcrEngine : OcrEngine {
    private val recognizers = HashMap<OcrScript, TextRecognizer>()

    override suspend fun recognize(bitmap: Bitmap, script: OcrScript): OcrResult {
        val text = recognizerFor(script).process(InputImage.fromBitmap(bitmap, 0)).await()
        val lines = text.textBlocks.flatMap { it.lines }
        val confidence = if (lines.isEmpty()) 0f else lines.map { it.confidence }.average().toFloat()
        return OcrResult(text.text, confidence)
    }

    private fun recognizerFor(script: OcrScript) = synchronized(recognizers) {
        recognizers.getOrPut(script) {
            TextRecognition.getClient(
                when (script) {
                    OcrScript.LATIN -> TextRecognizerOptions.DEFAULT_OPTIONS
                    OcrScript.DEVANAGARI -> DevanagariTextRecognizerOptions.Builder().build()
                    OcrScript.JAPANESE -> JapaneseTextRecognizerOptions.Builder().build()
                    OcrScript.CHINESE -> ChineseTextRecognizerOptions.Builder().build()
                }
            )
        }
    }
}
