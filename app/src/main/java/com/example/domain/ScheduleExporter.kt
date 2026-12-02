package com.example.domain

import com.example.data.local.EventEntity
import com.example.data.local.EventStatus
import java.time.LocalDate

/**
 * Formats an individual event or the user's upcoming schedule as clean plain text
 * for offline sharing via Android's Share sheet.
 */
object ScheduleExporter {

    fun formatSingleEvent(event: EventEntity): String = buildString {
        appendLine(event.title)
        val dateStr = DateTimeFormatting.formatDateIso(event.startDate)
        val timeStr = DateTimeFormatting.formatTimeRange(event.startTime, event.endTime, event.allDay)
        if (dateStr.isNotEmpty()) appendLine("Date: $dateStr")
        appendLine("Time: $timeStr")
        if (event.placeSummary.isNotEmpty()) appendLine("Place: ${event.placeSummary}")
        if (event.dressCode.isNotBlank()) appendLine("Dress code: ${event.dressCode}")
        if (event.cost.isNotBlank()) appendLine("Cost: ${event.cost}")
        if (event.contact.isNotBlank()) appendLine("Contact: ${event.contact}")
        if (event.link.isNotBlank()) appendLine("Link: ${event.link}")
        if (event.notes.isNotBlank()) appendLine("Notes: ${event.notes}")
    }.trim()

    fun formatUpcomingSchedule(events: List<EventEntity>): String {
        val today = LocalDate.now()
        val upcoming = events.filter { ev ->
            val date = DateTimeFormatting.parseLocalDate(ev.startDate) ?: return@filter false
            !date.isBefore(today) && ev.eventStatus != EventStatus.NOT_GOING
        }
        if (upcoming.isEmpty()) {
            return "My Datewise schedule\n\nNo upcoming events planned yet."
        }
        return buildString {
            appendLine("My Datewise schedule")
            appendLine()
            upcoming.forEach { ev ->
                val dateStr = DateTimeFormatting.formatDateIso(ev.startDate)
                val timeStr = DateTimeFormatting.formatTimeRange(ev.startTime, ev.endTime, ev.allDay)
                appendLine("$dateStr - $timeStr")
                appendLine(ev.title)
                if (ev.placeSummary.isNotEmpty()) {
                    appendLine("Place: ${ev.placeSummary}")
                }
                appendLine()
            }
        }.trim()
    }
}
