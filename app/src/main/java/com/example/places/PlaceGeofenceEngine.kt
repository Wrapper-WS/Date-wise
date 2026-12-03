package com.example.places

import android.Manifest
import android.annotation.SuppressLint
import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.data.local.DatewiseDatabase
import com.example.data.local.PlaceReminderEntity
import com.example.data.local.PlaceTrigger
import com.example.data.prefs.PreferencesRepository
import com.google.android.gms.common.ConnectionResult
import com.google.android.gms.common.GoogleApiAvailability
import com.google.android.gms.location.Geofence
import com.google.android.gms.location.GeofencingRequest
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.tasks.CancellationTokenSource
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

object PlaceReminderConstants {
    const val CHANNEL_PLACE_REMINDERS = "datewise_place_reminders"

    const val ACTION_GEOFENCE_EVENT = "com.example.datewise.ACTION_PLACE_GEOFENCE_EVENT"
    const val ACTION_PLACE_DONE = "com.example.datewise.ACTION_PLACE_DONE"
    const val ACTION_PLACE_DELAYED_FIRE = "com.example.datewise.ACTION_PLACE_DELAYED_FIRE"

    const val EXTRA_PLACE_ID = "extra_place_id"
    const val EXTRA_OPEN_PLACE_ID = "extra_open_place_id"
    const val EXTRA_PLACE_REMIND_LATER_ID = "extra_place_remind_later_id"
    const val EXTRA_PLACE_NOTIF_ID = "extra_place_notif_id"
    const val EXTRA_LINKED_EVENT_ID = "extra_linked_event_id"

    const val GEOFENCE_PREFIX = "datewise_place_"
    const val REQ_GEOFENCE_PI = 710_001

    fun geofenceRequestId(placeId: Long): String = "$GEOFENCE_PREFIX$placeId"

    fun parsePlaceIdFromRequestId(requestId: String): Long? =
        requestId.removePrefix(GEOFENCE_PREFIX).toLongOrNull()

    fun notificationIdFor(placeId: Long): Int =
        (720_000 + (placeId.toInt() and 0x0FFF)).coerceAtLeast(720_001)
}

data class PlaceReadinessState(
    val playServicesAvailable: Boolean,
    val locationEnabled: Boolean,
    val foregroundLocationGranted: Boolean,
    val backgroundLocationGranted: Boolean,
    val notificationsGranted: Boolean,
    val batteryUnrestricted: Boolean,
    val waitingCount: Int,
) {
    val allLocationReady: Boolean
        get() = playServicesAvailable && locationEnabled && foregroundLocationGranted && backgroundLocationGranted

    val everythingReady: Boolean
        get() = allLocationReady && notificationsGranted && batteryUnrestricted
}

class PlaceGeofenceEngine(private val context: Context) {

    private val geofencingClient by lazy { LocationServices.getGeofencingClient(context) }
    private val fusedLocationClient by lazy { LocationServices.getFusedLocationProviderClient(context) }

    fun isPlayServicesAvailable(): Boolean {
        val result = runCatching {
            GoogleApiAvailability.getInstance().isGooglePlayServicesAvailable(context)
        }.getOrDefault(ConnectionResult.SERVICE_MISSING)
        return result == ConnectionResult.SUCCESS
    }

    fun hasForegroundLocationPermission(): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED

