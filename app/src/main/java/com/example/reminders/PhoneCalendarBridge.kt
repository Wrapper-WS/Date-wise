package com.example.reminders

import android.Manifest
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.provider.CalendarContract
import androidx.core.content.ContextCompat
import com.example.data.local.EventEntity
import com.example.domain.DateTimeFormatting
import com.example.domain.ExternalBusySlot
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId

data class DeviceCalendarOption(
    val id: Long,
    val displayName: String,
    val accountName: String,
    val isPrimary: Boolean,
)

data class InsertedCalendarEvent(
    val calendarEventId: Long,
    val calendarId: Long,
)

/**
 * Two-way bridge with the Android Phone Calendar (CalendarContract).
 * Only reads or writes when the corresponding runtime permission is granted.
 */
class PhoneCalendarBridge(private val context: Context) {

    fun hasReadPermission(): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CALENDAR) ==
            PackageManager.PERMISSION_GRANTED

    fun hasWritePermission(): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.WRITE_CALENDAR) ==
            PackageManager.PERMISSION_GRANTED

    suspend fun getWritableCalendars(): List<DeviceCalendarOption> = withContext(Dispatchers.IO) {
        if (!hasReadPermission() && !hasWritePermission()) return@withContext emptyList()
        runCatching {
            val projection = arrayOf(
                CalendarContract.Calendars._ID,
                CalendarContract.Calendars.CALENDAR_DISPLAY_NAME,
                CalendarContract.Calendars.ACCOUNT_NAME,
                CalendarContract.Calendars.IS_PRIMARY,
            )
            val selection = "${CalendarContract.Calendars.CALENDAR_ACCESS_LEVEL} >= ?"
            val args = arrayOf(CalendarContract.Calendars.CAL_ACCESS_CONTRIBUTOR.toString())
            val results = mutableListOf<DeviceCalendarOption>()
            context.contentResolver.query(
                CalendarContract.Calendars.CONTENT_URI,
                projection,
                selection,
                args,
                null,
            )?.use { cursor ->
                while (cursor.moveToNext()) {
                    val id = cursor.getLong(0)
                    val display = cursor.getString(1).orEmpty().ifBlank { "Phone calendar" }
                    val account = cursor.getString(2).orEmpty()
                    val isPrimary = cursor.getInt(3) == 1
                    results.add(DeviceCalendarOption(id, display, account, isPrimary))
                }
            }
            results.sortedByDescending { it.isPrimary }
        }.getOrDefault(emptyList())
    }

    suspend fun loadBusySlotsForRange(
        startDate: LocalDate,
        endDate: LocalDate,
    ): List<ExternalBusySlot> = withContext(Dispatchers.IO) {
        if (!hasReadPermission()) return@withContext emptyList()
        runCatching {
            val zone = ZoneId.systemDefault()
            val utc = ZoneId.of("UTC")
            // Pad by 1 day on both ends so UTC all-day entries are never missed across timezones
            val queryStartMillis = startDate.minusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
            val queryEndMillis = endDate.plusDays(2).atStartOfDay(zone).toInstant().toEpochMilli()

            val builder = CalendarContract.Instances.CONTENT_URI.buildUpon()
            ContentUris.appendId(builder, queryStartMillis)
            ContentUris.appendId(builder, queryEndMillis)

            val projection = arrayOf(
                CalendarContract.Instances.EVENT_ID,
                CalendarContract.Instances.CALENDAR_ID,
                CalendarContract.Instances.TITLE,
                CalendarContract.Instances.DESCRIPTION,
                CalendarContract.Instances.BEGIN,
                CalendarContract.Instances.END,
                CalendarContract.Instances.ALL_DAY,
            )

            val results = mutableListOf<ExternalBusySlot>()
            context.contentResolver.query(builder.build(), projection, null, null, null)?.use { cursor ->
                val eventIdIdx = cursor.getColumnIndex(CalendarContract.Instances.EVENT_ID)
                val calendarIdIdx = cursor.getColumnIndex(CalendarContract.Instances.CALENDAR_ID)
                val titleIdx = cursor.getColumnIndex(CalendarContract.Instances.TITLE)
                val descIdx = cursor.getColumnIndex(CalendarContract.Instances.DESCRIPTION)
                val beginIdx = cursor.getColumnIndex(CalendarContract.Instances.BEGIN)
                val endIdx = cursor.getColumnIndex(CalendarContract.Instances.END)
                val allDayIdx = cursor.getColumnIndex(CalendarContract.Instances.ALL_DAY)

                while (cursor.moveToNext()) {
                    val calEventId = if (eventIdIdx >= 0 && !cursor.isNull(eventIdIdx)) cursor.getLong(eventIdIdx) else null
                    val calId = if (calendarIdIdx >= 0 && !cursor.isNull(calendarIdIdx)) cursor.getLong(calendarIdIdx) else null
                    val title = if (titleIdx >= 0) cursor.getString(titleIdx).orEmpty() else ""
                    val description = if (descIdx >= 0) cursor.getString(descIdx).orEmpty() else ""
                    val begin = if (beginIdx >= 0) cursor.getLong(beginIdx) else continue
                    val end = if (endIdx >= 0) cursor.getLong(endIdx) else begin + 3_600_000L
                    val allDay = if (allDayIdx >= 0) cursor.getInt(allDayIdx) == 1 else false

                    val slotStartDate: LocalDate
                    val slotEndDate: LocalDate
                    val slotStartTime: LocalTime
                    val slotEndTime: LocalTime
                    if (allDay) {
                        slotStartDate = Instant.ofEpochMilli(begin).atZone(utc).toLocalDate()
                        val rawEnd = Instant.ofEpochMilli(end).atZone(utc).toLocalDate().minusDays(1)
                        slotEndDate = if (rawEnd.isBefore(slotStartDate)) slotStartDate else rawEnd
                        slotStartTime = LocalTime.MIDNIGHT
                        slotEndTime = LocalTime.of(23, 59)
                    } else {
                        val startDt = Instant.ofEpochMilli(begin).atZone(zone).toLocalDateTime()
                        val endDt = Instant.ofEpochMilli(end).atZone(zone).toLocalDateTime()
                        slotStartDate = startDt.toLocalDate()
                        slotEndDate = if (endDt.toLocalDate().isBefore(slotStartDate)) slotStartDate else endDt.toLocalDate()
                        slotStartTime = startDt.toLocalTime()
                        slotEndTime = endDt.toLocalTime()
                    }

                    if (slotEndDate.isBefore(startDate) || slotStartDate.isAfter(endDate)) {
                        continue
                    }

                    results.add(
                        ExternalBusySlot(
                            title = title.ifBlank { "Phone calendar event" },
                            startDate = slotStartDate,
                            startTime = slotStartTime,
                            endTime = slotEndTime,
                            allDay = allDay,
                            calendarEventId = calEventId,
                            calendarId = calId,
                            description = description,
                            endDate = slotEndDate,
                        ),
                    )
                }
            }
            results
        }.getOrDefault(emptyList())
    }

    suspend fun insertEvent(
        event: EventEntity,
        preferredCalendarId: Long? = null,
    ): InsertedCalendarEvent? = withContext(Dispatchers.IO) {
        if (!hasWritePermission()) return@withContext null
        runCatching {
            val calendarId = resolveTargetCalendarId(preferredCalendarId) ?: return@withContext null
            val values = buildEventContentValues(event, includeCalendarId = calendarId) ?: return@withContext null

            val uri = context.contentResolver.insert(CalendarContract.Events.CONTENT_URI, values)
            val insertedId = uri?.lastPathSegment?.toLongOrNull() ?: return@withContext null
            clearCalendarReminders(insertedId)
            InsertedCalendarEvent(calendarEventId = insertedId, calendarId = calendarId)
        }.getOrNull()
    }

    suspend fun updateEvent(
        calendarEventId: Long,
        event: EventEntity,
    ): Boolean = withContext(Dispatchers.IO) {
        if (!hasWritePermission()) return@withContext false
        if (!eventExists(calendarEventId)) return@withContext false
        runCatching {
            val values = buildEventContentValues(event, includeCalendarId = null) ?: return@withContext false
            val updateUri = ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, calendarEventId)
            val updated = context.contentResolver.update(updateUri, values, null, null)
            if (updated > 0) {
                clearCalendarReminders(calendarEventId)
                true
            } else {
                false
            }
        }.getOrDefault(false)
    }

    suspend fun eventExists(calendarEventId: Long): Boolean = withContext(Dispatchers.IO) {
        if (!hasReadPermission() && !hasWritePermission()) return@withContext true
        runCatching {
            val projection = arrayOf(CalendarContract.Events._ID)
            val selection = "${CalendarContract.Events._ID} = ? AND " +
                "(${CalendarContract.Events.DELETED} = 0 OR ${CalendarContract.Events.DELETED} IS NULL)"
            val args = arrayOf(calendarEventId.toString())
            context.contentResolver.query(
                CalendarContract.Events.CONTENT_URI,
                projection,
                selection,
                args,
                null,
            )?.use { cursor ->
                cursor.moveToFirst()
            } ?: false
        }.getOrDefault(true)
    }

    suspend fun deleteEvent(deviceCalendarEventId: Long) = withContext(Dispatchers.IO) {
        if (!hasWritePermission()) return@withContext
        runCatching {
            val deleteUri = ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, deviceCalendarEventId)
            context.contentResolver.delete(deleteUri, null, null)
        }
    }

    private fun clearCalendarReminders(calendarEventId: Long) {
        runCatching {
            context.contentResolver.delete(
                CalendarContract.Reminders.CONTENT_URI,
                "${CalendarContract.Reminders.EVENT_ID} = ?",
                arrayOf(calendarEventId.toString()),
            )
        }
    }

    private fun buildEventContentValues(
        event: EventEntity,
        includeCalendarId: Long?,
    ): ContentValues? {
        val startDate = DateTimeFormatting.parseLocalDate(event.startDate) ?: return null
        val parsedEndDate = DateTimeFormatting.parseLocalDate(event.endDate)
            ?.takeIf { !it.isBefore(startDate) }
            ?: startDate
        val zone = ZoneId.systemDefault()
        val utc = ZoneId.of("UTC")

        val startMillis: Long
        val endMillis: Long
        val eventTimezone: String
        if (event.allDay) {
            startMillis = startDate.atStartOfDay(utc).toInstant().toEpochMilli()
            endMillis = parsedEndDate.plusDays(1).atStartOfDay(utc).toInstant().toEpochMilli()
            eventTimezone = utc.id
        } else {
            val st = DateTimeFormatting.parseLocalTime(event.startTime) ?: LocalTime.of(9, 0)
            val startDt = LocalDateTime.of(startDate, st)
            val et = DateTimeFormatting.parseLocalTime(event.endTime)
            val endDt = if (et != null) {
                val candidate = LocalDateTime.of(parsedEndDate, et)
                if (candidate.isAfter(startDt)) candidate else startDt.plusHours(2)
            } else {
                startDt.plusHours(2)
            }
            startMillis = startDt.atZone(zone).toInstant().toEpochMilli()
            endMillis = endDt.atZone(zone).toInstant().toEpochMilli()
            eventTimezone = zone.id
        }

        return ContentValues().apply {
            if (includeCalendarId != null) {
                put(CalendarContract.Events.CALENDAR_ID, includeCalendarId)
            }
            put(CalendarContract.Events.TITLE, event.title)
            put(CalendarContract.Events.EVENT_LOCATION, event.placeSummary)
            put(CalendarContract.Events.DESCRIPTION, buildCalendarDescription(event))
            put(CalendarContract.Events.DTSTART, startMillis)
            put(CalendarContract.Events.DTEND, endMillis)
            put(CalendarContract.Events.ALL_DAY, if (event.allDay) 1 else 0)
            put(CalendarContract.Events.EVENT_TIMEZONE, eventTimezone)
            put(CalendarContract.Events.HAS_ALARM, 0)
        }
    }

    private fun resolveTargetCalendarId(preferredCalendarId: Long?): Long? {
        val projection = arrayOf(
            CalendarContract.Calendars._ID,
            CalendarContract.Calendars.IS_PRIMARY,
        )
        val selection = "${CalendarContract.Calendars.CALENDAR_ACCESS_LEVEL} >= ?"
        val args = arrayOf(CalendarContract.Calendars.CAL_ACCESS_CONTRIBUTOR.toString())
        context.contentResolver.query(
            CalendarContract.Calendars.CONTENT_URI,
            projection,
            selection,
            args,
            null,
        )?.use { cursor ->
            var primaryId: Long? = null
            var fallbackId: Long? = null
            while (cursor.moveToNext()) {
                val id = cursor.getLong(0)
                if (preferredCalendarId != null && id == preferredCalendarId) {
                    return id
                }
                val isPrimary = cursor.getInt(1) == 1
                if (isPrimary && primaryId == null) primaryId = id
                if (fallbackId == null) fallbackId = id
            }
            return primaryId ?: fallbackId
        }
        return null
    }

    companion object {
        const val DATEWISE_MARKER_PREFIX = "Added by Datewise"

        fun buildCalendarDescription(event: EventEntity): String {
            val cleanNotes = stripDatewiseMarker(event.notes).trim()
            val marker = if (event.id > 0L) {
                "$DATEWISE_MARKER_PREFIX #${event.id}"
            } else {
                DATEWISE_MARKER_PREFIX
            }
            return if (cleanNotes.isEmpty()) marker else "$cleanNotes\n\n$marker"
        }

        fun stripDatewiseMarker(raw: String): String =
            raw.lines()
                .filterNot { it.trim().startsWith(DATEWISE_MARKER_PREFIX, ignoreCase = true) }
                .joinToString("\n")
                .trim()

        fun containsDatewiseMarker(description: String): Boolean =
            description.contains(DATEWISE_MARKER_PREFIX, ignoreCase = true)

        fun extractDatewiseEventId(description: String): Long? {
            val line = description.lines()
                .firstOrNull { it.trim().startsWith(DATEWISE_MARKER_PREFIX, ignoreCase = true) }
                ?: return null
            val afterPrefix = line.trim().drop(DATEWISE_MARKER_PREFIX.length).trim()
            val digits = afterPrefix.removePrefix("#").removePrefix(":").trim()
                .takeWhile { it.isDigit() }
            return digits.toLongOrNull()
        }
    }
}
