package app.pdfaudio.pdf

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TextCleanerTest {
    private val words = listOf("alpha", "bravo", "charlie", "delta", "echo", "foxtrot")

    // Body lines must differ in words, not just digits, or they'd look like a repeated header.
    private fun report(n: Int) = (1..n).map { i ->
        PageText(i - 1, "ACME Annual Report\nBody text about ${words[i - 1]}.\nMore on ${words[i - 1]} here.\n$i")
    }

    @Test
    fun removesRepeatedHeaderFooter() {
        val cleaned = TextCleaner.clean(report(6), stripHeaders = true)
        cleaned.forEach { p ->
            assertFalse(p.text, p.text.contains("ACME Annual Report"))
            assertFalse(p.text, p.text.lines().any { it.trim() == "${p.index + 1}" })
            assertTrue(p.text, p.text.contains("Body text about ${words[p.index]}."))
        }
    }

    @Test
    fun keepsHeadersWhenDisabled() {
        val cleaned = TextCleaner.clean(report(6), stripHeaders = false)
        assertTrue(cleaned.all { it.text.contains("ACME Annual Report") })
    }

    @Test
    fun keepsLinesOnFewerThanHalfThePages() {
        val pages = report(6).mapIndexed { i, p -> if (i < 2) p else p.copy(text = p.text.replace("ACME Annual Report", "Chapter ${i}")) }
        val cleaned = TextCleaner.clean(pages, stripHeaders = true)
        assertTrue(cleaned[0].text.contains("ACME Annual Report"))
    }

    @Test
    fun singlePageDocumentKeepsEverything() {
        val page = listOf(PageText(0, "Title\nBody.\nEnd"))
        assertEquals("Title\nBody.\nEnd", TextCleaner.clean(page, stripHeaders = true)[0].text)
    }

    @Test
    fun joinsHyphenatedLineBreak() {
        val cleaned = TextCleaner.clean(listOf(PageText(0, "infor-\nmation")), stripHeaders = false)
        assertEquals("information", cleaned[0].text)
    }
}
