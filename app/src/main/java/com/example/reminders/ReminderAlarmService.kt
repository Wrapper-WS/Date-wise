package com.example.reminders

import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.data.local.DatewiseDatabase
import com.example.data.local.PlaceFrequency
import com.example.data.local.PlaceStatus
import com.example.data.prefs.PreferencesRepository
import com.example.data.prefs.UserPreferences
import com.example.places.PlaceGeofenceEngine
import com.example.places.PlaceReminderConstants
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Foreground service that rings like a real alarm clock:
 * - High-importance "Reminder alarms" notification with full-screen intent + large Dismiss/Snooze banner
 * - Holds WakeLock while ringing
 * - Loops sound via AudioAttributes.USAGE_ALARM (rings even on silent/vibrate)
 * - Optional gradual 10-second volume ramp + repeating vibration (always vibrates if alarm volume is 0)
 * - Falls back cleanly: chosen sound -> default alarm sound -> strongest vibration; never crashes
 * - Single active alarm playback; merges simultaneous reminders into one alarm screen
 * - Auto-stops after ring timeout (2 min event / 30s place), posts persistent "Missed reminder" notification,
 *   and schedules retry after 5 minutes up to 3 times if enabled.
 */
class ReminderAlarmService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private var mediaPlayer: MediaPlayer? = null
    private var vibrator: Vibrator? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private var rampJob: Job? = null
    private var timeoutJob: Job? = null
    private var isPlaybackActive: Boolean = false
    private var currentSnoozeMinutes: Int = 10

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val action = intent?.action ?: ACTION_START_ALARM
        when (action) {
            ACTION_START_ALARM -> {
                val payload = AlarmPayload.fromIntent(intent)
                if (payload == null) {
                    if (AlarmStateHolder.snapshot().isEmpty()) {
                        stopSelf()
                    }
                    return START_NOT_STICKY
                }
                handleStartAlarm(payload)
            }
            ACTION_DISMISS_ALARM -> handleDismissAlarm()
            ACTION_SNOOZE_ALARM -> handleSnoozeAlarm()
            ACTION_OPEN_EVENT -> intent?.let { handleOpenFromAlarm(it) }
        }
        return START_NOT_STICKY
    }

    private fun handleStartAlarm(payload: AlarmPayload) {
        val scheduler = ReminderScheduler(this)
        scheduler.ensureNotificationChannels()

        // Cancel any previous missed-reminder notification for this item
        NotificationManagerCompat.from(this).cancel(missedNotificationIdFor(payload))

        val activeList = AlarmStateHolder.addOrUpdate(payload)

        // Start foreground immediately before any async work to satisfy Android's 5s FGS rule
        val initialNotification = buildAlarmNotification(activeList, currentSnoozeMinutes)
        startForegroundSafe(initialNotification)

        acquireWakeLock(payload.maxRingMillis + 15_000L)

        // Launch full-screen alarm UI when allowed/possible (notification full-screen intent also handles locked state)
        runCatching {
            val activityIntent = buildAlarmActivityIntent(payload)
            val pm = getSystemService(Context.POWER_SERVICE) as? PowerManager
            if (pm != null && !pm.isInteractive) {
                startActivity(activityIntent)
            }
        }

        serviceScope.launch(Dispatchers.IO) {
            val prefs = runCatching { PreferencesRepository(applicationContext).getCurrentPreferences() }
                .getOrElse { UserPreferences() }
            currentSnoozeMinutes = prefs.alarmSnoozeMinutes.coerceIn(5, 15)

            // Update notification with actual user snooze minutes & full list
            val updatedNotif = buildAlarmNotification(AlarmStateHolder.snapshot(), currentSnoozeMinutes)
            runCatching {
                NotificationManagerCompat.from(applicationContext).notify(ALARM_FOREGROUND_NOTIF_ID, updatedNotif)
            }

            launch(Dispatchers.Main.immediate) {
                if (!isPlaybackActive) {
                    isPlaybackActive = true
                    startSoundAndVibration(prefs)
                }
                resetTimeoutJob(AlarmStateHolder.snapshot(), prefs)
            }
        }
    }

    private fun startSoundAndVibration(prefs: UserPreferences) {
        val audioManager = getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        val alarmVolume = runCatching {
            audioManager?.getStreamVolume(AudioManager.STREAM_ALARM) ?: 1
        }.getOrDefault(1)

        val soundStarted = startAlarmSoundWithFallbacks(prefs)

        // Always vibrate if: user enabled vibrate, alarm volume is 0, or sound failed to play
        val shouldVibrate = prefs.alarmVibrate || alarmVolume == 0 || !soundStarted
        if (shouldVibrate) {
            startAlarmVibration(strongest = !soundStarted || alarmVolume == 0)
        }
    }

    private fun startAlarmSoundWithFallbacks(prefs: UserPreferences): Boolean {
        val candidateUris = buildList<Uri> {
            if (prefs.alarmSoundUri.isNotBlank()) {
                runCatching { Uri.parse(prefs.alarmSoundUri) }.getOrNull()?.let { add(it) }
            }
            RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)?.let { add(it) }
            RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)?.let { add(it) }
            RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)?.let { add(it) }
        }.distinct()

        for (uri in candidateUris) {
            if (tryStartMediaPlayer(uri, prefs.alarmGradualVolume)) {
                return true
            }
        }
        return false
    }

    private fun tryStartMediaPlayer(uri: Uri, gradualVolume: Boolean): Boolean {
        stopMediaPlayerOnly()
        val attrs = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_ALARM)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()

        return runCatching {
            val mp = MediaPlayer()
            mp.setAudioAttributes(attrs)
            mp.setDataSource(applicationContext, uri)
            mp.isLooping = true
            mp.prepare()
            val startVol = if (gradualVolume) 0.12f else 1.0f
            mp.setVolume(startVol, startVol)
            mp.start()
            mediaPlayer = mp

            if (gradualVolume) {
                rampJob?.cancel()
                rampJob = serviceScope.launch {
                    val steps = 20
                    val stepDelayMs = 500L // ~10 seconds total
                    for (i in 1..steps) {
                        if (!isActive) break
                        delay(stepDelayMs)
                        val vol = (0.12f + (0.88f * (i.toFloat() / steps.toFloat()))).coerceIn(0.12f, 1.0f)
                        runCatching { mediaPlayer?.setVolume(vol, vol) }
                    }
                }
            }
            true
        }.getOrElse {
            stopMediaPlayerOnly()
            false
        }
    }

    private fun startAlarmVibration(strongest: Boolean) {
        stopVibrationOnly()
        runCatching {
            val vib = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val vm = getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
                vm?.defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
            } ?: return

            if (!vib.hasVibrator()) return
            vibrator = vib

            val pattern = if (strongest) {
                longArrayOf(0L, 900L, 350L, 900L, 600L)
            } else {
                longArrayOf(0L, 700L, 450L, 700L, 850L)
            }
            val amplitudes = if (strongest) {
                intArrayOf(0, 255, 0, 255, 0)
            } else {
                intArrayOf(0, 220, 0, 220, 0)
            }

            val effect = if (vib.hasAmplitudeControl()) {
                VibrationEffect.createWaveform(pattern, amplitudes, 0)
            } else {
                VibrationEffect.createWaveform(pattern, 0)
            }

            val attrs = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ALARM)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build()

            @Suppress("DEPRECATION")
            vib.vibrate(effect, attrs)
        }
    }

    private fun resetTimeoutJob(activeList: List<AlarmPayload>, prefs: UserPreferences) {
        timeoutJob?.cancel()
        val maxRingMs = activeList.maxOfOrNull { it.maxRingMillis } ?: AlarmPayload.EVENT_MAX_RING_MS
        timeoutJob = serviceScope.launch {
            delay(maxRingMs)
            handleAlarmTimedOut(prefs)
        }
    }

    private fun handleAlarmTimedOut(prefs: UserPreferences) {
        val missedItems = AlarmStateHolder.clear()
        stopPlaybackAndWakeLock()

        val scheduler = ReminderScheduler(applicationContext)
        for (item in missedItems) {
            postMissedReminderNotification(item, prefs.alarmSnoozeMinutes)
            if (prefs.alarmRingAgainIfMissed &&
                item.kind != AlarmKind.TEST &&
                item.attemptNumber < AlarmPayload.MAX_MISSED_ATTEMPTS
            ) {
                scheduler.scheduleMissedRetry(item)
            }
        }

        stopForegroundAndSelf()
    }

    private fun handleDismissAlarm() {
        val dismissedItems = AlarmStateHolder.clear()
        stopPlaybackAndWakeLock()

        val nm = NotificationManagerCompat.from(this)
        dismissedItems.forEach { nm.cancel(missedNotificationIdFor(it)) }

        // Mark JUST_ONCE place reminders as done when dismissed
        val placeIds = dismissedItems.filter { it.kind == AlarmKind.PLACE && it.placeId > 0L }
            .map { it.placeId }
            .distinct()
        if (placeIds.isNotEmpty()) {
            CoroutineScope(Dispatchers.IO).launch {
                runCatching {
                    val dao = DatewiseDatabase.getInstance(applicationContext).placeReminderDao()
                    val engine = PlaceGeofenceEngine(applicationContext)
                    var changed = false
                    for (pid in placeIds) {
                        val rem = dao.getById(pid)
                        if (rem != null && rem.placeFrequency == PlaceFrequency.JUST_ONCE) {
                            dao.updateStatus(pid, PlaceStatus.DONE.name)
                            changed = true
                        }
                    }
                    if (changed) {
                        engine.syncAllActiveGeofences()
                    }
                }
            }
        }

        stopForegroundAndSelf()
    }

    private fun handleSnoozeAlarm() {
        val snoozedItems = AlarmStateHolder.clear()
        stopPlaybackAndWakeLock()

        val nm = NotificationManagerCompat.from(this)
        snoozedItems.forEach { nm.cancel(missedNotificationIdFor(it)) }

        CoroutineScope(Dispatchers.IO).launch {
            val prefs = runCatching { PreferencesRepository(applicationContext).getCurrentPreferences() }
                .getOrElse { UserPreferences() }
            val snoozeMins = prefs.alarmSnoozeMinutes.coerceIn(5, 15)
            val scheduler = ReminderScheduler(applicationContext)
            snoozedItems.forEach { item ->
                scheduler.scheduleAlarmSnooze(item, snoozeMins)
            }
        }

        stopForegroundAndSelf()
    }

    private fun handleOpenFromAlarm(intent: Intent) {
        val items = AlarmStateHolder.clear()
        stopPlaybackAndWakeLock()

        val eventId = intent.getLongExtra(ReminderConstants.EXTRA_EVENT_ID, -1L)
            .takeIf { it > 0L }
            ?: items.firstOrNull { it.eventId > 0L }?.eventId
            ?: -1L
        val placeId = intent.getLongExtra(AlarmPayload.EXTRA_ALARM_PLACE_ID, -1L)
            .takeIf { it > 0L }
            ?: items.firstOrNull { it.placeId > 0L }?.placeId
            ?: -1L

        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            if (eventId > 0L) {
                putExtra(ReminderConstants.EXTRA_OPEN_EVENT_ID, eventId)
            } else if (placeId > 0L) {
                putExtra(PlaceReminderConstants.EXTRA_OPEN_PLACE_ID, placeId)
            }
        }
        runCatching { startActivity(openIntent) }
        stopForegroundAndSelf()
    }

    private fun buildAlarmNotification(
        activeAlarms: List<AlarmPayload>,
        snoozeMinutes: Int,
    ): Notification {
        val primary = activeAlarms.firstOrNull()
        val title = when {
            activeAlarms.size > 1 -> "${activeAlarms.size} reminders right now"
            primary != null -> primary.title
            else -> getString(R.string.alarm_label_reminder)
        }
        val body = when {
            activeAlarms.size > 1 -> activeAlarms.joinToString("\n") { item ->
                listOf(item.title, item.subtitleLine.ifBlank { item.timeDisplay })
                    .filter { it.isNotBlank() }
                    .joinToString(" — ")
            }
            primary != null -> {
                if (primary.kind == AlarmKind.PLACE) {
                    listOf(primary.subtitleLine, primary.note)
                        .filter { it.isNotBlank() }
                        .joinToString("\n")
                        .ifBlank { primary.title }
                } else {
                    listOf(primary.subtitleLine, primary.timeDisplay, primary.place)
                        .filter { it.isNotBlank() }
                        .joinToString(" • ")
                        .ifBlank { getString(R.string.alarm_label_reminder) }
                }
            }
            else -> getString(R.string.alarm_label_reminder)
        }

        val fullScreenIntent = buildAlarmActivityIntent(primary)
        val fullScreenPi = PendingIntent.getActivity(
            this,
            REQ_FULL_SCREEN_ALARM,
            fullScreenIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val dismissIntent = Intent(this, ReminderAlarmService::class.java).apply {
            action = ACTION_DISMISS_ALARM
        }
        val dismissPi = PendingIntent.getService(
            this,
            REQ_DISMISS_ALARM,
            dismissIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val snoozeIntent = Intent(this, ReminderAlarmService::class.java).apply {
            action = ACTION_SNOOZE_ALARM
        }
        val snoozePi = PendingIntent.getService(
            this,
            REQ_SNOOZE_ALARM,
            snoozeIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        return NotificationCompat.Builder(this, ReminderConstants.CHANNEL_REMINDER_ALARMS)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle(title)
            .setContentText(body.lineSequence().firstOrNull().orEmpty())
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setOngoing(true)
            .setAutoCancel(false)
            .setSilent(true) // Service plays audio via USAGE_ALARM
            .setContentIntent(fullScreenPi)
            .setFullScreenIntent(fullScreenPi, true)
            .addAction(0, getString(R.string.alarm_dismiss), dismissPi)
            .addAction(0, getString(R.string.alarm_snooze_minutes, snoozeMinutes), snoozePi)
            .build()
    }

    private fun postMissedReminderNotification(payload: AlarmPayload, snoozeMinutes: Int) {
        val missedId = missedNotificationIdFor(payload)
        val title = getString(R.string.alarm_missed_title, payload.title)
        val body = if (payload.kind == AlarmKind.PLACE) {
            listOf(payload.subtitleLine, payload.note)
                .filter { it.isNotBlank() }
                .joinToString(" — ")
                .ifBlank { payload.title }
        } else {
            listOf(payload.timeDisplay, payload.place, payload.subtitleLine)
                .filter { it.isNotBlank() }
                .joinToString(" • ")
                .ifBlank { getString(R.string.alarm_missed_label) }
        }

        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            if (payload.eventId > 0L) {
                putExtra(ReminderConstants.EXTRA_OPEN_EVENT_ID, payload.eventId)
            } else if (payload.placeId > 0L) {
                putExtra(PlaceReminderConstants.EXTRA_OPEN_PLACE_ID, payload.placeId)
            }
        }
        val openPi = PendingIntent.getActivity(
            this,
            missedId + 1,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val dismissIntent = Intent(this, ReminderReceiver::class.java).apply {
            action = ReminderConstants.ACTION_DISMISS_MISSED
            payload.writeToIntent(this)
            putExtra(ReminderConstants.EXTRA_NOTIFICATION_ID, missedId)
        }
        val dismissPi = PendingIntent.getBroadcast(
            this,
            missedId + 2,
            dismissIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val snoozeIntent = Intent(this, ReminderReceiver::class.java).apply {
            action = ReminderConstants.ACTION_SNOOZE_MISSED
            payload.writeToIntent(this)
            putExtra(ReminderConstants.EXTRA_NOTIFICATION_ID, missedId)
        }
        val snoozePi = PendingIntent.getBroadcast(
            this,
            missedId + 3,
            snoozeIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val notification = NotificationCompat.Builder(this, ReminderConstants.CHANNEL_EVENT_REMINDERS)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setOngoing(true)
            .setAutoCancel(false)
            .setSilent(true)
            .setContentIntent(openPi)
            .addAction(0, getString(R.string.alarm_dismiss), dismissPi)
            .addAction(0, getString(R.string.alarm_snooze_minutes, snoozeMinutes), snoozePi)
            .build()

        runCatching {
            NotificationManagerCompat.from(this).notify(missedId, notification)
        }
    }

    private fun buildAlarmActivityIntent(payload: AlarmPayload?): Intent {
        return Intent(this, ReminderAlarmActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                Intent.FLAG_ACTIVITY_SINGLE_TOP or
                Intent.FLAG_ACTIVITY_CLEAR_TOP or
                Intent.FLAG_ACTIVITY_NO_USER_ACTION
            payload?.writeToIntent(this)
        }
    }

    private fun startForegroundSafe(notification: Notification) {
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                ServiceCompat.startForeground(
                    this,
                    ALARM_FOREGROUND_NOTIF_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK,
                )
            } else {
                startForeground(ALARM_FOREGROUND_NOTIF_ID, notification)
            }
        }
    }

    private fun acquireWakeLock(timeoutMs: Long) {
        runCatching {
            val pm = getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return
            if (wakeLock == null) {
                wakeLock = pm.newWakeLock(
                    PowerManager.PARTIAL_WAKE_LOCK,
                    "Datewise:ReminderAlarmWakeLock",
                ).apply { setReferenceCounted(false) }
            }
            wakeLock?.acquire(timeoutMs.coerceIn(30_000L, 180_000L))
        }
    }

    private fun stopPlaybackAndWakeLock() {
        isPlaybackActive = false
        rampJob?.cancel()
        rampJob = null
        timeoutJob?.cancel()
        timeoutJob = null
        stopMediaPlayerOnly()
        stopVibrationOnly()
        runCatching {
            if (wakeLock?.isHeld == true) {
                wakeLock?.release()
            }
        }
    }

    private fun stopMediaPlayerOnly() {
        runCatching {
            mediaPlayer?.let { mp ->
                if (mp.isPlaying) mp.stop()
                mp.reset()
                mp.release()
            }
        }
        mediaPlayer = null
    }

    private fun stopVibrationOnly() {
        runCatching { vibrator?.cancel() }
        vibrator = null
    }

    private fun stopForegroundAndSelf() {
        runCatching { ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE) }
        runCatching { NotificationManagerCompat.from(this).cancel(ALARM_FOREGROUND_NOTIF_ID) }
        stopSelf()
    }

    override fun onDestroy() {
        stopPlaybackAndWakeLock()
        serviceScope.cancel()
        super.onDestroy()
    }

    companion object {
        const val ACTION_START_ALARM = "com.example.datewise.ACTION_START_ALARM"
        const val ACTION_DISMISS_ALARM = "com.example.datewise.ACTION_DISMISS_ALARM"
        const val ACTION_SNOOZE_ALARM = "com.example.datewise.ACTION_SNOOZE_ALARM"
        const val ACTION_OPEN_EVENT = "com.example.datewise.ACTION_OPEN_EVENT"

        const val ALARM_FOREGROUND_NOTIF_ID = 910_001
        private const val REQ_FULL_SCREEN_ALARM = 910_010
        private const val REQ_DISMISS_ALARM = 910_011
        private const val REQ_SNOOZE_ALARM = 910_012

        fun missedNotificationIdFor(payload: AlarmPayload): Int {
            return 920_000 + (payload.key.hashCode() and 0x7FFF)
        }

        fun startAlarm(context: Context, payload: AlarmPayload) {
            val intent = Intent(context, ReminderAlarmService::class.java).apply {
                action = ACTION_START_ALARM
                payload.writeToIntent(this)
            }
            runCatching {
                ContextCompat.startForegroundService(context, intent)
            }
        }

        fun dismissActive(context: Context) {
            val intent = Intent(context, ReminderAlarmService::class.java).apply {
                action = ACTION_DISMISS_ALARM
            }
            runCatching { context.startService(intent) }
        }

        fun snoozeActive(context: Context) {
            val intent = Intent(context, ReminderAlarmService::class.java).apply {
                action = ACTION_SNOOZE_ALARM
            }
            runCatching { context.startService(intent) }
        }

        fun openEventFromAlarm(context: Context, eventId: Long = -1L, placeId: Long = -1L) {
            val intent = Intent(context, ReminderAlarmService::class.java).apply {
                action = ACTION_OPEN_EVENT
                putExtra(ReminderConstants.EXTRA_EVENT_ID, eventId)
                putExtra(AlarmPayload.EXTRA_ALARM_PLACE_ID, placeId)
            }
            runCatching { context.startService(intent) }
        }
    }
}
