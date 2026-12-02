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
import com.example.domain.DateTimeFormatting
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.time.LocalDate

class ReminderReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val scheduler = ReminderScheduler(context)
        scheduler.ensureNotificationChannels()

        when (intent.action) {
            ReminderConstants.ACTION_FIRE_EVENT_REMINDER -> handleEventReminder(context, intent)
            ReminderConstants.ACTION_FIRE_TEST_REMINDER -> handleTestReminder(context, intent)
            ReminderConstants.ACTION_SNOOZE_15 -> handleSnooze(context, intent, scheduler)
            ReminderConstants.ACTION_DONE -> handleDone(context, intent)
            ReminderConstants.ACTION_FIRE_MORNING_SUMMARY -> handleSummary(context, scheduler, isWeekly = false)
            ReminderConstants.ACTION_FIRE_SUNDAY_LOOKAHEAD -> handleSummary(context, scheduler, isWeekly = true)
        }
    }

    private fun handleEventReminder(context: Context, intent: Intent) {
        val eventId = intent.getLongExtra(ReminderConstants.EXTRA_EVENT_ID, -1L)
        val title = intent.getStringExtra(ReminderConstants.EXTRA_EVENT_TITLE).orEmpty()
            .ifBlank { context.getString(R.string.app_name) }
        val timeLabel = intent.getStringExtra(ReminderConstants.EXTRA_EVENT_TIME).orEmpty()
        val place = intent.getStringExtra(ReminderConstants.EXTRA_EVENT_PLACE).orEmpty()
        val notifId = intent.getIntExtra(ReminderConstants.EXTRA_NOTIFICATION_ID, 1001)

        val bodyText = listOf(timeLabel, place).filter { it.isNotBlank() }.joinToString(" - ")
            .ifBlank { "Upcoming event in Datewise" }

        val openIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(ReminderConstants.EXTRA_OPEN_EVENT_ID, eventId)
        }
        val openPi = PendingIntent.getActivity(
            context,
            notifId + 1,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val snoozeIntent = Intent(context, ReminderReceiver::class.java).apply {
            action = ReminderConstants.ACTION_SNOOZE_15
            putExtra(ReminderConstants.EXTRA_EVENT_ID, eventId)
            putExtra(ReminderConstants.EXTRA_EVENT_TITLE, title)
            putExtra(ReminderConstants.EXTRA_EVENT_TIME, timeLabel)
            putExtra(ReminderConstants.EXTRA_EVENT_PLACE, place)
            putExtra(ReminderConstants.EXTRA_NOTIFICATION_ID, notifId)
        }
        val snoozePi = PendingIntent.getBroadcast(
            context,
            notifId + 2,
            snoozeIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val doneIntent = Intent(context, ReminderReceiver::class.java).apply {
            action = ReminderConstants.ACTION_DONE
            putExtra(ReminderConstants.EXTRA_NOTIFICATION_ID, notifId)
        }
        val donePi = PendingIntent.getBroadcast(
            context,
            notifId + 3,
            doneIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val notification = NotificationCompat.Builder(context, ReminderConstants.CHANNEL_EVENT_REMINDERS)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle(title)
            .setContentText(bodyText)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setContentIntent(openPi)
            .setAutoCancel(true)
            .addAction(0, context.getString(R.string.notif_snooze), snoozePi)
            .addAction(0, context.getString(R.string.notif_done), donePi)
            .addAction(0, context.getString(R.string.notif_open), openPi)
            .build()

        runCatching {
            NotificationManagerCompat.from(context).notify(notifId, notification)
        }
    }

    private fun handleTestReminder(context: Context, intent: Intent) {
        val notifId = intent.getIntExtra(ReminderConstants.EXTRA_NOTIFICATION_ID, ReminderConstants.REQ_TEST_REMINDER)
        val openIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val openPi = PendingIntent.getActivity(
            context,
            notifId,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = NotificationCompat.Builder(context, ReminderConstants.CHANNEL_EVENT_REMINDERS)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle("Datewise reminders are working")
            .setContentText("Your reminders are ready and will ring on time.")
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setContentIntent(openPi)
            .setAutoCancel(true)
            .build()

        runCatching {
            NotificationManagerCompat.from(context).notify(notifId, notification)
        }
    }

    private fun handleSnooze(context: Context, intent: Intent, scheduler: ReminderScheduler) {
        val eventId = intent.getLongExtra(ReminderConstants.EXTRA_EVENT_ID, -1L)
        val title = intent.getStringExtra(ReminderConstants.EXTRA_EVENT_TITLE).orEmpty()
        val timeLabel = intent.getStringExtra(ReminderConstants.EXTRA_EVENT_TIME).orEmpty()
        val place = intent.getStringExtra(ReminderConstants.EXTRA_EVENT_PLACE).orEmpty()
        val notifId = intent.getIntExtra(ReminderConstants.EXTRA_NOTIFICATION_ID, 1001)

        NotificationManagerCompat.from(context).cancel(notifId)
        scheduler.scheduleSnooze(eventId, title, timeLabel, place, notifId)
    }

    private fun handleDone(context: Context, intent: Intent) {
        val notifId = intent.getIntExtra(ReminderConstants.EXTRA_NOTIFICATION_ID, 1001)
        NotificationManagerCompat.from(context).cancel(notifId)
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
