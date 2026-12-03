package com.example.reminders

import android.Manifest
import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.data.local.EventEntity
import com.example.data.local.EventStatus
import com.example.data.prefs.UserPreferences
import com.example.domain.DateTimeFormatting
import com.example.places.PlaceReminderConstants
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.temporal.TemporalAdjusters

object ReminderConstants {
    const val CHANNEL_REMINDER_ALARMS = "datewise_reminder_alarms"
    const val CHANNEL_EVENT_REMINDERS = "datewise_event_reminders"
    const val CHANNEL_QUIET_REMINDERS = "datewise_quiet_reminders"
    const val CHANNEL_DAILY_SUMMARY = "datewise_daily_summary"

    const val ACTION_FIRE_EVENT_REMINDER = "com.example.datewise.ACTION_FIRE_EVENT_REMINDER"
    const val ACTION_FIRE_TEST_REMINDER = "com.example.datewise.ACTION_FIRE_TEST_REMINDER"
    const val ACTION_FIRE_TEST_ALARM = "com.example.datewise.ACTION_FIRE_TEST_ALARM"
    const val ACTION_FIRE_MORNING_SUMMARY = "com.example.datewise.ACTION_FIRE_MORNING_SUMMARY"
    const val ACTION_FIRE_SUNDAY_LOOKAHEAD = "com.example.datewise.ACTION_FIRE_SUNDAY_LOOKAHEAD"
    const val ACTION_SNOOZE_15 = "com.example.datewise.ACTION_SNOOZE_15"
    const val ACTION_DONE = "com.example.datewise.ACTION_DONE"
    const val ACTION_DISMISS_MISSED = "com.example.datewise.ACTION_DISMISS_MISSED"
    const val ACTION_SNOOZE_MISSED = "com.example.datewise.ACTION_SNOOZE_MISSED"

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
    const val REQ_TEST_ALARM = 900_005
}

class ReminderScheduler(private val context: Context) {

    private val alarmManager: AlarmManager
        get() = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager

