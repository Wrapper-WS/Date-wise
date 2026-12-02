package com.example.reminders

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.example.MainActivity
import com.example.R
import com.example.data.local.EventEntity
import com.example.data.local.EventStatus
import com.example.data.prefs.UserPreferences
import com.example.domain.DateTimeFormatting
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.temporal.TemporalAdjusters

object ReminderConstants {
    const val CHANNEL_EVENT_REMINDERS = "datewise_event_reminders"
    const val CHANNEL_DAILY_SUMMARY = "datewise_daily_summary"

    const val ACTION_FIRE_EVENT_REMINDER = "com.example.datewise.ACTION_FIRE_EVENT_REMINDER"
    const val ACTION_FIRE_TEST_REMINDER = "com.example.datewise.ACTION_FIRE_TEST_REMINDER"
    const val ACTION_FIRE_MORNING_SUMMARY = "com.example.datewise.ACTION_FIRE_MORNING_SUMMARY"
    const val ACTION_FIRE_SUNDAY_LOOKAHEAD = "com.example.datewise.ACTION_FIRE_SUNDAY_LOOKAHEAD"
    const val ACTION_SNOOZE_15 = "com.example.datewise.ACTION_SNOOZE_15"
    const val ACTION_DONE = "com.example.datewise.ACTION_DONE"

    const val EXTRA_EVENT_ID = "extra_event_id"
    const val EXTRA_EVENT_TITLE = "extra_event_title"
    const val EXTRA_EVENT_TIME = "extra_event_time"
    const val EXTRA_EVENT_PLACE = "extra_event_place"
    const val EXTRA_NOTIFICATION_ID = "extra_notification_id"
    const val EXTRA_OPEN_EVENT_ID = "extra_open_event_id"
    const val EXTRA_OPEN_WAITING = "extra_open_waiting"

    const val REQ_TEST_REMINDER = 900_001
    const val REQ_MORNING_SUMMARY = 900_002
    const val REQ_SUNDAY_LOOKAHEAD = 900_003
    const val NOTIF_READY_FLYERS = 900_004
}

class ReminderScheduler(private val context: Context) {

    private val alarmManager: AlarmManager
        get() = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager

    fun ensureNotificationChannels() {
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

        val eventChannel = NotificationChannel(
            ReminderConstants.CHANNEL_EVENT_REMINDERS,
            context.getString(R.string.channel_event_reminders),
            NotificationManager.IMPORTANCE_HIGH,
        ).apply {
            description = "Reminders for your upcoming events"
            enableVibration(true)
            lockscreenVisibility = android.app.Notification.VISIBILITY_PUBLIC
        }

        val summaryChannel = NotificationChannel(
            ReminderConstants.CHANNEL_DAILY_SUMMARY,
            context.getString(R.string.channel_daily_summary),
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = "Morning summaries, weekly look-ahead, and ready flyers"
            enableVibration(false)
            setSound(null, null)
        }

        manager.createNotificationChannel(eventChannel)
        manager.createNotificationChannel(summaryChannel)
    }

