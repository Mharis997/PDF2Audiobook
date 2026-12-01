package app.pdfaudio.data

import androidx.room.Database
import androidx.room.RoomDatabase
import app.pdfaudio.data.daos.ChunkDao
import app.pdfaudio.data.daos.DocumentDao
import app.pdfaudio.data.daos.SummaryDao
import app.pdfaudio.data.entities.ChunkEntity
import app.pdfaudio.data.entities.DocumentEntity
import app.pdfaudio.data.entities.SummaryEntity

// shortcut: exportSchema = false, so no migration history; turn on with a schema dir before the first DB change after launch.
@Database(entities = [DocumentEntity::class, ChunkEntity::class, SummaryEntity::class], version = 1, exportSchema = false)
abstract class AppDatabase : RoomDatabase() {
    abstract fun documentDao(): DocumentDao
    abstract fun chunkDao(): ChunkDao
    abstract fun summaryDao(): SummaryDao
}

fun jobId(docId: String, voiceId: String, range: IntRange): String = "$docId|$voiceId|${range.first}-${range.last}"
fun summaryJobId(summaryId: String, voiceId: String): String = "sum:$summaryId|$voiceId"
