package com.example.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

enum class EventStatus {
    GOING,
    MAYBE,
    NOT_GOING;

    companion object {
        fun fromString(raw: String?): EventStatus =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: GOING
    }
}

enum class WaitingKind {
    FLYER,
    MESSAGE;

    companion object {
        fun fromString(raw: String?): WaitingKind =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: FLYER
    }
}

enum class WaitingStatus {
    WAITING,
    READY,
    FAILED;

    companion object {
        fun fromString(raw: String?): WaitingStatus =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: WAITING
    }
}

enum class EventSourceType {
    MANUAL,
    FLYER,
    MESSAGE;

    companion object {
        fun fromString(raw: String?): EventSourceType =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: MANUAL
    }
}

@Entity(tableName = "events")
data class EventEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val title: String,
    val organizer: String = "",
    val startDate: String, // YYYY-MM-DD
    val startTime: String = "", // HH:MM (24-hour) or empty
    val endDate: String = "", // YYYY-MM-DD or empty
    val endTime: String = "", // HH:MM (24-hour) or empty
    val allDay: Boolean = false,
    val venue: String = "",
    val address: String = "",
    val dressCode: String = "",
    val cost: String = "",
    val contact: String = "",
    val link: String = "",
    val notes: String = "",
    val summary: String = "",
    val status: String = EventStatus.GOING.name,
    val flyerPath: String? = null,
    val sourceType: String = EventSourceType.MANUAL.name,
    val reminderDayBefore: Boolean = true,
    val reminderTwoHours: Boolean = true,
    val reminderThirtyMins: Boolean = false,
    val reminderMorningOf: Boolean = true,
    val customReminderEpochMillis: Long? = null,
    val ringLikeAlarm: Boolean = true,
    val deviceCalendarEventId: Long? = null,
    val calendarEventId: Long? = null,
    val phoneCalendarId: Long? = null,
    val createdAt: Long = System.currentTimeMillis(),
) {
    val linkedCalendarEventId: Long?
        get() = calendarEventId ?: deviceCalendarEventId

    val eventStatus: EventStatus
        get() = EventStatus.fromString(status)

    val eventSourceType: EventSourceType
        get() = EventSourceType.fromString(sourceType)

    val placeSummary: String
        get() = listOf(venue.trim(), address.trim())
            .filter { it.isNotEmpty() }
            .distinct()
            .joinToString(", ")
}

@Entity(tableName = "waiting_items")
data class WaitingItemEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val kind: String = WaitingKind.FLYER.name,
    val flyerPath: String? = null,
    val rawText: String? = null,
    val status: String = WaitingStatus.WAITING.name,
    val extractedPayload: String? = null,
    val createdAt: Long = System.currentTimeMillis(),
) {
    val waitingKind: WaitingKind
        get() = WaitingKind.fromString(kind)

    val waitingStatus: WaitingStatus
        get() = WaitingStatus.fromString(status)
}
