package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface EventDao {
    @Query("SELECT * FROM events ORDER BY startDate ASC, startTime ASC, id ASC")
    fun observeAllEvents(): Flow<List<EventEntity>>

    @Query("SELECT * FROM events ORDER BY startDate ASC, startTime ASC, id ASC")
    suspend fun getAllEventsOnce(): List<EventEntity>

    @Query("SELECT * FROM events WHERE id = :id LIMIT 1")
    fun observeEventById(id: Long): Flow<EventEntity?>

    @Query("SELECT * FROM events WHERE id = :id LIMIT 1")
    suspend fun getEventById(id: Long): EventEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertEvent(event: EventEntity): Long

    @Query("UPDATE events SET status = :status WHERE id = :id")
    suspend fun updateStatus(id: Long, status: String)

    @Query(
        "UPDATE events SET calendarEventId = :calendarEventId, " +
            "phoneCalendarId = :phoneCalendarId, " +
            "deviceCalendarEventId = :calendarEventId " +
            "WHERE id = :id",
    )
    suspend fun updateCalendarLink(id: Long, calendarEventId: Long?, phoneCalendarId: Long?)

    @Query("DELETE FROM events WHERE id = :id")
    suspend fun deleteEventById(id: Long)

    @Query("DELETE FROM events")
    suspend fun deleteAllEvents()
}

@Dao
interface WaitingItemDao {
    @Query("SELECT * FROM waiting_items ORDER BY createdAt DESC")
    fun observeAllWaiting(): Flow<List<WaitingItemEntity>>

    @Query("SELECT * FROM waiting_items WHERE status = 'WAITING' ORDER BY createdAt ASC")
    suspend fun getPendingItemsOnce(): List<WaitingItemEntity>

    @Query("SELECT * FROM waiting_items WHERE status = 'READY' ORDER BY createdAt ASC")
    suspend fun getReadyItemsOnce(): List<WaitingItemEntity>

    @Query("SELECT * FROM waiting_items WHERE id = :id LIMIT 1")
    suspend fun getById(id: Long): WaitingItemEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(item: WaitingItemEntity): Long

    @Update
    suspend fun update(item: WaitingItemEntity)

    @Query("DELETE FROM waiting_items WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM waiting_items")
    suspend fun deleteAll()
}
