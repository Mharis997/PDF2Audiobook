package app.pdfaudio.data.entities

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

enum class SummaryLength { SHORT, MEDIUM, DETAILED }
enum class SummarySource { ON_DEVICE, CLOUD }

@Entity(tableName = "summaries", indices = [Index("docId", "length")])
data class SummaryEntity(
    @PrimaryKey val id: String,
    val docId: String,
    val length: SummaryLength,
    val language: String,
    val text: String,
    val source: SummarySource,
    val remoteId: String?,
    val createdAt: Long,
)
