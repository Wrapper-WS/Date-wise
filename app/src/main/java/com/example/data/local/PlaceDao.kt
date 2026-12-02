package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface PlaceReminderDao {
    @Query("SELECT * FROM place_reminders ORDER BY createdAt DESC, id DESC")
    fun observeAll(): Flow<List<PlaceReminderEntity>>

    @Query("SELECT * FROM place_reminders ORDER BY createdAt DESC, id DESC")
    suspend fun getAllOnce(): List<PlaceReminderEntity>

    @Query("SELECT * FROM place_reminders WHERE status = 'WAITING' ORDER BY createdAt DESC")
    suspend fun getActiveOnce(): List<PlaceReminderEntity>

    @Query("SELECT COUNT(*) FROM place_reminders WHERE status = 'WAITING'")
    suspend fun countActive(): Int

    @Query("SELECT * FROM place_reminders WHERE id = :id LIMIT 1")
    suspend fun getById(id: Long): PlaceReminderEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(reminder: PlaceReminderEntity): Long

    @Query("UPDATE place_reminders SET status = :status WHERE id = :id")
    suspend fun updateStatus(id: Long, status: String)

    @Query("UPDATE place_reminders SET lastRangAt = :lastRangAt WHERE id = :id")
    suspend fun updateLastRang(id: Long, lastRangAt: Long)

    @Query("DELETE FROM place_reminders WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM place_reminders")
    suspend fun deleteAll()
}

@Dao
interface SavedPlaceDao {
    @Query("SELECT * FROM saved_places ORDER BY createdAt ASC, id ASC")
    fun observeAll(): Flow<List<SavedPlaceEntity>>

    @Query("SELECT * FROM saved_places ORDER BY createdAt ASC, id ASC")
    suspend fun getAllOnce(): List<SavedPlaceEntity>

    @Query("SELECT * FROM saved_places WHERE LOWER(name) = LOWER(:name) LIMIT 1")
    suspend fun findByName(name: String): SavedPlaceEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(place: SavedPlaceEntity): Long

    @Query("DELETE FROM saved_places WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM saved_places")
    suspend fun deleteAll()
}
