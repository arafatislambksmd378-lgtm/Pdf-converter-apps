package com.universalai.agentbuilder.data.local

import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.RoomDatabase

/** Single-table JSON response cache — keeps the app useful offline with honest staleness. */
@Entity(tableName = "cached_responses")
data class CachedResponse(
    @PrimaryKey val key: String,
    val json: String,
    val fetchedAtEpochMs: Long,
)

@Dao
interface CacheDao {
    @Query("SELECT * FROM cached_responses WHERE `key` = :key LIMIT 1")
    suspend fun get(key: String): CachedResponse?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun put(entry: CachedResponse)

    @Query("DELETE FROM cached_responses WHERE `key` = :key")
    suspend fun clear(key: String)
}

@Database(entities = [CachedResponse::class], version = 1, exportSchema = true)
abstract class CacheDatabase : RoomDatabase() {
    abstract fun cacheDao(): CacheDao
}
