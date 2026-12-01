package app.pdfaudio.tts

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.pdfaudio.audio.WavWriter
import app.pdfaudio.lang.AppLanguage
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/** Device test: needs an installed TTS engine with an English voice. */
@RunWith(AndroidJUnit4::class)
class SystemTtsEngineTest {
    @Test
    fun writesNonEmptyWav() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val engine = SystemTtsEngine(context)
        val voice = engine.voices().first { it.language == AppLanguage.EN }
        val out = File(context.cacheDir, "sys.wav")
        engine.synthesizeToWav("Hello from the system voice.", voice, out)
        assertTrue(WavWriter.durationMs(out) > 500)
        engine.close()
    }
}
