package com.example.reminders

import android.content.Intent
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class AlarmKind {
    EVENT,
    PLACE,
    TEST;

    companion object {
        fun fromString(raw: String?): AlarmKind =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: EVENT
    }
}

data class AlarmPayload(
    val key: String,
    val kind: AlarmKind,
    val eventId: Long = -1L,
    val placeId: Long = -1L,
    val title: String,
    val timeDisplay: String,
    val place: String = "",
    val subtitleLine: String = "",
    val note: String = "",
    val flyerPath: String? = null,
    val ringLikeAlarm: Boolean = true,
    val attemptNumber: Int = 1,
    val notificationId: Int = 1001,
    val maxRingMillis: Long = EVENT_MAX_RING_MS,
) {
    fun writeToIntent(intent: Intent): Intent = intent.apply {
        putExtra(EXTRA_ALARM_KEY, key)
        putExtra(EXTRA_ALARM_KIND, kind.name)
        putExtra(ReminderConstants.EXTRA_EVENT_ID, eventId)
        putExtra(EXTRA_ALARM_PLACE_ID, placeId)
        putExtra(ReminderConstants.EXTRA_EVENT_TITLE, title)
        putExtra(ReminderConstants.EXTRA_EVENT_TIME, timeDisplay)
        putExtra(ReminderConstants.EXTRA_EVENT_PLACE, place)
        putExtra(EXTRA_ALARM_SUBTITLE, subtitleLine)
        putExtra(EXTRA_ALARM_NOTE, note)
        putExtra(EXTRA_ALARM_FLYER_PATH, flyerPath)
        putExtra(EXTRA_ALARM_RING_LIKE_ALARM, ringLikeAlarm)
        putExtra(EXTRA_ALARM_ATTEMPT, attemptNumber)
        putExtra(ReminderConstants.EXTRA_NOTIFICATION_ID, notificationId)
        putExtra(EXTRA_ALARM_MAX_RING_MS, maxRingMillis)
    }

    companion object {
        const val EVENT_MAX_RING_MS = 120_000L // 2 minutes
        const val PLACE_MAX_RING_MS = 30_000L // 30 seconds
        const val MISSED_RETRY_DELAY_MS = 5 * 60_000L // 5 minutes
        const val MAX_MISSED_ATTEMPTS = 3

        const val EXTRA_ALARM_KEY = "extra_alarm_key"
        const val EXTRA_ALARM_KIND = "extra_alarm_kind"
        const val EXTRA_ALARM_PLACE_ID = "extra_alarm_place_id"
        const val EXTRA_ALARM_SUBTITLE = "extra_alarm_subtitle"
        const val EXTRA_ALARM_NOTE = "extra_alarm_note"
        const val EXTRA_ALARM_FLYER_PATH = "extra_alarm_flyer_path"
        const val EXTRA_ALARM_RING_LIKE_ALARM = "extra_alarm_ring_like_alarm"
        const val EXTRA_ALARM_ATTEMPT = "extra_alarm_attempt"
        const val EXTRA_ALARM_MAX_RING_MS = "extra_alarm_max_ring_ms"

        fun fromIntent(intent: Intent?): AlarmPayload? {
            if (intent == null) return null
            val title = intent.getStringExtra(ReminderConstants.EXTRA_EVENT_TITLE).orEmpty()
            val kind = AlarmKind.fromString(intent.getStringExtra(EXTRA_ALARM_KIND))
            val eventId = intent.getLongExtra(ReminderConstants.EXTRA_EVENT_ID, -1L)
            val placeId = intent.getLongExtra(EXTRA_ALARM_PLACE_ID, -1L)
            if (title.isBlank() && eventId <= 0L && placeId <= 0L && kind != AlarmKind.TEST) {
                return null
            }
            val defaultMaxRing = if (kind == AlarmKind.PLACE) PLACE_MAX_RING_MS else EVENT_MAX_RING_MS
            val notifId = intent.getIntExtra(ReminderConstants.EXTRA_NOTIFICATION_ID, 1001)
            val fallbackKey = when (kind) {
                AlarmKind.EVENT -> "event_$eventId"
                AlarmKind.PLACE -> "place_$placeId"
                AlarmKind.TEST -> "test_alarm"
            }
            return AlarmPayload(
                key = intent.getStringExtra(EXTRA_ALARM_KEY).orEmpty().ifBlank { fallbackKey },
                kind = kind,
                eventId = eventId,
                placeId = placeId,
                title = title.ifBlank { "Reminder" },
                timeDisplay = intent.getStringExtra(ReminderConstants.EXTRA_EVENT_TIME).orEmpty(),
                place = intent.getStringExtra(ReminderConstants.EXTRA_EVENT_PLACE).orEmpty(),
                subtitleLine = intent.getStringExtra(EXTRA_ALARM_SUBTITLE).orEmpty(),
                note = intent.getStringExtra(EXTRA_ALARM_NOTE).orEmpty(),
                flyerPath = intent.getStringExtra(EXTRA_ALARM_FLYER_PATH)?.takeIf { it.isNotBlank() },
                ringLikeAlarm = intent.getBooleanExtra(EXTRA_ALARM_RING_LIKE_ALARM, true),
                attemptNumber = intent.getIntExtra(EXTRA_ALARM_ATTEMPT, 1).coerceAtLeast(1),
                notificationId = notifId,
                maxRingMillis = intent.getLongExtra(EXTRA_ALARM_MAX_RING_MS, defaultMaxRing)
                    .coerceIn(10_000L, 180_000L),
            )
        }
    }
}

data class AlarmReadinessState(
    val notificationsAllowed: Boolean = true,
    val exactAlarmsAllowed: Boolean = true,
    val fullScreenAllowed: Boolean = true,
    val batteryUnrestricted: Boolean = true,
    val alarmVolumeZero: Boolean = false,
) {
    val allReady: Boolean
        get() = notificationsAllowed &&
            exactAlarmsAllowed &&
            fullScreenAllowed &&
            batteryUnrestricted &&
            !alarmVolumeZero
}

/**
 * Shared in-process state for currently ringing alarm(s).
 * Keeps one active playback session while allowing multiple simultaneous reminders to be shown together.
 */
object AlarmStateHolder {
    private val _activeAlarms = MutableStateFlow<List<AlarmPayload>>(emptyList())
    val activeAlarms: StateFlow<List<AlarmPayload>> = _activeAlarms.asStateFlow()

    @Synchronized
    fun addOrUpdate(payload: AlarmPayload): List<AlarmPayload> {
        val current = _activeAlarms.value.filterNot { it.key == payload.key }
        val updated = current + payload
        _activeAlarms.value = updated
        return updated
    }

    @Synchronized
    fun clear(): List<AlarmPayload> {
        val previous = _activeAlarms.value
        _activeAlarms.value = emptyList()
        return previous
    }

    @Synchronized
    fun snapshot(): List<AlarmPayload> = _activeAlarms.value
}
