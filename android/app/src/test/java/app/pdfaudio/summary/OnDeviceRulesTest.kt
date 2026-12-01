package app.pdfaudio.summary

import app.pdfaudio.data.entities.SummaryLength
import app.pdfaudio.lang.AppLanguage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OnDeviceRulesTest {
    private val article = "word ".repeat(300) // 1,500 chars, ~375 tokens

    @Test fun eligibilityRules() {
        assertTrue(onDeviceEligible(article, SummaryLength.SHORT, AppLanguage.EN))
        assertTrue(onDeviceEligible(article, SummaryLength.SHORT, AppLanguage.JA))
        assertFalse(onDeviceEligible(article, SummaryLength.MEDIUM, AppLanguage.EN))
        assertFalse(onDeviceEligible(article, SummaryLength.SHORT, AppLanguage.ES))
        assertFalse(onDeviceEligible("short text", SummaryLength.SHORT, AppLanguage.EN)) // ≤ 400 chars
        assertFalse(onDeviceEligible("word ".repeat(4000), SummaryLength.SHORT, AppLanguage.EN)) // ≥ 4,000 tokens
        assertFalse(onDeviceEligible(article, SummaryLength.SHORT, null))
    }

    @Test fun bulletsBecomeSpokenSentences() =
        assertEquals("Rivers carry water. They shape valleys. People settle near them.", bulletsToProse("* Rivers carry water.\n• They shape valleys\n- People settle near them."))
}
