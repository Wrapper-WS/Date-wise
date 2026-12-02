package com.example.domain

import com.example.data.local.EventEntity
import com.example.data.local.EventStatus
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

enum class ClashSeverity {
    CLASH,
    TIGHT,
    SAME_DAY,
    FREE,
}

data class ClashCheckResult(
    val severity: ClashSeverity,
    val message: String,
    val conflictingEventTitle: String? = null,
    val conflictingTimeLabel: String? = null,
    val isDuplicate: Boolean = false,
    val isFromPhoneCalendar: Boolean = false,
)

data class ExternalBusySlot(
    val title: String,
    val startDate: LocalDate,
    val startTime: LocalTime,
    val endTime: LocalTime,
    val allDay: Boolean,
)

data class DayAvailability(
    val date: LocalDate,
    val isFree: Boolean,
    val hasClash: Boolean,
    val activeEvents: List<EventEntity>,
    val externalEvents: List<ExternalBusySlot> = emptyList(),
    val summaryText: String,
) {
    /** Total non-dismissed Datewise events plus phone calendar events on this day. */
    val totalEventCount: Int
        get() = activeEvents.count { it.eventStatus != EventStatus.NOT_GOING } + externalEvents.size

    /** Header status line derived from the exact same availability data as [summaryText]. */
    val headerStatusLine: String
        get() = when {
            isFree && totalEventCount == 0 -> "Today: free"
            totalEventCount == 1 -> "Today: 1 event"
            totalEventCount > 1 -> "Today: $totalEventCount events"
            else -> "Today: busy"
        }
}

private data class DaySlot(
    val title: String,
    val timeLabel: String,
    val interval: Pair<LocalDateTime, LocalDateTime>,
    val isFromPhoneCalendar: Boolean,
)

/**
 * 100% offline local clash and free/booked detection engine.
 * Compares against Going and Maybe events (Not going is excluded).
 * Default duration is 2 hours when end time is empty; all-day blocks the full day.
 */
object ClashDetector {

    private const val DEFAULT_DURATION_HOURS = 2L

