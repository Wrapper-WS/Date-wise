package com.example.places

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.location.LocationManager
import androidx.core.app.NotificationManagerCompat
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.R
import com.example.data.local.DatewiseDatabase
import com.example.data.local.PlaceFrequency
import com.example.data.local.PlaceReminderEntity
import com.example.data.local.PlaceStatus
import com.example.data.local.PlaceTrigger
import com.example.data.prefs.PreferencesRepository
import com.example.data.prefs.ReminderStyle
import com.example.data.prefs.UserPreferences
import com.example.domain.DateTimeFormatting
import com.example.reminders.AlarmKind
import com.example.reminders.AlarmPayload
import com.example.reminders.ReminderAlarmService
import com.google.android.gms.location.Geofence
import com.google.android.gms.location.GeofencingEvent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.time.LocalTime
import java.util.concurrent.TimeUnit

private fun firePlaceReminder(
    context: Context,
    reminder: PlaceReminderEntity,
    prefs: UserPreferences,
    engine: PlaceGeofenceEngine,
) {
    val shouldRingLikeAlarm = prefs.reminderStyle == ReminderStyle.ALARM && reminder.ringLikeAlarm
    if (shouldRingLikeAlarm) {
        val subtitle = when (reminder.placeTrigger) {
            PlaceTrigger.ARRIVE -> context.getString(R.string.place_notif_arrive, reminder.name)
            PlaceTrigger.LEAVE -> context.getString(R.string.place_notif_leave, reminder.name)
        }
        val payload = AlarmPayload(
            key = "place_${reminder.id}",
            kind = AlarmKind.PLACE,
            placeId = reminder.id,
            eventId = reminder.linkedEventId ?: -1L,
            title = reminder.name,
            timeDisplay = DateTimeFormatting.formatTime(LocalTime.now()),
            place = reminder.name,
            subtitleLine = subtitle,
            note = reminder.note,
            flyerPath = reminder.linkedFlyerPath,
            ringLikeAlarm = reminder.ringLikeAlarm,
            attemptNumber = 1,
            notificationId = PlaceReminderConstants.notificationIdFor(reminder.id),
            maxRingMillis = AlarmPayload.PLACE_MAX_RING_MS,
        )
        ReminderAlarmService.startAlarm(context, payload)
    } else {
        engine.postPlaceNotification(
            reminder = reminder,
            quiet = prefs.reminderStyle == ReminderStyle.QUIET_NOTIFICATION,
        )
    }
}

class PlaceGeofenceReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val geofencingEvent = GeofencingEvent.fromIntent(intent) ?: return
        if (geofencingEvent.hasError()) return

        val transition = geofencingEvent.geofenceTransition
        if (transition != Geofence.GEOFENCE_TRANSITION_ENTER &&
            transition != Geofence.GEOFENCE_TRANSITION_EXIT
        ) {
            return
        }

        val triggeredIds = geofencingEvent.triggeringGeofences
            ?.mapNotNull { PlaceReminderConstants.parsePlaceIdFromRequestId(it.requestId) }
            .orEmpty()
        if (triggeredIds.isEmpty()) return

        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val db = DatewiseDatabase.getInstance(context)
                val dao = db.placeReminderDao()
                val prefs = PreferencesRepository(context).getCurrentPreferences()
                val engine = PlaceGeofenceEngine(context)

                for (placeId in triggeredIds) {
                    val reminder = dao.getById(placeId) ?: continue
                    if (!PlaceRuleEvaluator.shouldRingNow(reminder, prefs)) continue

                    firePlaceReminder(context, reminder, prefs, engine)
                    dao.updateLastRang(placeId, System.currentTimeMillis())

                    if (reminder.isTestReminder) {
                        dao.updateStatus(placeId, PlaceStatus.DONE.name)
                        engine.syncAllActiveGeofences()
                    }
                }
            } finally {
                pendingResult.finish()
            }
        }
    }
}

class PlaceActionReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val placeId = intent.getLongExtra(PlaceReminderConstants.EXTRA_PLACE_ID, -1L)
        if (placeId <= 0L) return

        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val db = DatewiseDatabase.getInstance(context)
                val dao = db.placeReminderDao()
                val prefs = PreferencesRepository(context).getCurrentPreferences()
                val engine = PlaceGeofenceEngine(context)

                when (intent.action) {
                    PlaceReminderConstants.ACTION_PLACE_DONE -> {
                        val notifId = intent.getIntExtra(
                            PlaceReminderConstants.EXTRA_PLACE_NOTIF_ID,
                            PlaceReminderConstants.notificationIdFor(placeId),
                        )
                        NotificationManagerCompat.from(context).cancel(notifId)
                        val reminder = dao.getById(placeId)
                        if (reminder != null && reminder.placeFrequency == PlaceFrequency.JUST_ONCE) {
                            dao.updateStatus(placeId, PlaceStatus.DONE.name)
                            engine.syncAllActiveGeofences()
                        }
                    }

                    PlaceReminderConstants.ACTION_PLACE_DELAYED_FIRE -> {
                        val reminder = dao.getById(placeId)
                        if (reminder != null && reminder.placeStatus != PlaceStatus.DONE) {
                            firePlaceReminder(context, reminder, prefs, engine)
                        }
                    }
                }
            } finally {
                pendingResult.finish()
            }
        }
    }
}

class LocationProviderChangedReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != LocationManager.PROVIDERS_CHANGED_ACTION) return
        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                PlaceGeofenceEngine(context).syncAllActiveGeofences()
            } finally {
                pendingResult.finish()
            }
        }
    }
}

class PlaceSafetyCheckWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        PlaceGeofenceEngine(applicationContext).syncAllActiveGeofences()
        return Result.success()
    }

    companion object {
        private const val WORK_NAME = "datewise_place_safety_check"

        fun schedulePeriodicSafetyCheck(context: Context) {
            val request = PeriodicWorkRequestBuilder<PlaceSafetyCheckWorker>(6, TimeUnit.HOURS).build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                WORK_NAME,
                ExistingPeriodicWorkPolicy.KEEP,
                request,
            )
        }
    }
}
