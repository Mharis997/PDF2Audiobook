package app.pdfaudio.data.daos

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import app.pdfaudio.data.entities.ChunkEntity
import app.pdfaudio.data.entities.DocumentEntity
import app.pdfaudio.data.entities.SummaryEntity
import app.pdfaudio.data.entities.SummaryLength
import kotlinx.coroutines.flow.Flow

@Dao
interface DocumentDao {
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun insert(doc: DocumentEntity)
    @Query("SELECT * FROM documents WHERE id = :id") suspend fun get(id: String): DocumentEntity?
    @Query("SELECT * FROM documents ORDER BY addedAt DESC") fun all(): Flow<List<DocumentEntity>>
    @Query("UPDATE documents SET available = :available WHERE id = :id") suspend fun setAvailable(id: String, available: Boolean)
    @Query("UPDATE documents SET language = :language WHERE id = :id") suspend fun setLanguage(id: String, language: String?)
    @Query("UPDATE documents SET pageCount = :pageCount WHERE id = :id") suspend fun setPageCount(id: String, pageCount: Int)
    @Query("UPDATE documents SET uri = :uri, available = 1 WHERE id = :id") suspend fun relocate(id: String, uri: String)
    @Query("DELETE FROM documents WHERE id = :id") suspend fun delete(id: String)
}

@Dao
interface ChunkDao {
    @Query("SELECT * FROM chunks WHERE jobId = :jobId ORDER BY `index`") fun observe(jobId: String): Flow<List<ChunkEntity>>
    @Query("SELECT * FROM chunks WHERE jobId = :jobId ORDER BY `index`") suspend fun list(jobId: String): List<ChunkEntity>
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun insertAll(chunks: List<ChunkEntity>)
    @Query("SELECT DISTINCT jobId FROM chunks WHERE jobId LIKE :docId || '|%'") suspend fun jobsFor(docId: String): List<String>
    @Query("DELETE FROM chunks WHERE jobId LIKE :docId || '|%'") suspend fun deleteFor(docId: String)
    @Query("UPDATE chunks SET file = :file, done = 1 WHERE jobId = :jobId AND `index` = :index")
    suspend fun markDone(jobId: String, index: Int, file: String)
}

@Dao
interface SummaryDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insert(summary: SummaryEntity)
    @Query("SELECT * FROM summaries WHERE id = :id") suspend fun get(id: String): SummaryEntity?
    @Query("SELECT * FROM summaries WHERE docId = :docId AND length = :length ORDER BY createdAt DESC LIMIT 1")
    suspend fun find(docId: String, length: SummaryLength): SummaryEntity?
}
