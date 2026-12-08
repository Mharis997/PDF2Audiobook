package app.pdfaudio.data

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import app.pdfaudio.audio.GenerationWorker
import app.pdfaudio.data.daos.ChunkDao
import app.pdfaudio.data.daos.DocumentDao
import app.pdfaudio.data.entities.DocumentEntity
import app.pdfaudio.pdf.PdfTextExtractor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import java.io.File
import java.security.MessageDigest

class DocumentRepository(
    private val context: Context,
    private val dao: DocumentDao,
    private val extractor: PdfTextExtractor,
    private val chunks: ChunkDao,
) {
    val documents = dao.all()

    suspend fun import(uri: Uri): DocumentEntity = withContext(Dispatchers.IO) {
        try {
            context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        } catch (_: SecurityException) {
            // Not a SAF document (e.g. file://); nothing to persist.
        }
        val id = fingerprint(uri)
        // Same file picked again (maybe moved or re-shared): point the existing entry at the new location.
        dao.get(id)?.let { existing ->
            if (existing.uri != uri.toString() || !existing.available) dao.relocate(id, uri.toString())
            return@withContext existing.copy(uri = uri.toString(), available = true)
        }
        // Password-protected files get their page count once the password is known.
        val pages = runCatching { extractor.pageCount(uri) }.getOrDefault(0)
        DocumentEntity(id, uri.toString(), displayName(uri), pages, null, true, System.currentTimeMillis())
            .also { dao.insert(it) }
    }

    suspend fun refreshAvailability() = withContext(Dispatchers.IO) {
        for (doc in dao.all().first()) {
            val readable = runCatching { context.contentResolver.openInputStream(Uri.parse(doc.uri))!!.close() }.isSuccess
            if (readable != doc.available) dao.setAvailable(doc.id, readable)
        }
    }

    /** Removes the document, its generated audio and cached text; [cancel] stops jobs still running for it. */
    suspend fun delete(docId: String, textDir: File, cancel: (String) -> Unit) = withContext(Dispatchers.IO) {
        for (job in chunks.jobsFor(docId)) {
            cancel(job)
            GenerationWorker.audioDir(context, job).deleteRecursively()
        }
        chunks.deleteFor(docId)
        textDir.listFiles { f -> f.name.startsWith("$docId-") }?.forEach { it.delete() }
        this@DocumentRepository.dao.delete(docId)
    }

    private fun fingerprint(uri: Uri): String {
        val digest = MessageDigest.getInstance("SHA-256")
        var size = 0L
        context.contentResolver.openInputStream(uri)!!.use { input ->
            val buf = ByteArray(64 * 1024)
            while (true) {
                val n = input.read(buf)
                if (n < 0) break
                if (size < HEAD_BYTES) digest.update(buf, 0, minOf(n.toLong(), HEAD_BYTES - size).toInt())
                size += n
            }
        }
        digest.update(size.toString().toByteArray())
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    private fun displayName(uri: Uri): String {
        val name = runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) c.getString(0) else null
            }
        }.getOrNull() ?: uri.lastPathSegment ?: "Untitled"
        return name.removeSuffix(".pdf").removeSuffix(".PDF")
    }

    private companion object {
        const val HEAD_BYTES = 1L shl 20
    }
}
