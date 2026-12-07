package com.arena.pdfcreator.database

import androidx.room.Database
import androidx.room.RoomDatabase

@Database(
    entities = [DocumentEntity::class, HistoryEntity::class, FavoriteEntity::class],
    version = 1,
    exportSchema = false
)
abstract class PdfCreatorDatabase : RoomDatabase() {
    abstract fun documentDao(): DocumentDao
    abstract fun historyDao(): HistoryDao
    abstract fun favoriteDao(): FavoriteDao
}
