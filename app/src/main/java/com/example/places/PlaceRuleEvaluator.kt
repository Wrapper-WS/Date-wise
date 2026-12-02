package com.example.places

import com.example.data.local.PlaceFrequency
import com.example.data.local.PlaceReminderEntity
import com.example.data.local.PlaceStatus
import com.example.data.prefs.UserPreferences
import java.time.Instant
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId

/**
 * Pure-Kotlin rule engine for Place Reminders:
 * - Active limit enforcement (max 90 active geofences)
 * - Allowed hours & days-of-week check
 * - Global quiet hours check (including overnight spans like 22:00 to 07:00)
 * - Cool-down & once-a-day & duplicate-ring prevention
 */
object PlaceRuleEvaluator {

    const val MAX_ACTIVE_PLACE_REMINDERS = 90
    private const val MIN_BURST_GUARD_MS = 3 * 60_000L

    fun canAddAnotherActive(activeCount: Int): Boolean = activeCount < MAX_ACTIVE_PLACE_REMINDERS

    fun shouldRingNow(
        reminder: PlaceReminderEntity,
        prefs: UserPreferences,
        now: LocalDateTime = LocalDateTime.now(),
        zone: ZoneId = ZoneId.systemDefault(),
    ): Boolean {
        if (!prefs.placeRemindersEnabled) return false
        if (reminder.placeStatus != PlaceStatus.WAITING) return false

        // Test reminders bypass quiet/hour rules so "Try it now" always works immediately
        if (!reminder.isTestReminder) {
            if (prefs.placeQuietHoursEnabled) {
                val quietStart = LocalTime.of(prefs.placeQuietStartHour, 0)
                val quietEnd = LocalTime.of(prefs.placeQuietEndHour, 0)
                if (isTimeInsideWindow(now.toLocalTime(), quietStart, quietEnd)) {
                    return false
                }
            }

            if (reminder.restrictHours) {
                if (now.dayOfWeek.value !in reminder.allowedDayNumbers) {
                    return false
                }
                val allowedStart = LocalTime.of(reminder.startHour.coerceIn(0, 23), reminder.startMinute.coerceIn(0, 59))
                val allowedEnd = LocalTime.of(reminder.endHour.coerceIn(0, 23), reminder.endMinute.coerceIn(0, 59))
                if (!isTimeInsideWindow(now.toLocalTime(), allowedStart, allowedEnd)) {
                    return false
                }
            }
        }

        val lastRang = reminder.lastRangAt ?: return true
        val nowMillis = now.atZone(zone).toInstant().toEpochMilli()
        val elapsedMs = nowMillis - lastRang
        if (elapsedMs < MIN_BURST_GUARD_MS) return false

        return when (reminder.placeFrequency) {
            PlaceFrequency.JUST_ONCE -> {
                // Once rung, do not ring again in the same visit unless user explicitly kept it active
                elapsedMs >= prefs.placeCooldownHours.coerceAtLeast(1) * 3_600_000L
            }
            PlaceFrequency.EVERY_TIME -> {
                val cooldownMs = prefs.placeCooldownHours.coerceAtLeast(1) * 3_600_000L
                elapsedMs >= cooldownMs
            }
            PlaceFrequency.ONCE_A_DAY -> {
                val lastDate = Instant.ofEpochMilli(lastRang).atZone(zone).toLocalDate()
                lastDate != now.toLocalDate()
            }
        }
    }

    fun isTimeInsideWindow(current: LocalTime, start: LocalTime, end: LocalTime): Boolean {
        if (start == end) return true
        return if (start.isBefore(end)) {
            !current.isBefore(start) && !current.isAfter(end)
        } else {
            // Overnight window, e.g., 22:00 to 07:00
            !current.isBefore(start) || !current.isAfter(end)
        }
    }

    fun formatAllowedSchedulePlain(reminder: PlaceReminderEntity): String {
        if (!reminder.restrictHours) return "Any time"
        val start = formatHourMinute(reminder.startHour, reminder.startMinute)
        val end = formatHourMinute(reminder.endHour, reminder.endMinute)
        val days = reminder.allowedDayNumbers
        val dayLabel = when {
            days.size == 7 -> "Every day"
            days == setOf(1, 2, 3, 4, 5) -> "Weekdays"
            days == setOf(6, 7) -> "Weekends"
            else -> days.sorted().joinToString(", ") { shortDayName(it) }
        }
        return "$start to $end ($dayLabel)"
    }

    fun formatHourMinute(hour: Int, minute: Int): String {
        val h12 = when {
            hour == 0 -> 12
            hour > 12 -> hour - 12
            else -> hour
        }
        val amPm = if (hour < 12) "am" else "pm"
        val minStr = minute.toString().padStart(2, '0')
        return "$h12:$minStr $amPm"
    }

    private fun shortDayName(dayNum: Int): String = when (dayNum) {
        1 -> "Mon"
        2 -> "Tue"
        3 -> "Wed"
        4 -> "Thu"
        5 -> "Fri"
        6 -> "Sat"
        7 -> "Sun"
        else -> ""
    }
}
