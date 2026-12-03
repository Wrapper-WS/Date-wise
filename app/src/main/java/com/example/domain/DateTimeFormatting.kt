package com.example.domain

import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Consistent plain-language date & time formatting per Datewise Design System:
 * Dates: "Fri, 5 Dec 2026"
 * Times: "4:00 pm"
 */
object DateTimeFormatting {

    private val dateFormatter: DateTimeFormatter =
        DateTimeFormatter.ofPattern("EEE, d MMM yyyy", Locale.ENGLISH)

    private val shortDateFormatter: DateTimeFormatter =
        DateTimeFormatter.ofPattern("EEE, d MMM", Locale.ENGLISH)

    private val monthYearFormatter: DateTimeFormatter =
        DateTimeFormatter.ofPattern("MMMM yyyy", Locale.ENGLISH)

    private val timeFormatter: DateTimeFormatter =
        DateTimeFormatter.ofPattern("h:mm a", Locale.ENGLISH)

    fun parseLocalDate(isoDate: String?): LocalDate? {
        if (isoDate.isNullOrBlank()) return null
        return runCatching { LocalDate.parse(isoDate.trim()) }.getOrNull()
    }

    fun parseLocalTime(hhmm: String?): LocalTime? {
        if (hhmm.isNullOrBlank()) return null
        val cleaned = hhmm.trim()
        return runCatching {
            val parts = cleaned.split(":")
            if (parts.size >= 2) {
                LocalTime.of(parts[0].toInt(), parts[1].toInt())
            } else {
                LocalTime.parse(cleaned)
            }
        }.getOrNull()
    }

    fun formatDate(date: LocalDate): String = date.format(dateFormatter)

    fun formatDateIso(isoDate: String?): String {
        val parsed = parseLocalDate(isoDate) ?: return ""
        return formatDate(parsed)
    }

    fun formatShortDate(date: LocalDate): String = date.format(shortDateFormatter)

    fun formatMonthYear(date: LocalDate): String = date.format(monthYearFormatter)

    fun formatTime(time: LocalTime): String =
        time.format(timeFormatter).lowercase(Locale.ENGLISH)

    fun formatTimeRaw(hhmm: String?): String {
        val parsed = parseLocalTime(hhmm) ?: return ""
        return formatTime(parsed)
    }

    fun formatTimeRange(startTime: String?, endTime: String?, allDay: Boolean): String {
        if (allDay) return "All day"
        val start = parseLocalTime(startTime) ?: return "Time not set"
        val end = parseLocalTime(endTime)
        return if (end != null) {
            "${formatTime(start)} - ${formatTime(end)}"
        } else {
            formatTime(start)
        }
    }

    fun formatDurationPlain(totalMinutes: Long): String {
        val safe = totalMinutes.coerceAtLeast(1L)
        val hours = safe / 60
        val mins = safe % 60
        return when {
            hours > 0 && mins > 0 -> {
                val hWord = if (hours == 1L) "hour" else "hours"
                val mWord = if (mins == 1L) "minute" else "minutes"
                "$hours $hWord $mins $mWord"
            }
            hours > 0 -> {
                val hWord = if (hours == 1L) "hour" else "hours"
                "$hours $hWord"
            }
            else -> {
                val mWord = if (mins == 1L) "minute" else "minutes"
                "$mins $mWord"
            }
        }
    }

    fun formatCountdown(eventDate: LocalDate, eventTime: LocalTime?, now: LocalDateTime = LocalDateTime.now()): String {
        val target = LocalDateTime.of(eventDate, eventTime ?: LocalTime.of(9, 0))
        val duration = Duration.between(now, target)
        if (duration.isNegative) return "Happening now"
        val totalMinutes = duration.toMinutes()
        val days = totalMinutes / (60 * 24)
        val hours = (totalMinutes % (60 * 24)) / 60
        val mins = totalMinutes % 60
        return when {
            days >= 2 -> "In $days days"
            days == 1L -> if (hours > 0) "Tomorrow, in 1 day $hours hr" else "Tomorrow"
            hours >= 1 -> if (mins > 0) "In $hours hr $mins min" else "In $hours hr"
            mins >= 1 -> "In $mins min"
            else -> "Starting soon"
        }
    }

    fun epochMillisToLocalDate(millis: Long): LocalDate {
        return Instant.ofEpochMilli(millis).atZone(ZoneId.of("UTC")).toLocalDate()
    }

    fun localDateToUtcEpochMillis(date: LocalDate): Long {
        return date.atStartOfDay(ZoneId.of("UTC")).toInstant().toEpochMilli()
    }

    fun formatEpochDateTime(millis: Long): String {
        val dt = Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()).toLocalDateTime()
        return "${formatDate(dt.toLocalDate())} at ${formatTime(dt.toLocalTime())}"
    }

    private val dayMonthFormatter: DateTimeFormatter =
        DateTimeFormatter.ofPattern("d MMM", Locale.ENGLISH)

    private val whitespaceRegex = Regex("\\s+")

    /**
     * Formats a saved timestamp in plain words, e.g. "Saved today at 2:58 pm".
     */
    fun formatSavedAt(
        millis: Long,
        today: LocalDate = LocalDate.now(),
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): String {
        val dt = Instant.ofEpochMilli(millis).atZone(zoneId).toLocalDateTime()
        val savedDate = dt.toLocalDate()
        val timeText = formatTime(dt.toLocalTime())
        return when {
            savedDate == today -> "Saved today at $timeText"
            savedDate == today.minusDays(1) -> "Saved yesterday at $timeText"
            savedDate.year == today.year -> "Saved ${savedDate.format(dayMonthFormatter)} at $timeText"
            else -> "Saved ${savedDate.format(dayMonthFormatter)} ${savedDate.year} at $timeText"
        }
    }

    /**
     * Flattens a pasted message onto a single line (turning line breaks and repeated spaces into
     * single spaces) while preserving emojis and symbols intact.
     */
    fun flattenMessagePreview(raw: String?): String {
        if (raw.isNullOrBlank()) return ""
        return raw.replace(whitespaceRegex, " ").trim()
    }
}
