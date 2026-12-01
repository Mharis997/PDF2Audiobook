package app.pdfaudio.lang

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TokenEstimateTest {
    @Test fun latinFourCharsPerToken() = assertEquals(1, estimateTokens("abcd"))
    @Test fun latinRoundsUp() = assertEquals(2, estimateTokens("abcde"))
    @Test fun cjkOneTokenPerChar() = assertEquals(2, estimateTokens("你好"))
    @Test fun kanaCountsAsCjk() = assertEquals(3, estimateTokens("ひらカ"))
    @Test fun mixed() = assertEquals(3, estimateTokens("abcd你好"))
    @Test fun empty() = assertEquals(0, estimateTokens(""))
    @Test fun fromTagMatchesPrimarySubtag() = assertEquals(AppLanguage.PT, AppLanguage.fromTag("pt-PT"))
    @Test fun fromTagUnknownIsNull() = assertNull(AppLanguage.fromTag("de"))
    @Test fun japaneseHasNoKokoroLang() = assertNull(AppLanguage.JA.kokoroLang)
    @Test fun portugueseUsesBrazilianKokoro() = assertEquals("pt-br", AppLanguage.PT.kokoroLang)
}
