package app.pdfaudio.audio

import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder

object WavWriter {
    /** Writes 16-bit mono PCM; samples are clamped to [-1, 1]. */
    fun write(samples: FloatArray, sampleRate: Int, out: File) {
        val dataLen = samples.size * 2
        val buf = ByteBuffer.allocate(44 + dataLen).order(ByteOrder.LITTLE_ENDIAN)
        buf.put("RIFF".toByteArray()).putInt(36 + dataLen).put("WAVE".toByteArray())
        buf.put("fmt ".toByteArray()).putInt(16).putShort(1).putShort(1)
            .putInt(sampleRate).putInt(sampleRate * 2).putShort(2).putShort(16)
        buf.put("data".toByteArray()).putInt(dataLen)
        for (s in samples) buf.putShort((s.coerceIn(-1f, 1f) * Short.MAX_VALUE).toInt().toShort())
        out.writeBytes(buf.array())
    }

    /** Duration from the header; walks chunks because engines may add LIST/other chunks before "data". */
    fun durationMs(file: File): Long = RandomAccessFile(file, "r").use { raf ->
        var byteRate = 0
        var pos = 12L
        val hdr = ByteArray(8)
        while (pos + 8 <= raf.length()) {
            raf.seek(pos)
            raf.readFully(hdr)
            val id = String(hdr, 0, 4)
            val size = ByteBuffer.wrap(hdr, 4, 4).order(ByteOrder.LITTLE_ENDIAN).int.toLong() and 0xffffffffL
            if (id == "fmt ") {
                val fmt = ByteArray(12).also { raf.readFully(it) }
                byteRate = ByteBuffer.wrap(fmt, 8, 4).order(ByteOrder.LITTLE_ENDIAN).int
            }
            if (id == "data" && byteRate > 0) return@use minOf(size, raf.length() - pos - 8) * 1000 / byteRate
            pos += 8 + size + (size and 1)
        }
        0L
    }
}