    fun scheduleForEvent(event: EventEntity) {
        cancelForEvent(event.id)
        if (event.eventStatus == EventStatus.NOT_GOING) return

        val date = DateTimeFormatting.parseLocalDate(event.startDate) ?: return
        val time = DateTimeFormatting.parseLocalTime(event.startTime) ?: LocalTime.of(9, 0)
        val eventStart = LocalDateTime.of(date, time)
        val nowMillis = System.currentTimeMillis()
        val zone = ZoneId.systemDefault()

        val triggers = buildList {
            if (event.reminderDayBefore) {
                val trigger = LocalDateTime.of(date.minusDays(1), LocalTime.of(18, 0))
                    .atZone(zone).toInstant().toEpochMilli()
                add(0 to trigger)
            }
            if (event.reminderTwoHours && !event.allDay) {
                val trigger = eventStart.minusHours(2)
                    .atZone(zone).toInstant().toEpochMilli()
                add(1 to trigger)
            }
            if (event.reminderThirtyMins && !event.allDay) {
                val trigger = eventStart.minusMinutes(30)
                    .atZone(zone).toInstant().toEpochMilli()
                add(2 to trigger)
            }
            if (event.reminderMorningOf) {
                val trigger = LocalDateTime.of(date, LocalTime.of(7, 0))
                    .atZone(zone).toInstant().toEpochMilli()
                add(3 to trigger)
            }
            event.customReminderEpochMillis?.let { custom ->
                add(4 to custom)
            }
        }

        val timeLabel = DateTimeFormatting.formatTimeRange(event.startTime, event.endTime, event.allDay)
        for ((slotIndex, triggerAtMillis) in triggers) {
            if (triggerAtMillis <= nowMillis) continue
            val requestCode = requestCodeFor(event.id, slotIndex)
            val intent = Intent(context, ReminderReceiver::class.java).apply {
                action = ReminderConstants.ACTION_FIRE_EVENT_REMINDER
                putExtra(ReminderConstants.EXTRA_EVENT_ID, event.id)
                putExtra(ReminderConstants.EXTRA_EVENT_TITLE, event.title)
                putExtra(ReminderConstants.EXTRA_EVENT_TIME, timeLabel)
                putExtra(ReminderConstants.EXTRA_EVENT_PLACE, event.placeSummary)
                putExtra(ReminderConstants.EXTRA_NOTIFICATION_ID, requestCode)
            }
            val pi = PendingIntent.getBroadcast(
                context,
                requestCode,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            scheduleExactSafe(triggerAtMillis, pi)
        }
    }

    fun cancelForEvent(eventId: Long) {
        val codes = (0..5).map { requestCodeFor(eventId, it) } + listOf(snoozeRequestCodeFor(eventId))
        for (requestCode in codes) {
            val intent = Intent(context, ReminderReceiver::class.java).apply {
                action = ReminderConstants.ACTION_FIRE_EVENT_REMINDER
            }
            val pi = PendingIntent.getBroadcast(
                context,
                requestCode,
                intent,
                PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE,
            )
            if (pi != null) {
                alarmManager.cancel(pi)
                pi.cancel()
            }
        }
    }

    fun scheduleSnooze(
        eventId: Long,
        title: String,
        timeLabel: String,
        place: String,
        notificationId: Int,
    ) {
        val triggerAt = System.currentTimeMillis() + 15 * 60_000L
        val intent = Intent(context, ReminderReceiver::class.java).apply {
            action = ReminderConstants.ACTION_FIRE_EVENT_REMINDER
            putExtra(ReminderConstants.EXTRA_EVENT_ID, eventId)
            putExtra(ReminderConstants.EXTRA_EVENT_TITLE, title)
            putExtra(ReminderConstants.EXTRA_EVENT_TIME, timeLabel)
            putExtra(ReminderConstants.EXTRA_EVENT_PLACE, place)
            putExtra(ReminderConstants.EXTRA_NOTIFICATION_ID, notificationId)
        }
        val pi = PendingIntent.getBroadcast(
            context,
            snoozeRequestCodeFor(eventId),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        scheduleExactSafe(triggerAt, pi)
    }

    fun scheduleOneMinuteTestReminder() {
        ensureNotificationChannels()
        val triggerAt = System.currentTimeMillis() + 60_000L
        val intent = Intent(context, ReminderReceiver::class.java).apply {
            action = ReminderConstants.ACTION_FIRE_TEST_REMINDER
            putExtra(ReminderConstants.EXTRA_NOTIFICATION_ID, ReminderConstants.REQ_TEST_REMINDER)
        }
        val pi = PendingIntent.getBroadcast(
            context,
            ReminderConstants.REQ_TEST_REMINDER,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        scheduleExactSafe(triggerAt, pi)
    }

    fun syncSummaryAlarms(prefs: UserPreferences) {
        ensureNotificationChannels()
        if (prefs.morningSummaryEnabled) {
            scheduleNextMorningSummary()
        } else {
            cancelStaticAlarm(ReminderConstants.REQ_MORNING_SUMMARY, ReminderConstants.ACTION_FIRE_MORNING_SUMMARY)
        }

        if (prefs.sundayLookAheadEnabled) {
            scheduleNextSundayLookAhead()
        } else {
            cancelStaticAlarm(ReminderConstants.REQ_SUNDAY_LOOKAHEAD, ReminderConstants.ACTION_FIRE_SUNDAY_LOOKAHEAD)
        }
    }

    fun scheduleNextMorningSummary() {
        val zone = ZoneId.systemDefault()
        val now = LocalDateTime.now(zone)
        var next = LocalDateTime.of(LocalDate.now(zone), LocalTime.of(7, 0))
        if (!next.isAfter(now)) {
            next = next.plusDays(1)
        }
        val intent = Intent(context, ReminderReceiver::class.java).apply {
            action = ReminderConstants.ACTION_FIRE_MORNING_SUMMARY
        }
        val pi = PendingIntent.getBroadcast(
            context,
            ReminderConstants.REQ_MORNING_SUMMARY,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        scheduleExactSafe(next.atZone(zone).toInstant().toEpochMilli(), pi)
    }

    fun scheduleNextSundayLookAhead() {
        val zone = ZoneId.systemDefault()
        val now = LocalDateTime.now(zone)
        var nextSunday = LocalDate.now(zone).with(TemporalAdjusters.nextOrSame(DayOfWeek.SUNDAY))
        var next = LocalDateTime.of(nextSunday, LocalTime.of(19, 0))
        if (!next.isAfter(now)) {
            nextSunday = nextSunday.plusWeeks(1)
            next = LocalDateTime.of(nextSunday, LocalTime.of(19, 0))
        }
        val intent = Intent(context, ReminderReceiver::class.java).apply {
            action = ReminderConstants.ACTION_FIRE_SUNDAY_LOOKAHEAD
        }
        val pi = PendingIntent.getBroadcast(
            context,
            ReminderConstants.REQ_SUNDAY_LOOKAHEAD,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        scheduleExactSafe(next.atZone(zone).toInstant().toEpochMilli(), pi)
    }

    fun rescheduleAll(events: List<EventEntity>, prefs: UserPreferences) {
        ensureNotificationChannels()
        events.forEach { scheduleForEvent(it) }
        syncSummaryAlarms(prefs)
    }

    fun postReadyWaitingNotification(readyCount: Int) {
        if (readyCount <= 0) return
        ensureNotificationChannels()
        val text = if (readyCount == 1) {
            context.getString(R.string.ready_notice_singular)
        } else {
            context.getString(R.string.ready_notice_plural, readyCount)
        }
        val openIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(ReminderConstants.EXTRA_OPEN_WAITING, true)
        }
        val openPi = PendingIntent.getActivity(
            context,
            ReminderConstants.NOTIF_READY_FLYERS,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = NotificationCompat.Builder(context, ReminderConstants.CHANNEL_DAILY_SUMMARY)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle(context.getString(R.string.app_name))
            .setContentText(text)
            .setContentIntent(openPi)
            .setAutoCancel(true)
            .build()
        runCatching {
            NotificationManagerCompat.from(context).notify(ReminderConstants.NOTIF_READY_FLYERS, notification)
        }
    }

    fun isIgnoringBatteryOptimizations(): Boolean {
        val pm = context.getSystemService(Context.POWER_SERVICE) as PowerManager
        return pm.isIgnoringBatteryOptimizations(context.packageName)
    }

    fun canScheduleExactAlarms(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            alarmManager.canScheduleExactAlarms()
        } else {
            true
        }
    }

    fun buildBatterySettingsIntent(): Intent {
        return Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }

    fun buildExactAlarmSettingsIntent(): Intent {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM).apply {
                data = Uri.parse("package:${context.packageName}")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        } else {
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                data = Uri.parse("package:${context.packageName}")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        }
    }

    private fun cancelStaticAlarm(requestCode: Int, actionName: String) {
        val intent = Intent(context, ReminderReceiver::class.java).apply { action = actionName }
        val pi = PendingIntent.getBroadcast(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE,
        )
        if (pi != null) {
            alarmManager.cancel(pi)
            pi.cancel()
        }
    }

    private fun scheduleExactSafe(triggerAtMillis: Long, pendingIntent: PendingIntent) {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !alarmManager.canScheduleExactAlarms()) {
                alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMillis, pendingIntent)
            } else {
                alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMillis, pendingIntent)
            }
        } catch (_: SecurityException) {
            alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMillis, pendingIntent)
        }
    }

    private fun requestCodeFor(eventId: Long, slotIndex: Int): Int {
        return ((eventId.toInt() and 0x0FFF_FFFF) * 10 + slotIndex).coerceAtLeast(10)
    }

    private fun snoozeRequestCodeFor(eventId: Long): Int {
        return ((eventId.toInt() and 0x0FFF_FFFF) * 10 + 9).coerceAtLeast(19)
    }
}
