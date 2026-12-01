package app.pdfaudio.tts

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.pdfaudio.audio.WavWriter
import app.pdfaudio.lang.AppLanguage
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/** Device test: install via `bundletool build-apks --local-testing` and download the voice pack first. */
@RunWith(AndroidJUnit4::class)
class KokoroEngineTest {
    private val samples = mapOf(
        AppLanguage.EN to "This is a short test of the English voice.",
        AppLanguage.ES to "Esta es una breve prueba de la voz en español.",
        AppLanguage.FR to "Ceci est un court essai de la voix française.",
        AppLanguage.HI to "यह हिंदी आवाज़ का एक छोटा परीक्षण है।",
        AppLanguage.IT to "Questa è una breve prova della voce italiana.",
        AppLanguage.PT to "Este é um breve teste da voz em português.",
        AppLanguage.ZH to "这是中文语音的简短测试。",
    )

    @Test
    fun synthesizesEachSupportedLanguage() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val pack = VoicePackManager(context).state.value
        assumeTrue("voice pack not installed", pack is PackState.Ready)
        val dir = (pack as PackState.Ready).dir
        for ((lang, text) in samples) {
            KokoroEngine(dir, lang).use { engine ->
                val out = File(context.cacheDir, "k-${lang.tag}.wav")
                engine.synthesizeToWav(text, engine.voices().first(), out)
                assertTrue("${lang.tag}: ${WavWriter.durationMs(out)} ms", WavWriter.durationMs(out) > 1000)
            }
        }
    }
}
