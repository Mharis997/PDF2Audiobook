package app.pdfaudio.audio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ChunkPlannerTest {
    private val sentences = List(40) { i -> "Sentence number $i is here with some words." }

    @Test fun firstChunkIsShort() = assertEquals("${sentences[0]} ${sentences[1]}", ChunkPlanner.plan(sentences)[0])

    @Test fun chunksRespectMax() {
        val chunks = ChunkPlanner.plan(sentences, maxChars = 200)
        assertTrue(chunks.all { it.length <= 200 })
        assertTrue(chunks.size > 2)
    }

    @Test fun keepsAllTextInOrder() = assertEquals(sentences.joinToString(" "), ChunkPlanner.plan(sentences, maxChars = 300).joinToString(" "))

    @Test fun oversizedSentenceGetsOwnChunk() {
        val long = "x".repeat(500)
        assertEquals(listOf("a. b.", long, "c."), ChunkPlanner.plan(listOf("a.", "b.", long, "c."), maxChars = 100))
    }

    @Test fun emptyInputNoChunks() = assertEquals(emptyList<String>(), ChunkPlanner.plan(emptyList()))
}
