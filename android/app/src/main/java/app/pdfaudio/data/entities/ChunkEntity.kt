package app.pdfaudio.data.entities

import androidx.room.Entity

@Entity(tableName = "chunks", primaryKeys = ["jobId", "index"])
data class ChunkEntity(
    val jobId: String,
    val index: Int,
    val text: String,
    val file: String?,
    val done: Boolean,
)
