package app.pdfaudio.pdf

object TextCleaner {
    private val hyphenBreak = Regex("""(\p{L})-\r?\n(\p{L})""")
    private val digits = Regex("""\d""")

    fun clean(pages: List<PageText>, stripHeaders: Boolean): List<PageText> {
        val repeated = if (stripHeaders && pages.size >= 3) repeatedEdgeLines(pages) else emptySet()
        return pages.map { p ->
            val lines = p.text.lines()
            val kept = lines.filterIndexed { i, line -> !(isEdge(i, lines.size) && key(line) in repeated) }
            p.copy(text = hyphenBreak.replace(kept.joinToString("\n").trim(), "$1$2"))
        }
    }

    // A line is a header/footer if it sits in the first/last 2 lines of at least half the pages (digits ignored).
    private fun repeatedEdgeLines(pages: List<PageText>): Set<String> {
        val counts = HashMap<String, Int>()
        pages.forEach { p ->
            val lines = p.text.lines()
            lines.indices.filter { isEdge(it, lines.size) }.map { key(lines[it]) }.filter { it.isNotEmpty() }.toSet()
                .forEach { counts.merge(it, 1, Int::plus) }
        }
        return counts.filterValues { it * 2 >= pages.size }.keys
    }

    private fun isEdge(i: Int, size: Int) = i < 2 || i >= size - 2
    private fun key(line: String) = digits.replace(line.trim(), "#")
}
