package com.example.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

enum class PlaceTrigger {
    ARRIVE,
    LEAVE,
}

enum class PlaceFrequency {
    JUST_ONCE,
    EVERY_TIME,
    ONCE_A_DAY,
}

enum class PlaceStatus {
    WAITING,
    DONE,
    PAUSED,
}

@Entity(tableName = "place_reminders")
data class PlaceReminderEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val name: String,
    val note: String = "",
    val latitude: Double,
    val longitude: Double,
    val radiusMeters: Int = 300,
    val trigger: String = PlaceTrigger.ARRIVE.name,
    val frequency: String = PlaceFrequency.JUST_ONCE.name,
    val restrictHours: Boolean = false,
    val startHour: Int = 8,
    val startMinute: Int = 0,
    val endHour: Int = 20,
    val endMinute: Int = 0,
    val allowedDaysCsv: String = "1,2,3,4,5,6,7",
    val status: String = PlaceStatus.WAITING.name,
    val createdAt: Long = System.currentTimeMillis(),
    val lastRangAt: Long? = null,
    val linkedEventId: Long? = null,
    val linkedFlyerPath: String? = null,
    val isTestReminder: Boolean = false,
    val ringLikeAlarm: Boolean = true,
) {
    val placeTrigger: PlaceTrigger
        get() = PlaceTrigger.entries.firstOrNull { it.name == trigger } ?: PlaceTrigger.ARRIVE

    val placeFrequency: PlaceFrequency
        get() = PlaceFrequency.entries.firstOrNull { it.name == frequency } ?: PlaceFrequency.JUST_ONCE

    val placeStatus: PlaceStatus
        get() = PlaceStatus.entries.firstOrNull { it.name == status } ?: PlaceStatus.WAITING

    val allowedDayNumbers: Set<Int>
        get() = allowedDaysCsv.split(",")
            .mapNotNull { it.trim().toIntOrNull() }
            .filter { it in 1..7 }
            .toSet()
            .ifEmpty { setOf(1, 2, 3, 4, 5, 6, 7) }
}

@Entity(tableName = "saved_places")
data class SavedPlaceEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val name: String,
    val latitude: Double,
    val longitude: Double,
    val createdAt: Long = System.currentTimeMillis(),
)
