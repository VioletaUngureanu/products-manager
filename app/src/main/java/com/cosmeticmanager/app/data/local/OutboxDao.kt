package com.cosmeticmanager.app.data.local

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.Query

/**
 * DAO for the outbox table. All functions are `suspend` (run off the main thread).
 */
@Dao
interface OutboxDao {

    @Insert
    suspend fun insert(entry: OutboxEntity): Long

    /** Pending operations in the order they were made — replay oldest-first. */
    @Query("SELECT * FROM outbox ORDER BY seq ASC")
    suspend fun pending(): List<OutboxEntity>

    @Delete
    suspend fun delete(entry: OutboxEntity)

    @Query("DELETE FROM outbox WHERE localProductId = :localProductId")
    suspend fun deleteForProduct(localProductId: Long)
}
