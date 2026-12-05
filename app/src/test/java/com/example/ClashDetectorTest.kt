package com.example

import com.example.data.local.EventEntity
import com.example.data.local.EventStatus
import com.example.domain.ClashDetector
import com.example.domain.ClashSeverity
import com.example.domain.ExternalBusySlot
import com.example.reminders.PhoneCalendarBridge
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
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
        calendarEventId: Long? = null,
        phoneCalendarId: Long? = null,
    ) = EventEntity(
        id = id,
        title = title,
        startDate = date,
        startTime = start,
        endTime = end,
        allDay = allDay,
        status = status.name,
        calendarEventId = calendarEventId,
        phoneCalendarId = phoneCalendarId,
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

    @Test
    fun datewisePhoneCalendarCopy_isExcludedFromClashesCountsAndExternalCards() {
        val date = LocalDate.of(2026, 12, 4)
        val summit = event(
            id = 42L,
            title = "NUESA Prayer Summit",
            date = friday,
            start = "11:00",
            end = "16:00",
            calendarEventId = 9001L,
            phoneCalendarId = 1L,
        )

        // 1. Copy matched by calendarEventId
        val copyById = ExternalBusySlot(
            title = "NUESA Prayer Summit",
            startDate = date,
            startTime = LocalTime.of(11, 0),
            endTime = LocalTime.of(16, 0),
            allDay = false,
            calendarEventId = 9001L,
            calendarId = 1L,
        )
        // 2. Copy matched by "Added by Datewise" marker (even if event was unlinked)
        val unlinkedSummit = summit.copy(calendarEventId = null, phoneCalendarId = null)
        val copyByMarker = ExternalBusySlot(
            title = "NUESA Prayer Summit (edited in cal)",
            startDate = date,
            startTime = LocalTime.of(11, 0),
            endTime = LocalTime.of(16, 0),
            allDay = false,
            calendarEventId = 9002L,
            description = "Added by Datewise #42",
        )
        // 3. Existing unlinked copy without marker matched by normalized title + start + end
        val copyByIdentity = ExternalBusySlot(
            title = "nuesa  prayer summit ",
            startDate = date,
            startTime = LocalTime.of(11, 0),
            endTime = LocalTime.of(16, 0),
            allDay = false,
            calendarEventId = 9003L,
        )

        val dayById = ClashDetector.evaluateDay(date, listOf(summit), listOf(copyById))
        assertFalse(dayById.hasClash)
        assertTrue(dayById.externalEvents.isEmpty())
        assertEquals(1, dayById.totalEventCount)
        assertEquals("Today: 1 event", dayById.headerStatusLine)
        assertEquals("Busy from 11:00 am to 4:00 pm.", dayById.summaryText)
        assertEquals(
            "Fri, 4 Dec 2026: you have 1 event. Free after 4:00 pm.",
            ClashDetector.plainAvailabilityAnswer(date, listOf(summit), listOf(copyById)),
        )

        val dayByMarker = ClashDetector.evaluateDay(date, listOf(unlinkedSummit), listOf(copyByMarker))
        assertFalse(dayByMarker.hasClash)
        assertTrue(dayByMarker.externalEvents.isEmpty())
        assertEquals(1, dayByMarker.totalEventCount)

        val dayByIdentity = ClashDetector.evaluateDay(date, listOf(unlinkedSummit), listOf(copyByIdentity))
        assertFalse(dayByIdentity.hasClash)
        assertTrue(dayByIdentity.externalEvents.isEmpty())
        assertEquals(1, dayByIdentity.totalEventCount)

        // Editing the event must NOT report a self-clash against its own phone calendar copy
        val editCheck = ClashDetector.evaluateCandidate(
            title = "NUESA Prayer Summit",
            startDateIso = friday,
            startTimeRaw = "11:00",
            endDateIso = friday,
            endTimeRaw = "16:00",
            allDay = false,
            existingEvents = listOf(summit),
            excludeEventId = summit.id,
            externalSlots = listOf(copyById),
        )
        assertEquals(ClashSeverity.FREE, editCheck.severity)
        assertFalse(editCheck.isFromPhoneCalendar)
    }

    @Test
    fun realPhoneCalendarEvent_stillShowsAlongsideDatewiseEventsAndCausesClashes() {
        val date = LocalDate.of(2026, 12, 4)
        val summit = event(
            id = 42L,
            title = "NUESA Prayer Summit",
            date = friday,
            start = "11:00",
            end = "16:00",
            calendarEventId = 9001L,
        )
        val summitCopy = ExternalBusySlot(
            title = "NUESA Prayer Summit",
            startDate = date,
            startTime = LocalTime.of(11, 0),
            endTime = LocalTime.of(16, 0),
            allDay = false,
            calendarEventId = 9001L,
            description = "Added by Datewise #42",
        )
        val duolingo = ExternalBusySlot(
            title = "Do my Duolingo",
            startDate = date,
            startTime = LocalTime.of(18, 0),
            endTime = LocalTime.of(18, 15),
            allDay = false,
            calendarEventId = 555L,
            calendarId = 1L,
        )

        val day = ClashDetector.evaluateDay(date, listOf(summit), listOf(summitCopy, duolingo))
        assertFalse(day.hasClash)
        assertEquals(1, day.externalEvents.size)
        assertEquals("Do my Duolingo", day.externalEvents.single().title)
        assertEquals(2, day.totalEventCount)
        assertEquals("Today: 2 events", day.headerStatusLine)
        assertEquals("Busy from 11:00 am to 6:15 pm.", day.summaryText)

        // Candidate overlapping "Do my Duolingo" still flags Phone calendar clash
        val clash = ClashDetector.evaluateCandidate(
            title = "Evening Study",
            startDateIso = friday,
            startTimeRaw = "18:05",
            endDateIso = friday,
            endTimeRaw = "19:00",
            allDay = false,
            existingEvents = listOf(summit),
            externalSlots = listOf(summitCopy, duolingo),
        )
        assertEquals(ClashSeverity.CLASH, clash.severity)
        assertTrue(clash.isFromPhoneCalendar)
        assertEquals("This overlaps with Do my Duolingo at 6:00 pm.", clash.message)
    }

    @Test
    fun findMatchingPhoneCalendarCopy_linksLegacyUnlinkedCopiesSafely() {
        val date = LocalDate.of(2026, 12, 4)
        val unlinked = event(
            id = 77L,
            title = "NUESA Prayer Summit",
            date = friday,
            start = "11:00",
            end = "16:00",
        )
        val unrelated = ExternalBusySlot(
            title = "Do my Duolingo",
            startDate = date,
            startTime = LocalTime.of(18, 0),
            endTime = LocalTime.of(18, 15),
            allDay = false,
            calendarEventId = 100L,
        )
        val differentTimeSameTitle = ExternalBusySlot(
            title = "NUESA Prayer Summit",
            startDate = date,
            startTime = LocalTime.of(12, 0),
            endTime = LocalTime.of(16, 0),
            allDay = false,
            calendarEventId = 101L,
        )
        val legacyExactCopy = ExternalBusySlot(
            title = "nuesa prayer summit",
            startDate = date,
            startTime = LocalTime.of(11, 0),
            endTime = LocalTime.of(16, 0),
            allDay = false,
            calendarEventId = 102L,
            calendarId = 3L,
        )

        assertNull(
            ClashDetector.findMatchingPhoneCalendarCopy(
                unlinked,
                listOf(unrelated, differentTimeSameTitle),
            ),
        )

        val matched = ClashDetector.findMatchingPhoneCalendarCopy(
            unlinked,
            listOf(unrelated, differentTimeSameTitle, legacyExactCopy),
        )
        assertEquals(102L, matched?.calendarEventId)
    }

    @Test
    fun calendarDescriptionMarker_roundTripsEventIdWithoutDuplication() {
        val ev = event(id = 42L, title = "NUESA Prayer Summit").copy(notes = "Bring Bible")
        val description = PhoneCalendarBridge.buildCalendarDescription(ev)
        assertTrue(PhoneCalendarBridge.containsDatewiseMarker(description))
        assertEquals(42L, PhoneCalendarBridge.extractDatewiseEventId(description))

        val secondPass = PhoneCalendarBridge.buildCalendarDescription(
            ev.copy(notes = description),
        )
        assertEquals(description, secondPass)
        assertEquals("Bring Bible", PhoneCalendarBridge.stripDatewiseMarker(secondPass))
    }
}
