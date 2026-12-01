package app.pdfaudio.audio

import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.nio.ByteBuffer
import java.nio.ByteOrder

class WavWriterTest {
    @get:Rule val tmp = TemporaryFolder()

    @Test
    fun headerAndLength() {
        val samples = FloatArray(1000) { 0.25f }.also { it[0] = 2.0f; it[1] = -3.0f }
        val out = tmp.newFile("a.wav")
        WavWriter.write(samples, 24_000, out)
        val bytes = out.readBytes()
        assertEquals(44 + 2000, bytes.size)
        val b = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        assertEquals("RIFF", String(bytes, 0, 4))
        assertEquals(36 + 2000, b.getInt(4))
        assertEquals("WAVE", String(bytes, 8, 4))
        assertEquals(1.toShort(), b.getShort(20)) // PCM
        assertEquals(1.toShort(), b.getShort(22)) // mono
        assertEquals(24_000, b.getInt(24))
        assertEquals(48_000, b.getInt(28)) // byte rate
        assertEquals(16.toShort(), b.getShort(34))
        assertEquals("data", String(bytes, 36, 4))
        assertEquals(2000, b.getInt(40))
        assertEquals(Short.MAX_VALUE, b.getShort(44)) // clamped from 2.0
        assertEquals((-Short.MAX_VALUE).toShort(), b.getShort(46)) // clamped from -3.0
    }

    @Test
    fun durationMatchesSampleCount() {
        val out = tmp.newFile("b.wav")
        WavWriter.write(FloatArray(48_000), 24_000, out)
        assertEquals(2000L, WavWriter.durationMs(out))
    }
}
