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
            val startMillis = startDate.atStartOfDay(zone).toInstant().toEpochMilli()
            val endMillis = endDate.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()

            val builder = CalendarContract.Instances.CONTENT_URI.buildUpon()
            ContentUris.appendId(builder, startMillis)
            ContentUris.appendId(builder, endMillis)

            val projection = arrayOf(
                CalendarContract.Instances.TITLE,
                CalendarContract.Instances.BEGIN,
                CalendarContract.Instances.END,
                CalendarContract.Instances.ALL_DAY,
            )

            val results = mutableListOf<ExternalBusySlot>()
            context.contentResolver.query(builder.build(), projection, null, null, null)?.use { cursor ->
                val titleIdx = cursor.getColumnIndex(CalendarContract.Instances.TITLE)
                val beginIdx = cursor.getColumnIndex(CalendarContract.Instances.BEGIN)
                val endIdx = cursor.getColumnIndex(CalendarContract.Instances.END)
                val allDayIdx = cursor.getColumnIndex(CalendarContract.Instances.ALL_DAY)

                while (cursor.moveToNext()) {
                    val title = if (titleIdx >= 0) cursor.getString(titleIdx).orEmpty() else ""
                    val begin = if (beginIdx >= 0) cursor.getLong(beginIdx) else continue
                    val end = if (endIdx >= 0) cursor.getLong(endIdx) else begin + 3_600_000L
                    val allDay = if (allDayIdx >= 0) cursor.getInt(allDayIdx) == 1 else false

                    val startDt = Instant.ofEpochMilli(begin).atZone(zone).toLocalDateTime()
                    val endDt = Instant.ofEpochMilli(end).atZone(zone).toLocalDateTime()

                    results.add(
                        ExternalBusySlot(
                            title = title.ifBlank { "Phone calendar event" },
                            startDate = startDt.toLocalDate(),
                            startTime = startDt.toLocalTime(),
                            endTime = if (endDt.toLocalDate() == startDt.toLocalDate()) {
                                endDt.toLocalTime()
                            } else {
                                LocalTime.of(23, 59)
                            },
                            allDay = allDay,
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
    ): Long? = withContext(Dispatchers.IO) {
        if (!hasWritePermission()) return@withContext null
        runCatching {
            val calendarId = preferredCalendarId ?: findPrimaryCalendarId() ?: return@withContext null
            val startDate = DateTimeFormatting.parseLocalDate(event.startDate) ?: return@withContext null
            val endDate = DateTimeFormatting.parseLocalDate(event.endDate) ?: startDate
            val zone = ZoneId.systemDefault()

            val startMillis: Long
            val endMillis: Long
            if (event.allDay) {
                val utc = ZoneId.of("UTC")
                startMillis = startDate.atStartOfDay(utc).toInstant().toEpochMilli()
                endMillis = endDate.plusDays(1).atStartOfDay(utc).toInstant().toEpochMilli()
            } else {
                val st = DateTimeFormatting.parseLocalTime(event.startTime) ?: LocalTime.of(9, 0)
                val startDt = LocalDateTime.of(startDate, st)
                val et = DateTimeFormatting.parseLocalTime(event.endTime)
                val endDt = if (et != null) {
                    val candidate = LocalDateTime.of(endDate, et)
                    if (candidate.isAfter(startDt)) candidate else startDt.plusHours(2)
                } else {
                    startDt.plusHours(2)
                }
                startMillis = startDt.atZone(zone).toInstant().toEpochMilli()
                endMillis = endDt.atZone(zone).toInstant().toEpochMilli()
            }

            val values = ContentValues().apply {
                put(CalendarContract.Events.CALENDAR_ID, calendarId)
                put(CalendarContract.Events.TITLE, event.title)
                put(CalendarContract.Events.EVENT_LOCATION, event.placeSummary)
                put(CalendarContract.Events.DESCRIPTION, event.notes)
                put(CalendarContract.Events.DTSTART, startMillis)
                put(CalendarContract.Events.DTEND, endMillis)
                put(CalendarContract.Events.ALL_DAY, if (event.allDay) 1 else 0)
                put(CalendarContract.Events.EVENT_TIMEZONE, zone.id)
            }

            val uri = context.contentResolver.insert(CalendarContract.Events.CONTENT_URI, values)
            uri?.lastPathSegment?.toLongOrNull()
        }.getOrNull()
    }

    suspend fun deleteEvent(deviceCalendarEventId: Long) = withContext(Dispatchers.IO) {
        if (!hasWritePermission()) return@withContext
        runCatching {
            val deleteUri = ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, deviceCalendarEventId)
            context.contentResolver.delete(deleteUri, null, null)
        }
    }

    private fun findPrimaryCalendarId(): Long? {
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
            var fallbackId: Long? = null
            while (cursor.moveToNext()) {
                val id = cursor.getLong(0)
                val isPrimary = cursor.getInt(1) == 1
                if (isPrimary) return id
                if (fallbackId == null) fallbackId = id
            }
            return fallbackId
        }
        return null
    }
}