    fun ensureNotificationChannels() {
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

        // Real alarm channel: high importance, visible on lock screen, no sound (service plays via USAGE_ALARM)
        val alarmChannel = NotificationChannel(
            ReminderConstants.CHANNEL_REMINDER_ALARMS,
            context.getString(R.string.channel_reminder_alarms),
            NotificationManager.IMPORTANCE_HIGH,
        ).apply {
            description = "Full-screen alarm clock alerts for your reminders"
            setSound(null, null)
            enableVibration(false)
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            setBypassDnd(true)
        }

        val eventChannel = NotificationChannel(
            ReminderConstants.CHANNEL_EVENT_REMINDERS,
            context.getString(R.string.channel_event_reminders),
            NotificationManager.IMPORTANCE_HIGH,
        ).apply {
            description = "Reminders for your upcoming events"
            enableVibration(true)
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
        }

        val quietChannel = NotificationChannel(
            ReminderConstants.CHANNEL_QUIET_REMINDERS,
            context.getString(R.string.channel_quiet_reminders),
            NotificationManager.IMPORTANCE_DEFAULT,
        ).apply {
            description = "Quiet reminder notifications"
            setSound(null, null)
            enableVibration(false)
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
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

        manager.createNotificationChannel(alarmChannel)
        manager.createNotificationChannel(eventChannel)
        manager.createNotificationChannel(quietChannel)
        manager.createNotificationChannel(summaryChannel)
    }

    fun scheduleForEvent(event: EventEntity) {
        cancelForEvent(event.id)
        if (event.eventStatus == EventStatus.NOT_GOING) return

        ensureNotificationChannels()
        val date = DateTimeFormatting.parseLocalDate(event.startDate) ?: return
        val time = DateTimeFormatting.parseLocalTime(event.startTime) ?: LocalTime.of(9, 0)
        val eventStart = LocalDateTime.of(date, time)
        val nowMillis = System.currentTimeMillis()
        val zone = ZoneId.systemDefault()

        val timeDisplay = if (event.allDay) {
            context.getString(R.string.all_day)
        } else {
            DateTimeFormatting.formatTimeRaw(event.startTime).ifBlank { DateTimeFormatting.formatTime(time) }
        }

        val triggers = buildList<Triple<Int, Long, String>> {
            if (event.reminderDayBefore) {
                val trigger = LocalDateTime.of(date.minusDays(1), LocalTime.of(18, 0))
                    .atZone(zone).toInstant().toEpochMilli()
                val label = if (event.allDay) "Tomorrow, all day" else "Tomorrow at $timeDisplay"
                add(Triple(0, trigger, label))
            }
            if (event.reminderTwoHours && !event.allDay) {
                val trigger = eventStart.minusHours(2)
                    .atZone(zone).toInstant().toEpochMilli()
                add(Triple(1, trigger, "Starts in 2 hours"))
            }
            if (event.reminderThirtyMins && !event.allDay) {
                val trigger = eventStart.minusMinutes(30)
                    .atZone(zone).toInstant().toEpochMilli()
                add(Triple(2, trigger, "Starts in 30 minutes"))
            }
            if (event.reminderMorningOf) {
                val trigger = LocalDateTime.of(date, LocalTime.of(7, 0))
                    .atZone(zone).toInstant().toEpochMilli()
                val label = if (event.allDay) "All day today" else "Today at $timeDisplay"
                add(Triple(3, trigger, label))
            }
            event.customReminderEpochMillis?.let { custom ->
                val label = if (event.allDay) "All day event" else "Starts at $timeDisplay"
                add(Triple(4, custom, label))
            }
        }

        for ((slotIndex, triggerAtMillis, subtitleLine) in triggers) {
            if (triggerAtMillis <= nowMillis) continue
            val requestCode = requestCodeFor(event.id, slotIndex)
            val payload = AlarmPayload(
                key = "event_${event.id}",
                kind = AlarmKind.EVENT,
                eventId = event.id,
                title = event.title,
                timeDisplay = timeDisplay,
                place = event.placeSummary,
                subtitleLine = subtitleLine,
                flyerPath = event.flyerPath,
                ringLikeAlarm = event.ringLikeAlarm,
                attemptNumber = 1,
                notificationId = requestCode,
                maxRingMillis = AlarmPayload.EVENT_MAX_RING_MS,
            )
            val intent = Intent(context, ReminderReceiver::class.java).apply {
                action = ReminderConstants.ACTION_FIRE_EVENT_REMINDER
                payload.writeToIntent(this)
            }
            val pi = PendingIntent.getBroadcast(
                context,
                requestCode,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            scheduleAlarmClockSafe(triggerAtMillis, pi, eventId = event.id)
        }
    }

    fun cancelForEvent(eventId: Long) {
        val codes = (0..5).map { requestCodeFor(eventId, it) } +
            listOf(snoozeRequestCodeFor(eventId), retryRequestCodeFor("event_$eventId"))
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

    fun scheduleAlarmSnooze(payload: AlarmPayload, snoozeMinutes: Int) {
        ensureNotificationChannels()
        val safeMinutes = snoozeMinutes.coerceIn(5, 15)
        val triggerAt = System.currentTimeMillis() + safeMinutes * 60_000L
        val snoozedPayload = payload.copy(
            attemptNumber = 1,
            timeDisplay = DateTimeFormatting.formatTime(
                LocalDateTime.now().plusMinutes(safeMinutes.toLong()).toLocalTime(),
            ),
        )
        val reqCode = when (payload.kind) {
            AlarmKind.EVENT -> snoozeRequestCodeFor(payload.eventId.coerceAtLeast(1L))
            AlarmKind.PLACE -> 850_000 + (payload.placeId.toInt() and 0x7FFF)
            AlarmKind.TEST -> ReminderConstants.REQ_TEST_ALARM
        }
        val actionName = if (payload.kind == AlarmKind.TEST) {
            ReminderConstants.ACTION_FIRE_TEST_ALARM
        } else {
            ReminderConstants.ACTION_FIRE_EVENT_REMINDER
        }
        val intent = Intent(context, ReminderReceiver::class.java).apply {
            action = actionName
            snoozedPayload.writeToIntent(this)
        }
        val pi = PendingIntent.getBroadcast(
            context,
            reqCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        scheduleAlarmClockSafe(triggerAt, pi, eventId = payload.eventId, placeId = payload.placeId)
    }

    fun scheduleMissedRetry(payload: AlarmPayload) {
        if (payload.attemptNumber >= AlarmPayload.MAX_MISSED_ATTEMPTS) return
        ensureNotificationChannels()
        val triggerAt = System.currentTimeMillis() + AlarmPayload.MISSED_RETRY_DELAY_MS
        val nextPayload = payload.copy(attemptNumber = payload.attemptNumber + 1)
        val reqCode = retryRequestCodeFor(payload.key)
        val intent = Intent(context, ReminderReceiver::class.java).apply {
            action = ReminderConstants.ACTION_FIRE_EVENT_REMINDER
            nextPayload.writeToIntent(this)
        }
        val pi = PendingIntent.getBroadcast(
            context,
            reqCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        scheduleAlarmClockSafe(triggerAt, pi, eventId = payload.eventId, placeId = payload.placeId)
    }

    fun cancelMissedRetry(key: String) {
        val intent = Intent(context, ReminderReceiver::class.java).apply {
            action = ReminderConstants.ACTION_FIRE_EVENT_REMINDER
        }
        val pi = PendingIntent.getBroadcast(
            context,
            retryRequestCodeFor(key),
            intent,
            PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE,
        )
        if (pi != null) {
            alarmManager.cancel(pi)
            pi.cancel()
        }
    }

    fun scheduleSnooze(
        eventId: Long,
        title: String,
        timeLabel: String,
        place: String,
        notificationId: Int,
        snoozeMinutes: Int = 10,
    ) {
        val payload = AlarmPayload(
            key = "event_$eventId",
            kind = AlarmKind.EVENT,
            eventId = eventId,
            title = title,
            timeDisplay = timeLabel,
            place = place,
            notificationId = notificationId,
        )
        scheduleAlarmSnooze(payload, snoozeMinutes)
    }

    fun scheduleTestAlarmInTenSeconds() {
        ensureNotificationChannels()
        val triggerAt = System.currentTimeMillis() + 10_000L
        val timeDisplay = DateTimeFormatting.formatTime(LocalTime.now().plusSeconds(10))
        val payload = AlarmPayload(
            key = "test_alarm",
            kind = AlarmKind.TEST,
            title = context.getString(R.string.alarm_test_button),
            timeDisplay = timeDisplay,
            subtitleLine = "Your alarm is working",
            ringLikeAlarm = true,
            attemptNumber = 1,
            notificationId = ReminderConstants.REQ_TEST_ALARM,
            maxRingMillis = AlarmPayload.EVENT_MAX_RING_MS,
        )
        val intent = Intent(context, ReminderReceiver::class.java).apply {
            action = ReminderConstants.ACTION_FIRE_TEST_ALARM
            payload.writeToIntent(this)
        }
        val pi = PendingIntent.getBroadcast(
            context,
            ReminderConstants.REQ_TEST_ALARM,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        scheduleAlarmClockSafe(triggerAt, pi)
    }

    fun scheduleOneMinuteTestReminder() {
        scheduleTestAlarmInTenSeconds()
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
        scheduleNormalExactSafe(next.atZone(zone).toInstant().toEpochMilli(), pi)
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
        scheduleNormalExactSafe(next.atZone(zone).toInstant().toEpochMilli(), pi)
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

    fun checkAlarmReadiness(): AlarmReadinessState {
        return AlarmReadinessState(
            notificationsAllowed = areNotificationsAllowed(),
            exactAlarmsAllowed = canScheduleExactAlarms(),
            fullScreenAllowed = canUseFullScreenIntent(),
            batteryUnrestricted = isIgnoringBatteryOptimizations(),
            alarmVolumeZero = isAlarmVolumeZero(),
        )
    }

    fun areNotificationsAllowed(): Boolean {
        val permGranted = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS,
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
        return permGranted && NotificationManagerCompat.from(context).areNotificationsEnabled()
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

    fun canUseFullScreenIntent(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            nm.canUseFullScreenIntent()
        } else {
            true
        }
    }

    fun isAlarmVolumeZero(): Boolean {
        val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return false
        return runCatching {
            audioManager.getStreamVolume(AudioManager.STREAM_ALARM) == 0
        }.getOrDefault(false)
    }

    fun buildNotificationSettingsIntent(): Intent {
        return Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
            putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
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

    fun buildFullScreenIntentSettingsIntent(): Intent {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT).apply {
                data = Uri.parse("package:${context.packageName}")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        } else {
            buildNotificationSettingsIntent()
        }
    }

    fun buildDndSettingsIntent(): Intent {
        return Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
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

    private fun scheduleAlarmClockSafe(
        triggerAtMillis: Long,
        operation: PendingIntent,
        eventId: Long = -1L,
        placeId: Long = -1L,
    ) {
        val showIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            if (eventId > 0L) {
                putExtra(ReminderConstants.EXTRA_OPEN_EVENT_ID, eventId)
            } else if (placeId > 0L) {
                putExtra(PlaceReminderConstants.EXTRA_OPEN_PLACE_ID, placeId)
            }
        }
        val showPi = PendingIntent.getActivity(
            context,
            (eventId.toInt() xor placeId.toInt()).let { if (it == 0) 700_001 else it },
            showIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        try {
            val info = AlarmManager.AlarmClockInfo(triggerAtMillis, showPi)
            alarmManager.setAlarmClock(info, operation)
        } catch (_: SecurityException) {
            scheduleNormalExactSafe(triggerAtMillis, operation)
        }
    }

    private fun scheduleNormalExactSafe(triggerAtMillis: Long, pendingIntent: PendingIntent) {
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

    private fun retryRequestCodeFor(key: String): Int {
        return 800_000 + (key.hashCode() and 0x7FFF)
    }
}