    fun evaluateCandidate(
        title: String,
        startDateIso: String,
        startTimeRaw: String,
        endDateIso: String,
        endTimeRaw: String,
        allDay: Boolean,
        existingEvents: List<EventEntity>,
        excludeEventId: Long? = null,
        tightGapMinutes: Int = 90,
        externalSlots: List<ExternalBusySlot> = emptyList(),
    ): ClashCheckResult {
        val candidateDate = DateTimeFormatting.parseLocalDate(startDateIso)
            ?: return ClashCheckResult(
                severity = ClashSeverity.FREE,
                message = "You are free on this day.",
            )

        val activeEvents = existingEvents.filter { ev ->
            ev.id != excludeEventId && ev.eventStatus != EventStatus.NOT_GOING
        }

        // Exact duplicate check (same normalized title + start date)
        val normalizedTitle = title.trim().lowercase()
        val isDuplicate = normalizedTitle.isNotEmpty() && activeEvents.any { ev ->
            ev.title.trim().lowercase() == normalizedTitle && ev.startDate == startDateIso
        }

        val candidateInterval = buildInterval(
            startDate = candidateDate,
            startTimeRaw = startTimeRaw,
            endDateIso = endDateIso,
            endTimeRaw = endTimeRaw,
            allDay = allDay,
        )

        val sameDaySlots = buildList<DaySlot> {
            activeEvents.forEach { ev ->
                val evStart = DateTimeFormatting.parseLocalDate(ev.startDate) ?: return@forEach
                val evEnd = DateTimeFormatting.parseLocalDate(ev.endDate) ?: evStart
                if (!candidateDate.isBefore(evStart) && !candidateDate.isAfter(evEnd)) {
                    val interval = buildInterval(
                        startDate = evStart,
                        startTimeRaw = ev.startTime,
                        endDateIso = ev.endDate,
                        endTimeRaw = ev.endTime,
                        allDay = ev.allDay,
                    )
                    val timeLabel = if (ev.allDay) {
                        "all day"
                    } else {
                        DateTimeFormatting.formatTime(interval.first.toLocalTime())
                    }
                    add(DaySlot(ev.title, timeLabel, interval, isFromPhoneCalendar = false))
                }
            }
            externalSlots.forEach { slot ->
                if (slot.startDate == candidateDate) {
                    val startDt = if (slot.allDay) {
                        slot.startDate.atStartOfDay()
                    } else {
                        LocalDateTime.of(slot.startDate, slot.startTime)
                    }
                    val endDt = if (slot.allDay) {
                        slot.startDate.atTime(23, 59)
                    } else {
                        LocalDateTime.of(slot.startDate, slot.endTime)
                    }
                    val timeLabel = if (slot.allDay) "all day" else DateTimeFormatting.formatTime(slot.startTime)
                    add(
                        DaySlot(
                            title = slot.title.ifBlank { "Phone calendar event" },
                            timeLabel = timeLabel,
                            interval = startDt to endDt,
                            isFromPhoneCalendar = true,
                        ),
                    )
                }
            }
        }

        if (sameDaySlots.isEmpty()) {
            return ClashCheckResult(
                severity = ClashSeverity.FREE,
                message = "You are free on this day.",
                isDuplicate = isDuplicate,
            )
        }

        // 1. Check direct overlap (CLASH - red)
        for (slot in sameDaySlots) {
            if (intervalsOverlap(candidateInterval, slot.interval)) {
                return ClashCheckResult(
                    severity = ClashSeverity.CLASH,
                    message = "This overlaps with ${slot.title} at ${slot.timeLabel}.",
                    conflictingEventTitle = slot.title,
                    conflictingTimeLabel = slot.timeLabel,
                    isDuplicate = isDuplicate,
                    isFromPhoneCalendar = slot.isFromPhoneCalendar,
                )
            }
        }

        // 2. Check tight gap (< tightGapMinutes - amber)
        var bestTightGap: Long? = null
        var bestTightSlot: DaySlot? = null
        var bestTightIsAfter = true
        for (slot in sameDaySlots) {
            val gapMinutes = gapBetweenMinutes(candidateInterval, slot.interval)
            if (gapMinutes in 0 until tightGapMinutes.toLong()) {
                if (bestTightGap == null || gapMinutes < bestTightGap) {
                    bestTightGap = gapMinutes
                    bestTightSlot = slot
                    bestTightIsAfter = !candidateInterval.first.isBefore(slot.interval.second)
                }
            }
        }
        if (bestTightGap != null && bestTightSlot != null) {
            val durationText = DateTimeFormatting.formatDurationPlain(bestTightGap.coerceAtLeast(1L))
            val preposition = if (bestTightIsAfter) "after" else "before"
            return ClashCheckResult(
                severity = ClashSeverity.TIGHT,
                message = "Only $durationText $preposition ${bestTightSlot.title}. Check you can make it.",
                conflictingEventTitle = bestTightSlot.title,
                conflictingTimeLabel = bestTightSlot.timeLabel,
                isDuplicate = isDuplicate,
                isFromPhoneCalendar = bestTightSlot.isFromPhoneCalendar,
            )
        }

        // 3. Same day notice (amber)
        val firstSameDay = sameDaySlots.first()
        val candidateTimeText = if (allDay) {
            "all day"
        } else {
            DateTimeFormatting.formatTime(candidateInterval.first.toLocalTime())
        }
        return ClashCheckResult(
            severity = ClashSeverity.SAME_DAY,
            message = "You already have ${firstSameDay.title} this day at ${firstSameDay.timeLabel}. This one is at $candidateTimeText.",
            conflictingEventTitle = firstSameDay.title,
            conflictingTimeLabel = firstSameDay.timeLabel,
            isDuplicate = isDuplicate,
            isFromPhoneCalendar = firstSameDay.isFromPhoneCalendar,
        )
    }

    fun evaluateDay(
        date: LocalDate,
        allEvents: List<EventEntity>,
        externalSlots: List<ExternalBusySlot> = emptyList(),
    ): DayAvailability {
        val dayEvents = allEvents.filter { ev ->
            val start = DateTimeFormatting.parseLocalDate(ev.startDate) ?: return@filter false
            val end = DateTimeFormatting.parseLocalDate(ev.endDate) ?: start
            !date.isBefore(start) && !date.isAfter(end)
        }
        val active = dayEvents.filter { it.eventStatus != EventStatus.NOT_GOING }
        val matchingExternal = externalSlots.filter { it.startDate == date }

        if (active.isEmpty() && matchingExternal.isEmpty()) {
            return DayAvailability(
                date = date,
                isFree = true,
                hasClash = false,
                activeEvents = dayEvents,
                summaryText = "You are free all day.",
            )
        }

        val intervals = buildList {
            active.forEach { ev ->
                val start = DateTimeFormatting.parseLocalDate(ev.startDate) ?: date
                add(buildInterval(start, ev.startTime, ev.endDate, ev.endTime, ev.allDay))
            }
            matchingExternal.forEach { slot ->
                val startDt = if (slot.allDay) date.atStartOfDay() else LocalDateTime.of(date, slot.startTime)
                val endDt = if (slot.allDay) date.atTime(23, 59) else LocalDateTime.of(date, slot.endTime)
                add(startDt to endDt)
            }
        }

        var hasClash = false
        for (i in intervals.indices) {
            for (j in i + 1 until intervals.size) {
                if (intervalsOverlap(intervals[i], intervals[j])) {
                    hasClash = true
                    break
                }
            }
            if (hasClash) break
        }

        val hasAllDay = active.any { it.allDay } || matchingExternal.any { it.allDay }
        val summary = if (hasAllDay) {
            "Busy all day."
        } else {
            val earliest = intervals.minOf { it.first.toLocalTime() }
            val latest = intervals.maxOf { it.second.toLocalTime() }
            "Busy from ${DateTimeFormatting.formatTime(earliest)} to ${DateTimeFormatting.formatTime(latest)}."
        }

        return DayAvailability(
            date = date,
            isFree = false,
            hasClash = hasClash,
            activeEvents = dayEvents,
            externalEvents = matchingExternal,
            summaryText = summary,
        )
    }

