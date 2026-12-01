package app.pdfaudio.audio

import android.content.Context
import android.media.MediaMetadataRetriever
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.pdfaudio.data.AppDatabase
import app.pdfaudio.data.entities.ChunkEntity
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import kotlin.math.PI
import kotlin.math.sin

/** Device test: run with ./gradlew :app:connectedDebugAndroidTest on a phone. */
@RunWith(AndroidJUnit4::class)
class ExporterTest {
    @Test
    fun exportsPlayableM4a() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        val job = "export-test"
        val chunks = (0..2).map { i ->
            val f = File(context.cacheDir, "e$i.wav")
            WavWriter.write(FloatArray(24_000) { s -> 0.3f * sin(2 * PI * 440 * s / 24_000).toFloat() }, 24_000, f)
            ChunkEntity(job, i, "t", f.absolutePath, true)
        }
        db.chunkDao().insertAll(chunks)
        val uri = Exporter(context, db.chunkDao()).export(job, "Exporter test", speed = 1.5f, pitch = 1.0f) {}
        val ms = MediaMetadataRetriever().run {
            context.contentResolver.openFileDescriptor(uri, "r")!!.use { setDataSource(it.fileDescriptor) }
            extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)!!.toLong().also { release() }
        }
        assertEquals(2000.0, ms.toDouble(), 100.0)
        context.contentResolver.delete(uri, null, null)
        db.close()
    }
}
