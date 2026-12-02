package com.example

import com.example.data.local.EventEntity
import com.example.data.local.EventStatus
import com.example.domain.ClashDetector
import com.example.domain.ClashSeverity
import com.example.domain.ExternalBusySlot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalTime

class ClashDetectorTest {

    private val friday = "2026-12-04"

    private fun event(
        id: Long,
        title: String,
        date: String = friday,
        start: String = "18:00",
        end: String = "",
        allDay: Boolean = false,
        status: EventStatus = EventStatus.GOING,
    ) = EventEntity(
        id = id,
        title = title,
        startDate = date,
        startTime = start,
        endTime = end,
        allDay = allDay,
        status = status.name,
    )

    @Test
    fun overlappingEvents_triggerRedClashWithDefaultTwoHourDuration() {
        val existing = listOf(event(1L, "Dinner Party", start = "18:00", end = ""))
        val result = ClashDetector.evaluateCandidate(
            title = "Launch Night",
            startDateIso = friday,
            startTimeRaw = "18:30",
            endDateIso = "",
            endTimeRaw = "",
            allDay = false,
            existingEvents = existing,
        )
        assertEquals(ClashSeverity.CLASH, result.severity)
        assertFalse(result.isFromPhoneCalendar)
        assertEquals("This overlaps with Dinner Party at 6:00 pm.", result.message)
    }

    @Test
    fun tightGapWithin90Minutes_triggersTightWarning() {
        val existing = listOf(event(1L, "Morning Summit", start = "10:00", end = "12:00"))
        val result = ClashDetector.evaluateCandidate(
            title = "Team Lunch",
            startDateIso = friday,
            startTimeRaw = "13:15",
            endDateIso = "",
            endTimeRaw = "14:30",
            allDay = false,
            existingEvents = existing,
            tightGapMinutes = 90,
        )
        assertEquals(ClashSeverity.TIGHT, result.severity)
        assertEquals("Only 1 hour 15 minutes after Morning Summit. Check you can make it.", result.message)
    }

    @Test
    fun sameDayNonOverlappingFarApart_triggersSameDayNotice() {
        val existing = listOf(event(1L, "Morning Brunch", start = "09:00", end = "11:00"))
        val result = ClashDetector.evaluateCandidate(
            title = "Evening Concert",
            startDateIso = friday,
            startTimeRaw = "19:00",
            endDateIso = "",
            endTimeRaw = "21:00",
            allDay = false,
            existingEvents = existing,
        )
        assertEquals(ClashSeverity.SAME_DAY, result.severity)
        assertEquals(
            "You already have Morning Brunch this day at 9:00 am. This one is at 7:00 pm.",
            result.message,
        )
    }

    @Test
    fun notGoingEvent_isExcludedFromClashes() {
        val existing = listOf(event(1L, "Skipped Gala", start = "18:00", status = EventStatus.NOT_GOING))
        val result = ClashDetector.evaluateCandidate(
            title = "New Plan",
            startDateIso = friday,
            startTimeRaw = "18:30",
            endDateIso = "",
            endTimeRaw = "",
            allDay = false,
            existingEvents = existing,
        )
        assertEquals(ClashSeverity.FREE, result.severity)
        assertEquals("You are free on this day.", result.message)
    }

    @Test
    fun duplicateTitleAndDate_setsDuplicateFlag() {
        val existing = listOf(event(1L, "Design Meetup", start = "18:00"))
        val result = ClashDetector.evaluateCandidate(
            title = "  design meetup ",
            startDateIso = friday,
            startTimeRaw = "18:00",
            endDateIso = "",
            endTimeRaw = "",
            allDay = false,
            existingEvents = existing,
        )
        assertTrue(result.isDuplicate)
    }

    @Test
    fun dayAvailability_reportsFreeAllDayAndBusyWindow() {
        val freeDay = ClashDetector.evaluateDay(LocalDate.of(2026, 12, 5), emptyList())
        assertTrue(freeDay.isFree)
        assertEquals("You are free all day.", freeDay.summaryText)

        val busyDay = ClashDetector.evaluateDay(
            LocalDate.of(2026, 12, 4),
            listOf(
                event(1L, "Workshop", start = "10:00", end = "12:00"),
                event(2L, "Panel", start = "14:00", end = "16:00"),
            ),
        )
        assertFalse(busyDay.isFree)
        assertEquals("Busy from 10:00 am to 4:00 pm.", busyDay.summaryText)
    }