    /**
     * Returns true if there is at least one event today or in the future
     * (either in Datewise or in synced phone calendar slots).
     */
    fun hasEventsTodayOrFuture(
        today: LocalDate,
        allEvents: List<EventEntity>,
        externalSlots: List<ExternalBusySlot> = emptyList(),
    ): Boolean {
        val hasLocalTodayOrFuture = allEvents.any { ev ->
            val start = DateTimeFormatting.parseLocalDate(ev.startDate)
            if (start == null) {
                true
            } else {
                val end = DateTimeFormatting.parseLocalDate(ev.endDate)?.takeIf { !it.isBefore(start) } ?: start
                !end.isBefore(today)
            }
        }
        if (hasLocalTodayOrFuture) return true
        return externalSlots.any { !it.startDate.isBefore(today) }
    }

    /**
     * Plain-language instant answer for the "Is this day free?" checker, e.g.:
     * "Fri, 5 Dec 2026: you have 1 event. Free after 2:00 pm."
     */
    fun plainAvailabilityAnswer(
        date: LocalDate,
        allEvents: List<EventEntity>,
        externalSlots: List<ExternalBusySlot> = emptyList(),
    ): String {
        val dateLabel = DateTimeFormatting.formatDate(date)
        val availability = evaluateDay(date, allEvents, externalSlots)
        if (availability.isFree) {
            return "$dateLabel: You are free all day."
        }
        val activeLocal = availability.activeEvents.filter { it.eventStatus != EventStatus.NOT_GOING }
        val totalCount = activeLocal.size + externalSlots.count { it.startDate == date }
        val countWord = if (totalCount == 1) "1 event" else "$totalCount events"

        val hasAllDay = activeLocal.any { it.allDay } || externalSlots.any { it.startDate == date && it.allDay }
        if (hasAllDay) {
            return "$dateLabel: you have $countWord. Busy all day."
        }

        val latestEnd = buildList {
            activeLocal.forEach { ev ->
                val start = DateTimeFormatting.parseLocalDate(ev.startDate) ?: date
                add(buildInterval(start, ev.startTime, ev.endDate, ev.endTime, ev.allDay).second.toLocalTime())
            }
            externalSlots.filter { it.startDate == date }.forEach { add(it.endTime) }
        }.maxOrNull()

        return if (latestEnd != null && latestEnd.isBefore(LocalTime.of(22, 0))) {
            "$dateLabel: you have $countWord. Free after ${DateTimeFormatting.formatTime(latestEnd)}."
        } else {
            "$dateLabel: you have $countWord. ${availability.summaryText}"
        }
    }

    private fun buildInterval(
        startDate: LocalDate,
        startTimeRaw: String,
        endDateIso: String,
        endTimeRaw: String,
        allDay: Boolean,
    ): Pair<LocalDateTime, LocalDateTime> {
        val endDate = DateTimeFormatting.parseLocalDate(endDateIso)?.takeIf { !it.isBefore(startDate) }
            ?: startDate
        if (allDay) {
            return startDate.atStartOfDay() to endDate.atTime(23, 59)
        }
        val parsedStart = DateTimeFormatting.parseLocalTime(startTimeRaw) ?: LocalTime.of(9, 0)
        val startDt = LocalDateTime.of(startDate, parsedStart)
        val parsedEnd = DateTimeFormatting.parseLocalTime(endTimeRaw)
        val endDt = if (parsedEnd != null) {
            val candidateEnd = LocalDateTime.of(endDate, parsedEnd)
            if (candidateEnd.isAfter(startDt)) candidateEnd else startDt.plusHours(DEFAULT_DURATION_HOURS)
        } else {
            startDt.plusHours(DEFAULT_DURATION_HOURS)
        }
        return startDt to endDt
    }

    private fun intervalsOverlap(
        a: Pair<LocalDateTime, LocalDateTime>,
        b: Pair<LocalDateTime, LocalDateTime>,
    ): Boolean = a.first.isBefore(b.second) && b.first.isBefore(a.second)

    private fun gapBetweenMinutes(
        a: Pair<LocalDateTime, LocalDateTime>,
        b: Pair<LocalDateTime, LocalDateTime>,
    ): Long {
        return when {
            !a.second.isAfter(b.first) -> Duration.between(a.second, b.first).toMinutes()
            !b.second.isAfter(a.first) -> Duration.between(b.second, a.first).toMinutes()
            else -> -1L
        }
    }
}
