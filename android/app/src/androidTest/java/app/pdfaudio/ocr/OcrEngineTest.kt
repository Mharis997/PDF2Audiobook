package app.pdfaudio.ocr

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.pdfaudio.lang.OcrScript
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Device test: run with ./gradlew :app:connectedDebugAndroidTest on a phone. */
@RunWith(AndroidJUnit4::class)
class OcrEngineTest {
    @Test
    fun recognizesRenderedLatinText() = runBlocking {
        val bmp = Bitmap.createBitmap(1200, 300, Bitmap.Config.ARGB_8888)
        Canvas(bmp).apply {
            drawColor(Color.WHITE)
            drawText("Hello audiobook world", 40f, 180f, Paint().apply { textSize = 90f; color = Color.BLACK; isAntiAlias = true })
        }
        val result = MlKitOcrEngine().recognize(bmp, OcrScript.LATIN)
        assertTrue(result.text, result.text.contains("audiobook", ignoreCase = true))
        assertTrue(result.confidence > 0f)
    }
}
