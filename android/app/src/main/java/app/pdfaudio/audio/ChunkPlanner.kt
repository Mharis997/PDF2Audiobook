package app.pdfaudio.audio

object ChunkPlanner {
    /** Groups sentences into audio chunks; the first is tiny so playback starts within seconds. */
    fun plan(sentences: List<String>, firstChunkSentences: Int = 2, maxChars: Int = 1500): List<String> {
        if (sentences.isEmpty()) return emptyList()
        val chunks = mutableListOf(sentences.take(firstChunkSentences).joinToString(" "))
        val current = StringBuilder()
        for (s in sentences.drop(firstChunkSentences)) {
            if (current.isNotEmpty() && current.length + 1 + s.length > maxChars) {
                chunks += current.toString()
                current.clear()
            }
            if (current.isNotEmpty()) current.append(' ')
            current.append(s)
        }
        if (current.isNotEmpty()) chunks += current.toString()
        return chunks
    }
}
