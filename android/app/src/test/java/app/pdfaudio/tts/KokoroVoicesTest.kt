package app.pdfaudio.tts

import app.pdfaudio.lang.AppLanguage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class KokoroVoicesTest {
    @Test fun has54VoicesInModelOrder() {
        assertEquals(54, KokoroVoices.names.size)
        assertEquals(0, KokoroVoices.sid("af_alloy"))
        assertEquals(30, KokoroVoices.sid("ff_siwis"))
        assertEquals(53, KokoroVoices.sid("em_santa"))
    }

    @Test fun languageFromPrefix() {
        assertEquals(AppLanguage.FR, KokoroVoices.language("ff_siwis"))
        assertEquals(AppLanguage.JA, KokoroVoices.language("jf_alpha"))
        assertEquals(AppLanguage.EN, KokoroVoices.language("bm_george"))
        assertEquals(AppLanguage.PT, KokoroVoices.language("pf_dora"))
        assertEquals(AppLanguage.ZH, KokoroVoices.language("zm_yunxi"))
    }

    @Test fun noJapaneseVoicesOffered() = assertTrue(KokoroVoices.forLanguage(AppLanguage.JA).isEmpty())

    @Test fun voicesCarryIdAndEngine() {
        val fr = KokoroVoices.forLanguage(AppLanguage.FR).single()
        assertEquals(Voice("kokoro:ff_siwis", "ff_siwis", AppLanguage.FR, EngineKind.KOKORO), fr)
    }

    @Test fun everySupportedLanguageHasVoices() {
        AppLanguage.entries.filter { it.kokoroLang != null }.forEach {
            assertTrue(it.name, KokoroVoices.forLanguage(it).isNotEmpty())
        }
    }
}
