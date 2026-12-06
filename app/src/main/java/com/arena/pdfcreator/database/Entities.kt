package com.arena.pdfcreator.database

import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * A document known to the application. [uri] is the durable content URI or an
 * absolute path inside app storage. We never copy large PDFs into Room.
 */
@Entity(tableName = "documents")
data class DocumentEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val displayName: String,
    val uri: String,
    val sizeBytes: Long,
    val pageCount: Int,
    val mimeType: String,
    val createdAt: Long,
    val modifiedAt: Long,
    val lastOpenedAt: Long,
    val isFavorite: Boolean = false,
    val source: String = "created",
    val originTool: String? = null
)

@Entity(tableName = "history")
data class HistoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val toolId: String,
    val title: String,
    val inputSummary: String,
    val outputUris: String,
    val timestamp: Long,
    val success: Boolean,
    val errorCode: String? = null
)

@Entity(tableName = "favorites")
data class FavoriteEntity(
    @PrimaryKey val toolId: String,
    val addedAt: Long
)
