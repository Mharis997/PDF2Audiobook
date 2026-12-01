package app.pdfaudio.lang

import java.text.BreakIterator
import java.util.Locale

object SentenceSplitter {
    private val abbreviations = setOf(
        "dr", "mr", "mrs", "ms", "prof", "st", "jr", "sr", "vs", "etc", "e.g", "i.e", "no", "fig", "vol",
        "sra", "srta", "mme", "mlle", "sig",
    )
    private val clauseBreaks = charArrayOf(',', ';', ':', '、', '，', '；')

    fun split(text: String, lang: AppLanguage, maxChars: Int = 300): List<String> {
        val it = BreakIterator.getSentenceInstance(Locale.forLanguageTag(lang.tag))
        it.setText(text)
        val raw = mutableListOf<String>()
        var start = it.first()
        var end = it.next()
        while (end != BreakIterator.DONE) {
            text.substring(start, end).trim().takeIf { it.isNotEmpty() }?.let(raw::add)
            start = end
            end = it.next()
        }
        return mergeAbbreviations(raw).flatMap { splitLong(it, maxChars) }
    }

    // JDK/ICU break after "Dr." and initials; glue those back onto the next segment.
    private fun mergeAbbreviations(parts: List<String>): List<String> {
        val out = mutableListOf<String>()
        var carry = ""
        for (p in parts) {
            val s = if (carry.isEmpty()) p else "$carry $p"
            val lastWord = s.substringAfterLast(' ').removeSuffix(".").lowercase()
            val endsWithAbbrev = s.endsWith(".") && (lastWord in abbreviations || (lastWord.length == 1 && lastWord[0].isLetter()))
            if (endsWithAbbrev) carry = s else { out += s; carry = "" }
        }
        if (carry.isNotEmpty()) out += carry
        return out
    }

    private fun splitLong(sentence: String, maxChars: Int): List<String> {
        val out = mutableListOf<String>()
        var rest = sentence
        while (rest.length > maxChars) {
            val window = rest.substring(0, maxChars)
            val cut = window.lastIndexOfAny(clauseBreaks).takeIf { it > 0 }?.plus(1)
                ?: window.lastIndexOf(' ').takeIf { it > 0 }
                ?: maxChars
            out += rest.substring(0, cut).trim()
            rest = rest.substring(cut).trim()
        }
        if (rest.isNotEmpty()) out += rest
        return out
    }
}
