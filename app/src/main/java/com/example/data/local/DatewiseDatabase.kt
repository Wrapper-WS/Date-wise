package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.flow.Flow

@Database(
    entities = [
        EventEntity::class,
        WaitingItemEntity::class,
        PlaceReminderEntity::class,
        SavedPlaceEntity::class,
    ],
    version = 5,
    exportSchema = false,
)
abstract class DatewiseDatabase : RoomDatabase() {
    abstract fun eventDao(): EventDao
    abstract fun waitingItemDao(): WaitingItemDao
    abstract fun placeReminderDao(): PlaceReminderDao
    abstract fun savedPlaceDao(): SavedPlaceDao

    companion object {
        private val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE events ADD COLUMN sourceType TEXT NOT NULL DEFAULT 'MANUAL'")
            }
        }

        private val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `place_reminders` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `name` TEXT NOT NULL,
                        `note` TEXT NOT NULL,
                        `latitude` REAL NOT NULL,
                        `longitude` REAL NOT NULL,
                        `radiusMeters` INTEGER NOT NULL,
                        `trigger` TEXT NOT NULL,
                        `frequency` TEXT NOT NULL,
                        `restrictHours` INTEGER NOT NULL,
                        `startHour` INTEGER NOT NULL,
                        `startMinute` INTEGER NOT NULL,
                        `endHour` INTEGER NOT NULL,
                        `endMinute` INTEGER NOT NULL,
                        `allowedDaysCsv` TEXT NOT NULL,
                        `status` TEXT NOT NULL,
                        `createdAt` INTEGER NOT NULL,
                        `lastRangAt` INTEGER,
                        `linkedEventId` INTEGER,
                        `linkedFlyerPath` TEXT,
                        `isTestReminder` INTEGER NOT NULL
                    )
                    """.trimIndent(),
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `saved_places` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `name` TEXT NOT NULL,
                        `latitude` REAL NOT NULL,
                        `longitude` REAL NOT NULL,
                        `createdAt` INTEGER NOT NULL
                    )
                    """.trimIndent(),
                )
            }
        }

        private val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE events ADD COLUMN ringLikeAlarm INTEGER NOT NULL DEFAULT 1")
                db.execSQL("ALTER TABLE place_reminders ADD COLUMN ringLikeAlarm INTEGER NOT NULL DEFAULT 1")
            }
        }

        private val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE events ADD COLUMN calendarEventId INTEGER")
                db.execSQL("ALTER TABLE events ADD COLUMN phoneCalendarId INTEGER")
                db.execSQL("UPDATE events SET calendarEventId = deviceCalendarEventId WHERE deviceCalendarEventId IS NOT NULL")
            }
        }

        @Volatile
        private var instance: DatewiseDatabase? = null

        fun getInstance(context: Context): DatewiseDatabase {
            return instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    DatewiseDatabase::class.java,
                    "datewise.db",
                )
                    .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5)
                    .build()
                    .also { instance = it }
            }
        }
    }
}

class LocalScheduleRepository(
    private val eventDao: EventDao,
    private val waitingItemDao: WaitingItemDao,
    private val placeReminderDao: PlaceReminderDao? = null,
    private val savedPlaceDao: SavedPlaceDao? = null,
) {
    val allEvents: Flow<List<EventEntity>> = eventDao.observeAllEvents()
    val waitingItems: Flow<List<WaitingItemEntity>> = waitingItemDao.observeAllWaiting()
    val placeReminders: Flow<List<PlaceReminderEntity>>? = placeReminderDao?.observeAll()
    val savedPlaces: Flow<List<SavedPlaceEntity>>? = savedPlaceDao?.observeAll()

    fun observeEvent(id: Long): Flow<EventEntity?> = eventDao.observeEventById(id)

    suspend fun getAllEventsOnce(): List<EventEntity> = eventDao.getAllEventsOnce()

    suspend fun getEventById(id: Long): EventEntity? = eventDao.getEventById(id)

    suspend fun saveEvent(event: EventEntity): Long = eventDao.upsertEvent(event)

    suspend fun updateStatus(id: Long, status: EventStatus) =
        eventDao.updateStatus(id, status.name)

    suspend fun updateCalendarLink(id: Long, calendarEventId: Long?, phoneCalendarId: Long?) =
        eventDao.updateCalendarLink(id, calendarEventId, phoneCalendarId)

    suspend fun deleteEvent(id: Long) = eventDao.deleteEventById(id)

    suspend fun enqueueWaiting(item: WaitingItemEntity): Long = waitingItemDao.insert(item)

    suspend fun getPendingWaiting(): List<WaitingItemEntity> = waitingItemDao.getPendingItemsOnce()

    suspend fun getReadyWaiting(): List<WaitingItemEntity> = waitingItemDao.getReadyItemsOnce()

    suspend fun getWaitingById(id: Long): WaitingItemEntity? = waitingItemDao.getById(id)

    suspend fun updateWaiting(item: WaitingItemEntity) = waitingItemDao.update(item)

    suspend fun deleteWaiting(id: Long) = waitingItemDao.deleteById(id)

    suspend fun getActivePlaceCount(): Int = placeReminderDao?.countActive() ?: 0

    suspend fun getActivePlaceRemindersOnce(): List<PlaceReminderEntity> =
        placeReminderDao?.getActiveOnce().orEmpty()

    suspend fun getPlaceReminderById(id: Long): PlaceReminderEntity? =
        placeReminderDao?.getById(id)

    suspend fun savePlaceReminder(reminder: PlaceReminderEntity): Long =
        placeReminderDao?.upsert(reminder) ?: 0L

    suspend fun updatePlaceReminderStatus(id: Long, status: PlaceStatus) {
        placeReminderDao?.updateStatus(id, status.name)
    }

    suspend fun deletePlaceReminder(id: Long) {
        placeReminderDao?.deleteById(id)
    }

    suspend fun saveMyPlace(name: String, latitude: Double, longitude: Double): Long {
        val dao = savedPlaceDao ?: return 0L
        val existing = dao.findByName(name.trim())
        val entity = SavedPlaceEntity(
            id = existing?.id ?: 0L,
            name = name.trim(),
            latitude = latitude,
            longitude = longitude,
            createdAt = existing?.createdAt ?: System.currentTimeMillis(),
        )
        return dao.upsert(entity)
    }

    suspend fun deleteMyPlace(id: Long) {
        savedPlaceDao?.deleteById(id)
    }

    suspend fun clearAllData() {
        eventDao.deleteAllEvents()
        waitingItemDao.deleteAll()
        placeReminderDao?.deleteAll()
        savedPlaceDao?.deleteAll()
    }
}