    @Test
    fun externalPhoneCalendarSlot_setsPhoneCalendarFlagAndPopulatesAvailability() {
        val external = listOf(
            ExternalBusySlot(
                title = "Dentist Appointment",
                startDate = LocalDate.of(2026, 12, 4),
                startTime = LocalTime.of(14, 0),
                endTime = LocalTime.of(15, 0),
                allDay = false,
            ),
        )
        val clash = ClashDetector.evaluateCandidate(
            title = "Client Sync",
            startDateIso = friday,
            startTimeRaw = "14:30",
            endDateIso = "",
            endTimeRaw = "15:30",
            allDay = false,
            existingEvents = emptyList(),
            externalSlots = external,
        )
        assertEquals(ClashSeverity.CLASH, clash.severity)
        assertTrue(clash.isFromPhoneCalendar)
        assertEquals("This overlaps with Dentist Appointment at 2:00 pm.", clash.message)

        val day = ClashDetector.evaluateDay(
            date = LocalDate.of(2026, 12, 4),
            allEvents = emptyList(),
            externalSlots = external,
        )
        assertFalse(day.isFree)
        assertEquals(1, day.externalEvents.size)
        assertEquals("Dentist Appointment", day.externalEvents.first().title)
        assertEquals(1, day.totalEventCount)
        assertEquals("Today: 1 event", day.headerStatusLine)
    }

    @Test
    fun headerStatusLine_matchesDayAvailabilityForFreeAndCombinedEvents() {
        val today = LocalDate.of(2026, 12, 4)

        val freeDay = ClashDetector.evaluateDay(today, emptyList(), emptyList())
        assertTrue(freeDay.isFree)
        assertEquals("Today: free", freeDay.headerStatusLine)

        val externalOnly = ClashDetector.evaluateDay(
            date = today,
            allEvents = emptyList(),
            externalSlots = listOf(
                ExternalBusySlot(
                    title = "Quick call",
                    startDate = today,
                    startTime = LocalTime.of(18, 0),
                    endTime = LocalTime.of(18, 15),
                    allDay = false,
                ),
            ),
        )
        assertFalse(externalOnly.isFree)
        assertEquals("Busy from 6:00 pm to 6:15 pm.", externalOnly.summaryText)
        assertEquals("Today: 1 event", externalOnly.headerStatusLine)

        val combined = ClashDetector.evaluateDay(
            date = today,
            allEvents = listOf(
                event(1L, "Workshop", date = friday, start = "10:00", end = "11:00"),
                event(2L, "Skipped", date = friday, start = "12:00", status = EventStatus.NOT_GOING),
            ),
            externalSlots = listOf(
                ExternalBusySlot(
                    title = "Quick call",
                    startDate = today,
                    startTime = LocalTime.of(18, 0),
                    endTime = LocalTime.of(18, 15),
                    allDay = false,
                ),
            ),
        )
        assertFalse(combined.isFree)
        assertEquals(2, combined.totalEventCount)
        assertEquals("Today: 2 events", combined.headerStatusLine)
    }

    @Test
    fun hasEventsTodayOrFuture_respectsPastTodayAndFutureEvents() {
        val today = LocalDate.of(2026, 12, 4)

        // Nothing at all -> false
        assertFalse(ClashDetector.hasEventsTodayOrFuture(today, emptyList(), emptyList()))

        // Past-only local & external events -> false
        val pastLocal = listOf(event(1L, "Old Event", date = "2026-12-01"))
        val pastExternal = listOf(
            ExternalBusySlot("Old Cal", LocalDate.of(2026, 12, 3), LocalTime.of(9, 0), LocalTime.of(10, 0), false),
        )
        assertFalse(ClashDetector.hasEventsTodayOrFuture(today, pastLocal, pastExternal))

        // Phone calendar event today -> true (do not show empty message)
        val todayExternal = listOf(
            ExternalBusySlot("Evening Call", today, LocalTime.of(18, 0), LocalTime.of(18, 15), false),
        )
        assertTrue(ClashDetector.hasEventsTodayOrFuture(today, emptyList(), todayExternal))

        // Future local event -> true
        val futureLocal = listOf(event(2L, "Next Week", date = "2026-12-10"))
        assertTrue(ClashDetector.hasEventsTodayOrFuture(today, futureLocal, emptyList()))

        // Multi-day event starting yesterday and ending today -> true
        val spanning = listOf(
            EventEntity(id = 3L, title = "Conference", startDate = "2026-12-03", endDate = "2026-12-04"),
        )
        assertTrue(ClashDetector.hasEventsTodayOrFuture(today, spanning, emptyList()))
    }
}
