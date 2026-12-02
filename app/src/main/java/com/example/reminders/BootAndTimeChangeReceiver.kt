package com.example.reminders

import android.app.AlarmManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.example.data.local.DatewiseDatabase
import com.example.data.prefs.PreferencesRepository
import com.example.places.PlaceGeofenceEngine
import com.example.places.PlaceSafetyCheckWorker
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * Restores all scheduled exact reminders, daily/weekly summary alarms, and active
 * place geofences after phone restart, time change, timezone change, exact-alarm grant, or app update.
 */
class BootAndTimeChangeReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        if (
            action != Intent.ACTION_BOOT_COMPLETED &&
            action != Intent.ACTION_TIME_CHANGED &&
            action != Intent.ACTION_TIMEZONE_CHANGED &&
            action != Intent.ACTION_MY_PACKAGE_REPLACED &&
            action != AlarmManager.ACTION_SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED
        ) {
            return
        }

        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val db = DatewiseDatabase.getInstance(context)
                val prefsRepo = PreferencesRepository(context)
                val events = db.eventDao().getAllEventsOnce()
                val prefs = prefsRepo.getCurrentPreferences()
                ReminderScheduler(context).rescheduleAll(events, prefs)
                PlaceGeofenceEngine(context).syncAllActiveGeofences()
                PlaceSafetyCheckWorker.schedulePeriodicSafetyCheck(context)
            } finally {
                pendingResult.finish()
            }
        }
    }
}
