package app.pdfaudio.lang

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SentenceSplitterTest {
    @Test
    fun splitsEnglishKeepsAbbreviation() {
        val s = SentenceSplitter.split("Dr. Smith arrived. He sat.", AppLanguage.EN)
        assertEquals(2, s.size)
        assertTrue(s[0].startsWith("Dr. Smith"))
    }

    @Test
    fun splitsChinese() {
        assertEquals(2, SentenceSplitter.split("你好。今天下雨。", AppLanguage.ZH).size)
    }

    @Test
    fun splitsHindiDanda() {
        assertEquals(2, SentenceSplitter.split("यह एक है। यह दो है।", AppLanguage.HI).size)
    }

    @Test
    fun longSentenceSplitAtCommaUnderMax() {
        val clause = "the quick brown fox jumps over the lazy dog again and again"
        val sentence = List(12) { clause }.joinToString(", ") + "."
        assertTrue(sentence.length > 700)
        val parts = SentenceSplitter.split(sentence, AppLanguage.EN)
        assertTrue(parts.size > 1)
        assertTrue(parts.all { it.length <= 300 })
        assertEquals(sentence.filterNot { it.isWhitespace() }, parts.joinToString("").filterNot { it.isWhitespace() })
    }

    @Test
    fun longSentenceWithoutPunctuationSplitsAtSpace() {
        val sentence = List(100) { "word" }.joinToString(" ")
        val parts = SentenceSplitter.split(sentence, AppLanguage.EN)
        assertTrue(parts.all { it.length <= 300 })
        assertTrue(parts.none { it.startsWith(" ") || it.endsWith(" ") })
    }

    @Test
    fun noBlankSentences() {
        assertEquals(listOf("A."), SentenceSplitter.split("\n\n  A.  \n", AppLanguage.EN))
    }
}