    fun hasBackgroundLocationPermission(): Boolean {
        if (!hasForegroundLocationPermission()) return false
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_BACKGROUND_LOCATION) ==
                PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }

    fun hasNotificationPermission(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
                PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }

    fun isLocationEnabled(): Boolean {
        val lm = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager ?: return false
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            lm.isLocationEnabled
        } else {
            @Suppress("DEPRECATION")
            lm.isProviderEnabled(LocationManager.GPS_PROVIDER) ||
                lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER)
        }
    }

    fun buildLocationSettingsIntent(): Intent =
        Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }

    fun buildAppSettingsIntent(): Intent =
        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
            data = Uri.parse("package:${context.packageName}")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }

    fun ensurePlaceNotificationChannel() {
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val channel = NotificationChannel(
            PlaceReminderConstants.CHANNEL_PLACE_REMINDERS,
            context.getString(R.string.channel_place_reminders),
            NotificationManager.IMPORTANCE_HIGH,
        ).apply {
            description = "Reminders when you arrive at or leave saved places"
            enableVibration(true)
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
        }
        manager.createNotificationChannel(channel)
    }

    private fun geofencePendingIntent(): PendingIntent {
        val intent = Intent(context, PlaceGeofenceReceiver::class.java).apply {
            action = PlaceReminderConstants.ACTION_GEOFENCE_EVENT
        }
        val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
        } else {
            PendingIntent.FLAG_UPDATE_CURRENT
        }
        return PendingIntent.getBroadcast(
            context,
            PlaceReminderConstants.REQ_GEOFENCE_PI,
            intent,
            flags,
        )
    }

    @SuppressLint("MissingPermission")
    suspend fun syncAllActiveGeofences() {
        if (!isPlayServicesAvailable()) return
        val prefs = PreferencesRepository(context).getCurrentPreferences()
        val pendingIntent = geofencePendingIntent()

        // Clear existing geofences first to guarantee exact sync
        suspendCancellableCoroutine<Unit> { cont ->
            geofencingClient.removeGeofences(pendingIntent)
                .addOnCompleteListener { if (cont.isActive) cont.resume(Unit) }
        }

        if (!prefs.placeRemindersEnabled || !hasBackgroundLocationPermission() || !isLocationEnabled()) {
            return
        }

        val activeReminders = DatewiseDatabase.getInstance(context)
            .placeReminderDao()
            .getActiveOnce()
            .take(PlaceRuleEvaluator.MAX_ACTIVE_PLACE_REMINDERS)

        if (activeReminders.isEmpty()) return

        val geofences = activeReminders.map { reminder ->
            val transition = when (reminder.placeTrigger) {
                PlaceTrigger.ARRIVE -> Geofence.GEOFENCE_TRANSITION_ENTER
                PlaceTrigger.LEAVE -> Geofence.GEOFENCE_TRANSITION_EXIT
            }
            Geofence.Builder()
                .setRequestId(PlaceReminderConstants.geofenceRequestId(reminder.id))
                .setCircularRegion(
                    reminder.latitude,
                    reminder.longitude,
                    reminder.radiusMeters.coerceIn(100, 1000).toFloat(),
                )
                .setTransitionTypes(transition)
                .setExpirationDuration(Geofence.NEVER_EXPIRE)
                .setNotificationResponsiveness(15_000)
                .build()
        }

        val request = GeofencingRequest.Builder()
            .setInitialTrigger(0) // Never fire immediately on creation
            .addGeofences(geofences)
            .build()

        suspendCancellableCoroutine<Unit> { cont ->
            runCatching {
                geofencingClient.addGeofences(request, pendingIntent)
                    .addOnCompleteListener { if (cont.isActive) cont.resume(Unit) }
            }.onFailure {
                if (cont.isActive) cont.resume(Unit)
            }
        }
    }

    @SuppressLint("MissingPermission")
    suspend fun removeAllGeofences() {
        if (!isPlayServicesAvailable()) return
        val pendingIntent = geofencePendingIntent()
        suspendCancellableCoroutine<Unit> { cont ->
            runCatching {
                geofencingClient.removeGeofences(pendingIntent)
                    .addOnCompleteListener { if (cont.isActive) cont.resume(Unit) }
            }.onFailure {
                if (cont.isActive) cont.resume(Unit)
            }
        }
    }

    @SuppressLint("MissingPermission")
    suspend fun getCurrentLocation(): Pair<Double, Double>? {
        if (!isPlayServicesAvailable() || !hasForegroundLocationPermission() || !isLocationEnabled()) {
            return null
        }
        val fresh = suspendCancellableCoroutine<Location?> { cont ->
            val cts = CancellationTokenSource()
            cont.invokeOnCancellation { cts.cancel() }
            runCatching {
                fusedLocationClient.getCurrentLocation(Priority.PRIORITY_HIGH_ACCURACY, cts.token)
                    .addOnSuccessListener { loc -> if (cont.isActive) cont.resume(loc) }
                    .addOnFailureListener { if (cont.isActive) cont.resume(null) }
            }.onFailure {
                if (cont.isActive) cont.resume(null)
            }
        }
        if (fresh != null) return fresh.latitude to fresh.longitude

        val last = suspendCancellableCoroutine<Location?> { cont ->
            runCatching {
                fusedLocationClient.lastLocation
                    .addOnSuccessListener { loc -> if (cont.isActive) cont.resume(loc) }
                    .addOnFailureListener { if (cont.isActive) cont.resume(null) }
            }.onFailure {
                if (cont.isActive) cont.resume(null)
            }
        }
        return last?.let { it.latitude to it.longitude }
    }

    @SuppressLint("MissingPermission")
    suspend fun getLastKnownLocation(): Pair<Double, Double>? {
        if (!hasForegroundLocationPermission()) return null
        if (isPlayServicesAvailable()) {
            val fused = suspendCancellableCoroutine<Location?> { cont ->
                runCatching {
                    fusedLocationClient.lastLocation
                        .addOnSuccessListener { loc -> if (cont.isActive) cont.resume(loc) }
                        .addOnFailureListener { if (cont.isActive) cont.resume(null) }
                }.onFailure {
                    if (cont.isActive) cont.resume(null)
                }
            }
            if (fused != null) return fused.latitude to fused.longitude
        }
        val lm = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager ?: return null
        val providers = listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER)
        val best = providers.mapNotNull { provider ->
            runCatching { lm.getLastKnownLocation(provider) }.getOrNull()
        }.maxByOrNull { it.time }
        return best?.let { it.latitude to it.longitude }
    }

    fun postPlaceNotification(reminder: PlaceReminderEntity, quiet: Boolean = false) {
        ensurePlaceNotificationChannel()
        if (quiet) {
            com.example.reminders.ReminderScheduler(context).ensureNotificationChannels()
        }
        val notifId = PlaceReminderConstants.notificationIdFor(reminder.id)
        val title = when (reminder.placeTrigger) {
            PlaceTrigger.ARRIVE -> context.getString(R.string.place_notif_arrive, reminder.name)
            PlaceTrigger.LEAVE -> context.getString(R.string.place_notif_leave, reminder.name)
        }
        val body = reminder.note.ifBlank { reminder.name }

        val openPlaceIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(PlaceReminderConstants.EXTRA_OPEN_PLACE_ID, reminder.id)
        }
        val openPlacePi = PendingIntent.getActivity(
            context,
            notifId + 1,
            openPlaceIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val doneIntent = Intent(context, PlaceActionReceiver::class.java).apply {
            action = PlaceReminderConstants.ACTION_PLACE_DONE
            putExtra(PlaceReminderConstants.EXTRA_PLACE_ID, reminder.id)
            putExtra(PlaceReminderConstants.EXTRA_PLACE_NOTIF_ID, notifId)
        }
        val donePi = PendingIntent.getBroadcast(
            context,
            notifId + 2,
            doneIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val laterIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(PlaceReminderConstants.EXTRA_PLACE_REMIND_LATER_ID, reminder.id)
            putExtra(PlaceReminderConstants.EXTRA_PLACE_NOTIF_ID, notifId)
        }
        val laterPi = PendingIntent.getActivity(
            context,
            notifId + 3,
            laterIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val channelId = if (quiet) {
            com.example.reminders.ReminderConstants.CHANNEL_QUIET_REMINDERS
        } else {
            PlaceReminderConstants.CHANNEL_PLACE_REMINDERS
        }
        val priority = if (quiet) {
            NotificationCompat.PRIORITY_DEFAULT
        } else {
            NotificationCompat.PRIORITY_HIGH
        }

        val builder = NotificationCompat.Builder(context, channelId)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle(title)
            .setContentText(body)
            .setPriority(priority)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setContentIntent(openPlacePi)
            .setAutoCancel(true)
            .addAction(0, context.getString(R.string.notif_done), donePi)
            .addAction(0, context.getString(R.string.place_notif_remind_later), laterPi)

        val linkedEventId = reminder.linkedEventId
        if (linkedEventId != null) {
            val flyerIntent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                putExtra(com.example.reminders.ReminderConstants.EXTRA_OPEN_EVENT_ID, linkedEventId)
            }
            val flyerPi = PendingIntent.getActivity(
                context,
                notifId + 4,
                flyerIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            builder.addAction(0, context.getString(R.string.place_notif_see_flyer), flyerPi)
        } else {
            builder.addAction(0, context.getString(R.string.notif_open), openPlacePi)
        }

        runCatching {
            NotificationManagerCompat.from(context).notify(notifId, builder.build())
        }
    }

    fun scheduleDelayedPlaceReminder(placeId: Long, delayMinutes: Int) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val triggerAt = System.currentTimeMillis() + delayMinutes * 60_000L
        val reqCode = PlaceReminderConstants.notificationIdFor(placeId) + 5000
        val intent = Intent(context, PlaceActionReceiver::class.java).apply {
            action = PlaceReminderConstants.ACTION_PLACE_DELAYED_FIRE
            putExtra(PlaceReminderConstants.EXTRA_PLACE_ID, placeId)
        }
        val pi = PendingIntent.getBroadcast(
            context,
            reqCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !alarmManager.canScheduleExactAlarms()) {
                alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pi)
            } else {
                alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pi)
            }
        } catch (_: SecurityException) {
            alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pi)
        }
    }
}
