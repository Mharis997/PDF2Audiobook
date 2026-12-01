package app.pdfaudio.data.entities

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "documents")
data class DocumentEntity(
    @PrimaryKey val id: String, // sha256 of first 1 MiB + size
    val uri: String,
    val title: String,
    val pageCount: Int,
    val language: String?,
    val available: Boolean,
    val addedAt: Long,
)
