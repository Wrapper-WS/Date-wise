package com.example.reminders

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.example.MainActivity
import com.example.R
import com.example.data.local.DatewiseDatabase
import com.example.data.local.EventStatus
import com.example.data.local.PlaceFrequency
import com.example.data.local.PlaceStatus
import com.example.data.prefs.PreferencesRepository
import com.example.data.prefs.ReminderStyle
import com.example.data.prefs.UserPreferences
import com.example.domain.DateTimeFormatting
import com.example.places.PlaceGeofenceEngine
import com.example.places.PlaceReminderConstants
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.LocalTime

class ReminderReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val scheduler = ReminderScheduler(context)
        scheduler.ensureNotificationChannels()

        when (intent.action) {
            ReminderConstants.ACTION_FIRE_EVENT_REMINDER -> handleEventOrPlaceReminder(context, intent)
            ReminderConstants.ACTION_FIRE_TEST_ALARM,
            ReminderConstants.ACTION_FIRE_TEST_REMINDER,
            -> handleTestAlarm(context, intent)
            ReminderConstants.ACTION_SNOOZE_15 -> handleNotificationSnooze(context, intent, scheduler)
            ReminderConstants.ACTION_DONE -> handleDone(context, intent)
            ReminderConstants.ACTION_DISMISS_MISSED -> handleDismissMissed(context, intent, scheduler)
            ReminderConstants.ACTION_SNOOZE_MISSED -> handleSnoozeMissed(context, intent, scheduler)
            ReminderConstants.ACTION_FIRE_MORNING_SUMMARY -> handleSummary(context, scheduler, isWeekly = false)
            ReminderConstants.ACTION_FIRE_SUNDAY_LOOKAHEAD -> handleSummary(context, scheduler, isWeekly = true)
        }
    }

    private fun handleEventOrPlaceReminder(context: Context, intent: Intent) {
        val rawPayload = AlarmPayload.fromIntent(intent) ?: return
        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val prefs = runCatching { PreferencesRepository(context).getCurrentPreferences() }
                    .getOrElse { UserPreferences() }
                val db = DatewiseDatabase.getInstance(context)

                val resolvedPayload: AlarmPayload = when (rawPayload.kind) {
                    AlarmKind.EVENT -> {
                        if (rawPayload.eventId > 0L) {
                            val event = db.eventDao().getEventById(rawPayload.eventId)
                                ?: return@launch // Event was deleted
                            if (event.eventStatus == EventStatus.NOT_GOING) {
                                return@launch // User marked Not going
                            }
                            val timeDisplay = if (event.allDay) {
                                context.getString(R.string.all_day)
                            } else {
                                DateTimeFormatting.formatTimeRaw(event.startTime)
                                    .ifBlank { rawPayload.timeDisplay }
                            }
                            rawPayload.copy(
                                title = event.title,
                                timeDisplay = timeDisplay,
                                place = event.placeSummary,
                                flyerPath = event.flyerPath,
                                ringLikeAlarm = event.ringLikeAlarm,
                            )
                        } else {
                            rawPayload
                        }
                    }

                    AlarmKind.PLACE -> {
                        if (rawPayload.placeId > 0L) {
                            val rem = db.placeReminderDao().getById(rawPayload.placeId)
                                ?: return@launch
                            if (rem.placeStatus == PlaceStatus.DONE) return@launch
                            rawPayload.copy(
                                title = rem.name,
                                note = rem.note,
                                flyerPath = rem.linkedFlyerPath,
                                ringLikeAlarm = rem.ringLikeAlarm,
                                timeDisplay = DateTimeFormatting.formatTime(LocalTime.now()),
                                maxRingMillis = AlarmPayload.PLACE_MAX_RING_MS,
                            )
                        } else {
                            rawPayload
                        }
                    }

                    AlarmKind.TEST -> rawPayload
                }

                val shouldRingLikeAlarm = prefs.reminderStyle == ReminderStyle.ALARM && resolvedPayload.ringLikeAlarm
                if (shouldRingLikeAlarm) {
                    ReminderAlarmService.startAlarm(context, resolvedPayload)
                } else {
                    val quiet = prefs.reminderStyle == ReminderStyle.QUIET_NOTIFICATION
                    postStandardReminderNotification(
                        context = context,
                        payload = resolvedPayload,
                        snoozeMinutes = prefs.alarmSnoozeMinutes,
                        quiet = quiet,
                    )
                }
            } finally {
                pendingResult.finish()
            }
        }
    }

    private fun handleTestAlarm(context: Context, intent: Intent) {
        val payload = AlarmPayload.fromIntent(intent) ?: AlarmPayload(
            key = "test_alarm",
            kind = AlarmKind.TEST,
            title = context.getString(R.string.alarm_test_button),
            timeDisplay = DateTimeFormatting.formatTime(LocalTime.now()),
            subtitleLine = "Your alarm is working",
            ringLikeAlarm = true,
            notificationId = ReminderConstants.REQ_TEST_ALARM,
            maxRingMillis = AlarmPayload.EVENT_MAX_RING_MS,
        )
        ReminderAlarmService.startAlarm(context, payload)
    }

    private fun postStandardReminderNotification(
        context: Context,
        payload: AlarmPayload,
        snoozeMinutes: Int,
        quiet: Boolean,
    ) {
        val notifId = payload.notificationId
        val channelId = if (quiet) {
            ReminderConstants.CHANNEL_QUIET_REMINDERS
        } else {
            ReminderConstants.CHANNEL_EVENT_REMINDERS
        }

        val title = if (payload.kind == AlarmKind.PLACE) {
            payload.subtitleLine.ifBlank { payload.title }
        } else {
            payload.title
        }
        val bodyText = if (payload.kind == AlarmKind.PLACE) {
            payload.note.ifBlank { payload.title }
        } else {
            listOf(payload.subtitleLine, payload.timeDisplay, payload.place)
                .filter { it.isNotBlank() }
                .joinToString(" • ")
                .ifBlank { "Upcoming event in Datewise" }
        }

        val openIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            if (payload.eventId > 0L) {
                putExtra(ReminderConstants.EXTRA_OPEN_EVENT_ID, payload.eventId)
            } else if (payload.placeId > 0L) {
                putExtra(PlaceReminderConstants.EXTRA_OPEN_PLACE_ID, payload.placeId)
            }
        }
        val openPi = PendingIntent.getActivity(
            context,
            notifId + 1,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val snoozeIntent = Intent(context, ReminderReceiver::class.java).apply {
            action = ReminderConstants.ACTION_SNOOZE_15
            payload.writeToIntent(this)
        }
        val snoozePi = PendingIntent.getBroadcast(
            context,
            notifId + 2,
            snoozeIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val doneIntent = Intent(context, ReminderReceiver::class.java).apply {
            action = ReminderConstants.ACTION_DONE
            payload.writeToIntent(this)
        }
        val donePi = PendingIntent.getBroadcast(
            context,
            notifId + 3,
            doneIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val notification = NotificationCompat.Builder(context, channelId)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle(title)
            .setContentText(bodyText)
            .setStyle(NotificationCompat.BigTextStyle().bigText(bodyText))
            .setPriority(if (quiet) NotificationCompat.PRIORITY_DEFAULT else NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setSilent(quiet)
            .setContentIntent(openPi)
            .setAutoCancel(true)
            .addAction(0, context.getString(R.string.alarm_snooze_minutes, snoozeMinutes), snoozePi)
            .addAction(0, context.getString(R.string.alarm_dismiss), donePi)
            .build()

        runCatching {
            NotificationManagerCompat.from(context).notify(notifId, notification)
        }
    }

    private fun handleNotificationSnooze(context: Context, intent: Intent, scheduler: ReminderScheduler) {
        val payload = AlarmPayload.fromIntent(intent) ?: return
        NotificationManagerCompat.from(context).cancel(payload.notificationId)
        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val prefs = runCatching { PreferencesRepository(context).getCurrentPreferences() }
                    .getOrElse { UserPreferences() }
                scheduler.scheduleAlarmSnooze(payload, prefs.alarmSnoozeMinutes)
            } finally {
                pendingResult.finish()
            }
        }
    }

    private fun handleDone(context: Context, intent: Intent) {
        val notifId = intent.getIntExtra(ReminderConstants.EXTRA_NOTIFICATION_ID, 1001)
        NotificationManagerCompat.from(context).cancel(notifId)
    }

    private fun handleDismissMissed(context: Context, intent: Intent, scheduler: ReminderScheduler) {
        val notifId = intent.getIntExtra(ReminderConstants.EXTRA_NOTIFICATION_ID, 1001)
        NotificationManagerCompat.from(context).cancel(notifId)
        val payload = AlarmPayload.fromIntent(intent) ?: return
        scheduler.cancelMissedRetry(payload.key)

        if (payload.kind == AlarmKind.PLACE && payload.placeId > 0L) {
            val pendingResult = goAsync()
            CoroutineScope(Dispatchers.IO).launch {
                try {
                    val dao = DatewiseDatabase.getInstance(context).placeReminderDao()
                    val rem = dao.getById(payload.placeId)
                    if (rem != null && rem.placeFrequency == PlaceFrequency.JUST_ONCE) {
                        dao.updateStatus(payload.placeId, PlaceStatus.DONE.name)
                        PlaceGeofenceEngine(context).syncAllActiveGeofences()
                    }
                } finally {
                    pendingResult.finish()
                }
            }
        }
    }

    private fun handleSnoozeMissed(context: Context, intent: Intent, scheduler: ReminderScheduler) {
        val notifId = intent.getIntExtra(ReminderConstants.EXTRA_NOTIFICATION_ID, 1001)
        NotificationManagerCompat.from(context).cancel(notifId)
        val payload = AlarmPayload.fromIntent(intent) ?: return
        scheduler.cancelMissedRetry(payload.key)

        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val prefs = runCatching { PreferencesRepository(context).getCurrentPreferences() }
                    .getOrElse { UserPreferences() }
                scheduler.scheduleAlarmSnooze(payload, prefs.alarmSnoozeMinutes)
            } finally {
                pendingResult.finish()
            }
        }
    }

    private fun handleSummary(context: Context, scheduler: ReminderScheduler, isWeekly: Boolean) {
        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val db = DatewiseDatabase.getInstance(context)
                val all = db.eventDao().getAllEventsOnce()
                val today = LocalDate.now()
                val active = all.filter { it.eventStatus != EventStatus.NOT_GOING }

                val (title, body, notifId) = if (!isWeekly) {
                    val todayEvents = active.filter {
                        DateTimeFormatting.parseLocalDate(it.startDate) == today
                    }
                    val text = when (todayEvents.size) {
                        0 -> "You are free all day."
                        1 -> "1 event today: ${todayEvents.first().title}"
                        else -> "${todayEvents.size} events today, starting with ${todayEvents.first().title}"
                    }
                    Triple("Today on Datewise", text, ReminderConstants.REQ_MORNING_SUMMARY)
                } else {
                    val endOfWeek = today.plusDays(7)
                    val weekEvents = active.filter { ev ->
                        val d = DateTimeFormatting.parseLocalDate(ev.startDate) ?: return@filter false
                        !d.isBefore(today.plusDays(1)) && !d.isAfter(endOfWeek)
                    }
                    val text = when (weekEvents.size) {
                        0 -> "Your week ahead is completely free."
                        1 -> "1 event coming up this week: ${weekEvents.first().title}"
                        else -> "${weekEvents.size} events planned for the week ahead."
                    }
                    Triple("Your week ahead", text, ReminderConstants.REQ_SUNDAY_LOOKAHEAD)
                }

                val openIntent = Intent(context, MainActivity::class.java).apply {
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                }
                val openPi = PendingIntent.getActivity(
                    context,
                    notifId,
                    openIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                )

                val notification = NotificationCompat.Builder(context, ReminderConstants.CHANNEL_DAILY_SUMMARY)
                    .setSmallIcon(R.drawable.ic_launcher_foreground)
                    .setContentTitle(title)
                    .setContentText(body)
                    .setContentIntent(openPi)
                    .setAutoCancel(true)
                    .build()

                runCatching {
                    NotificationManagerCompat.from(context).notify(notifId, notification)
                }

                if (isWeekly) {
                    scheduler.scheduleNextSundayLookAhead()
                } else {
                    scheduler.scheduleNextMorningSummary()
                }
            } finally {
                pendingResult.finish()
            }
        }
    }
}
