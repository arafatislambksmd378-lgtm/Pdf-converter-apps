package com.arena.pdfcreator.domain

import android.content.Context
import android.net.Uri
import com.arena.pdfcreator.database.DocumentDao
import com.arena.pdfcreator.database.DocumentEntity
import com.arena.pdfcreator.database.FavoriteDao
import com.arena.pdfcreator.database.FavoriteEntity
import com.arena.pdfcreator.database.HistoryDao
import com.arena.pdfcreator.database.HistoryEntity
import com.arena.pdfcreator.file.FileStore
import com.arena.pdfcreator.pdf.PdfIo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Single source of truth for the file manager, recents, favorites and history.
 * Rows hold a reference (path or uri) and lightweight metadata only.
 */
class DocumentRepository(
    private val context: Context,
    private val documentDao: DocumentDao,
    private val historyDao: HistoryDao,
    private val favoriteDao: FavoriteDao,
    private val fileStore: FileStore
) {

    fun observeAll(): Flow<List<DocumentEntity>> = documentDao.observeAll()
    fun observeFavorites(): Flow<List<DocumentEntity>> = documentDao.observeFavorites()
    fun observeRecent(limit: Int = 40): Flow<List<DocumentEntity>> = documentDao.observeRecent(limit)
    fun observeCreated(): Flow<List<DocumentEntity>> = documentDao.observeBySource("created")
    fun observeImported(): Flow<List<DocumentEntity>> = documentDao.observeBySource("imported")
    fun observeHistory(): Flow<List<HistoryEntity>> = historyDao.observeRecent()
    fun observeFavoriteTools(): Flow<List<FavoriteEntity>> = favoriteDao.observeAll()
    fun search(query: String): Flow<List<DocumentEntity>> = documentDao.search(query)

    suspend fun documentById(id: Long): DocumentEntity? = documentDao.byId(id)

    suspend fun registerFile(file: File, source: String = "created", originTool: String? = null): Long =
        withContext(Dispatchers.IO) {
            val pageCount = if (file.name.endsWith(".pdf", true)) {
                runCatching { PdfIo.pageCount(file) }.getOrDefault(0)
            } else 0
            val now = System.currentTimeMillis()
            documentDao.insert(
                DocumentEntity(
                    displayName = file.name,
                    uri = file.absolutePath,
                    sizeBytes = file.length(),
                    pageCount = pageCount,
                    mimeType = if (file.name.endsWith(".pdf", true)) "application/pdf" else "application/octet-stream",
                    createdAt = now,
                    modifiedAt = now,
                    lastOpenedAt = now,
                    isFavorite = false,
                    source = source,
                    originTool = originTool
                )
            )
        }

    suspend fun registerUri(uri: Uri, displayName: String, pageCount: Int, sizeBytes: Long): Long =
        withContext(Dispatchers.IO) {
            val now = System.currentTimeMillis()
            documentDao.insert(
                DocumentEntity(
                    displayName = displayName,
                    uri = uri.toString(),
                    sizeBytes = sizeBytes,
                    pageCount = pageCount,
                    mimeType = "application/pdf",
                    createdAt = now,
                    modifiedAt = now,
                    lastOpenedAt = now,
                    source = "imported"
                )
            )
        }

    suspend fun recordHistory(toolId: String, title: String, summary: String, outputs: List<String>, success: Boolean, errorCode: String? = null) {
        withContext(Dispatchers.IO) {
            historyDao.insert(
                HistoryEntity(
                    toolId = toolId,
                    title = title,
                    inputSummary = summary,
                    outputUris = outputs.joinToString("\n"),
                    timestamp = System.currentTimeMillis(),
                    success = success,
                    errorCode = errorCode
                )
            )
        }
    }

    suspend fun clearHistory() = withContext(Dispatchers.IO) { historyDao.clear() }

    suspend fun toggleDocumentFavorite(id: Long, favorite: Boolean) =
        withContext(Dispatchers.IO) { documentDao.setFavorite(id, favorite) }

    suspend fun toggleToolFavorite(toolId: String, favorite: Boolean) = withContext(Dispatchers.IO) {
        if (favorite) favoriteDao.add(FavoriteEntity(toolId, System.currentTimeMillis()))
        else favoriteDao.remove(toolId)
    }

    suspend fun rename(id: Long, newName: String) = withContext(Dispatchers.IO) {
        val entity = documentDao.byId(id) ?: return@withContext
        val file = File(entity.uri)
        val target = File(file.parentFile, newName).let { if (it.exists()) file else it }
        if (file.exists() && target != file && !target.exists()) {
            file.renameTo(target)
        }
        documentDao.rename(id, target.name, System.currentTimeMillis())
    }

    suspend fun delete(ids: List<Long>) = withContext(Dispatchers.IO) {
        ids.forEach { id ->
            val entity = documentDao.byId(id) ?: return@forEach
            val file = File(entity.uri)
            if (file.exists() && file.parentFile?.canonicalPath?.startsWith(fileStore.documentsDir.canonicalPath) == true) {
                file.delete()
            }
        }
        documentDao.deleteAll(ids)
    }

    suspend fun deletePhysical(file: File) = withContext(Dispatchers.IO) {
        if (file.exists() && file.parentFile?.canonicalPath?.startsWith(fileStore.documentsDir.canonicalPath) == true) {
            file.delete()
        }
    }

    suspend fun touchOpened(id: Long) = withContext(Dispatchers.IO) {
        documentDao.touchOpened(id, System.currentTimeMillis())
    }

    suspend fun refreshMetadata(id: Long) = withContext(Dispatchers.IO) {
        val entity = documentDao.byId(id) ?: return@withContext
        val file = File(entity.uri)
        if (!file.exists()) {
            documentDao.delete(id)
            return@withContext
        }
        val pages = runCatching { PdfIo.pageCount(file) }.getOrDefault(entity.pageCount)
        documentDao.update(entity.copy(sizeBytes = file.length(), pageCount = pages, modifiedAt = file.lastModified()))
    }

    /** Files present on disk but missing from the database (e.g. after restore). */
    suspend fun reconcileDisk() = withContext(Dispatchers.IO) {
        val files = fileStore.documentsDir.walkTopDown().filter { it.isFile && it.extension == "pdf" }.toList()
        val known = files.mapNotNull { runCatching { documentDao.byUri(it.absolutePath) }.getOrNull() }.map { it.uri }.toSet()
        files.filter { it.absolutePath !in known }.forEach { registerFile(it, source = "created") }
    }
}
