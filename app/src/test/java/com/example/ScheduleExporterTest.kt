package com.example

import com.example.data.local.EventEntity
import com.example.data.local.EventStatus
import com.example.domain.ScheduleExporter
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class ScheduleExporterTest {

    @Test
    fun formatUpcomingSchedule_excludesPastAndNotGoingEvents() {
        val tomorrow = LocalDate.now().plusDays(1).toString()
        val yesterday = LocalDate.now().minusDays(1).toString()

        val events = listOf(
            EventEntity(
                id = 1L,
                title = "Past Meetup",
                startDate = yesterday,
                startTime = "10:00",
                status = EventStatus.GOING.name,
            ),
            EventEntity(
                id = 2L,
                title = "Skipped Dinner",
                startDate = tomorrow,
                startTime = "19:00",
                status = EventStatus.NOT_GOING.name,
            ),
            EventEntity(
                id = 3L,
                title = "Design Showcase",
                startDate = tomorrow,
                startTime = "16:00",
                venue = "Victoria Island",
                status = EventStatus.GOING.name,
            ),
        )

        val exported = ScheduleExporter.formatUpcomingSchedule(events)
        assertTrue(exported.contains("My Datewise schedule"))
        assertTrue(exported.contains("Design Showcase"))
        assertTrue(exported.contains("Victoria Island"))
        assertFalse(exported.contains("Past Meetup"))
        assertFalse(exported.contains("Skipped Dinner"))
    }

    @Test
    fun formatSingleEvent_includesDetailsInPlainText() {
        val event = EventEntity(
            id = 10L,
            title = "Saturday Wedding",
            startDate = "2026-12-12",
            startTime = "11:00",
            endTime = "16:00",
            venue = "Landmark Centre",
            dressCode = "Emerald green",
            notes = "Bring invitation card",
        )

        val text = ScheduleExporter.formatSingleEvent(event)
        assertTrue(text.contains("Saturday Wedding"))
        assertTrue(text.contains("Landmark Centre"))
        assertTrue(text.contains("Dress code: Emerald green"))
        assertTrue(text.contains("Notes: Bring invitation card"))
    }
}
