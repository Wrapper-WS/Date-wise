package com.example.data.prefs

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.ui.theme.ThemeMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.datewiseDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "datewise_prefs",
)

enum class ReminderStyle {
    ALARM,
    LOUD_NOTIFICATION,
    QUIET_NOTIFICATION,
}

data class UserPreferences(
    val hasCompletedOnboarding: Boolean = false,
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val defaultReminderDayBefore: Boolean = true,
    val defaultReminderTwoHours: Boolean = true,
    val defaultReminderThirtyMins: Boolean = false,
    val defaultReminderMorningOf: Boolean = true,
    val morningSummaryEnabled: Boolean = false,
    val sundayLookAheadEnabled: Boolean = false,
    val tightGapMinutes: Int = 90,
    val checkPhoneCalendarForClashes: Boolean = false,
    val addEventsToPhoneCalendar: Boolean = false,
    val selectedPhoneCalendarId: Long? = null,
    val selectedPhoneCalendarName: String = "",
    val placeRemindersEnabled: Boolean = true,
    val placeDefaultRadiusMeters: Int = 300,
    val placeCooldownHours: Int = 2,
    val placeQuietHoursEnabled: Boolean = false,
    val placeQuietStartHour: Int = 22,
    val placeQuietEndHour: Int = 7,
    val reminderStyle: ReminderStyle = ReminderStyle.ALARM,
    val alarmSoundUri: String = "",
    val alarmSoundName: String = "",
    val alarmGradualVolume: Boolean = true,
    val alarmVibrate: Boolean = true,
    val alarmSnoozeMinutes: Int = 10,
    val alarmRingAgainIfMissed: Boolean = true,
    val calendarLinkTidyDone: Boolean = false,
)

class PreferencesRepository(private val context: Context) {

    private object Keys {
        val HAS_COMPLETED_ONBOARDING = booleanPreferencesKey("has_completed_onboarding")
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val DEFAULT_REMINDER_DAY_BEFORE = booleanPreferencesKey("default_reminder_day_before")
        val DEFAULT_REMINDER_TWO_HOURS = booleanPreferencesKey("default_reminder_two_hours")
        val DEFAULT_REMINDER_THIRTY_MINS = booleanPreferencesKey("default_reminder_thirty_mins")
        val DEFAULT_REMINDER_MORNING_OF = booleanPreferencesKey("default_reminder_morning_of")
        val MORNING_SUMMARY_ENABLED = booleanPreferencesKey("morning_summary_enabled")
        val SUNDAY_LOOKAHEAD_ENABLED = booleanPreferencesKey("sunday_lookahead_enabled")
        val TIGHT_GAP_MINUTES = intPreferencesKey("tight_gap_minutes")
        val CHECK_PHONE_CAL_CLASHES = booleanPreferencesKey("check_phone_cal_clashes")
        val ADD_EVENTS_TO_PHONE_CAL = booleanPreferencesKey("add_events_to_phone_cal")
        val SELECTED_PHONE_CAL_ID = longPreferencesKey("selected_phone_cal_id")
        val SELECTED_PHONE_CAL_NAME = stringPreferencesKey("selected_phone_cal_name")
        val PLACE_REMINDERS_ENABLED = booleanPreferencesKey("place_reminders_enabled")
        val PLACE_DEFAULT_RADIUS = intPreferencesKey("place_default_radius")
        val PLACE_COOLDOWN_HOURS = intPreferencesKey("place_cooldown_hours")
        val PLACE_QUIET_HOURS_ENABLED = booleanPreferencesKey("place_quiet_hours_enabled")
        val PLACE_QUIET_START_HOUR = intPreferencesKey("place_quiet_start_hour")
        val PLACE_QUIET_END_HOUR = intPreferencesKey("place_quiet_end_hour")
        val REMINDER_STYLE = stringPreferencesKey("reminder_style")
        val ALARM_SOUND_URI = stringPreferencesKey("alarm_sound_uri")
        val ALARM_SOUND_NAME = stringPreferencesKey("alarm_sound_name")
        val ALARM_GRADUAL_VOLUME = booleanPreferencesKey("alarm_gradual_volume")
        val ALARM_VIBRATE = booleanPreferencesKey("alarm_vibrate")
        val ALARM_SNOOZE_MINUTES = intPreferencesKey("alarm_snooze_minutes")
        val ALARM_RING_AGAIN_IF_MISSED = booleanPreferencesKey("alarm_ring_again_if_missed")
        val CALENDAR_LINK_TIDY_DONE = booleanPreferencesKey("calendar_link_tidy_v1_done")
    }

    val preferences: Flow<UserPreferences> = context.datewiseDataStore.data.map { prefs ->
        val rawTheme = prefs[Keys.THEME_MODE]
        val theme = ThemeMode.entries.firstOrNull { it.name == rawTheme } ?: ThemeMode.SYSTEM
        val rawStyle = prefs[Keys.REMINDER_STYLE]
        val style = ReminderStyle.entries.firstOrNull { it.name == rawStyle } ?: ReminderStyle.ALARM
        UserPreferences(
            hasCompletedOnboarding = prefs[Keys.HAS_COMPLETED_ONBOARDING] ?: false,
            themeMode = theme,
            defaultReminderDayBefore = prefs[Keys.DEFAULT_REMINDER_DAY_BEFORE] ?: true,
            defaultReminderTwoHours = prefs[Keys.DEFAULT_REMINDER_TWO_HOURS] ?: true,
            defaultReminderThirtyMins = prefs[Keys.DEFAULT_REMINDER_THIRTY_MINS] ?: false,
            defaultReminderMorningOf = prefs[Keys.DEFAULT_REMINDER_MORNING_OF] ?: true,
            morningSummaryEnabled = prefs[Keys.MORNING_SUMMARY_ENABLED] ?: false,
            sundayLookAheadEnabled = prefs[Keys.SUNDAY_LOOKAHEAD_ENABLED] ?: false,
            tightGapMinutes = prefs[Keys.TIGHT_GAP_MINUTES] ?: 90,
            checkPhoneCalendarForClashes = prefs[Keys.CHECK_PHONE_CAL_CLASHES] ?: false,
            addEventsToPhoneCalendar = prefs[Keys.ADD_EVENTS_TO_PHONE_CAL] ?: false,
            selectedPhoneCalendarId = prefs[Keys.SELECTED_PHONE_CAL_ID],
            selectedPhoneCalendarName = prefs[Keys.SELECTED_PHONE_CAL_NAME] ?: "",
            placeRemindersEnabled = prefs[Keys.PLACE_REMINDERS_ENABLED] ?: true,
            placeDefaultRadiusMeters = prefs[Keys.PLACE_DEFAULT_RADIUS] ?: 300,
            placeCooldownHours = prefs[Keys.PLACE_COOLDOWN_HOURS] ?: 2,
            placeQuietHoursEnabled = prefs[Keys.PLACE_QUIET_HOURS_ENABLED] ?: false,
            placeQuietStartHour = prefs[Keys.PLACE_QUIET_START_HOUR] ?: 22,
            placeQuietEndHour = prefs[Keys.PLACE_QUIET_END_HOUR] ?: 7,
            reminderStyle = style,
            alarmSoundUri = prefs[Keys.ALARM_SOUND_URI] ?: "",
            alarmSoundName = prefs[Keys.ALARM_SOUND_NAME] ?: "",
            alarmGradualVolume = prefs[Keys.ALARM_GRADUAL_VOLUME] ?: true,
            alarmVibrate = prefs[Keys.ALARM_VIBRATE] ?: true,
            alarmSnoozeMinutes = (prefs[Keys.ALARM_SNOOZE_MINUTES] ?: 10).coerceIn(5, 15),
            alarmRingAgainIfMissed = prefs[Keys.ALARM_RING_AGAIN_IF_MISSED] ?: true,
            calendarLinkTidyDone = prefs[Keys.CALENDAR_LINK_TIDY_DONE] ?: false,
        )
    }

    suspend fun getCurrentPreferences(): UserPreferences = preferences.first()

    suspend fun setOnboardingCompleted(completed: Boolean) {
        context.datewiseDataStore.edit { it[Keys.HAS_COMPLETED_ONBOARDING] = completed }
    }

    suspend fun setThemeMode(mode: ThemeMode) {
        context.datewiseDataStore.edit { it[Keys.THEME_MODE] = mode.name }
    }

    suspend fun setDefaultReminders(
        dayBefore: Boolean,
        twoHours: Boolean,
        thirtyMins: Boolean,
        morningOf: Boolean,
    ) {
        context.datewiseDataStore.edit {
            it[Keys.DEFAULT_REMINDER_DAY_BEFORE] = dayBefore
            it[Keys.DEFAULT_REMINDER_TWO_HOURS] = twoHours
            it[Keys.DEFAULT_REMINDER_THIRTY_MINS] = thirtyMins
            it[Keys.DEFAULT_REMINDER_MORNING_OF] = morningOf
        }
    }

    suspend fun setMorningSummaryEnabled(enabled: Boolean) {
        context.datewiseDataStore.edit { it[Keys.MORNING_SUMMARY_ENABLED] = enabled }
    }

    suspend fun setSundayLookAheadEnabled(enabled: Boolean) {
        context.datewiseDataStore.edit { it[Keys.SUNDAY_LOOKAHEAD_ENABLED] = enabled }
    }

    suspend fun setTightGapMinutes(minutes: Int) {
        context.datewiseDataStore.edit { it[Keys.TIGHT_GAP_MINUTES] = minutes.coerceIn(15, 240) }
    }

    suspend fun setCheckPhoneCalendarForClashes(enabled: Boolean) {
        context.datewiseDataStore.edit { it[Keys.CHECK_PHONE_CAL_CLASHES] = enabled }
    }

    suspend fun setAddEventsToPhoneCalendar(enabled: Boolean) {
        context.datewiseDataStore.edit { it[Keys.ADD_EVENTS_TO_PHONE_CAL] = enabled }
    }

    suspend fun setSelectedPhoneCalendar(id: Long?, name: String) {
        context.datewiseDataStore.edit {
            if (id != null) {
                it[Keys.SELECTED_PHONE_CAL_ID] = id
                it[Keys.SELECTED_PHONE_CAL_NAME] = name
            } else {
                it.remove(Keys.SELECTED_PHONE_CAL_ID)
                it[Keys.SELECTED_PHONE_CAL_NAME] = ""
            }
        }
    }

    suspend fun setPlaceRemindersEnabled(enabled: Boolean) {
        context.datewiseDataStore.edit { it[Keys.PLACE_REMINDERS_ENABLED] = enabled }
    }

    suspend fun setPlaceDefaultRadius(meters: Int) {
        context.datewiseDataStore.edit { it[Keys.PLACE_DEFAULT_RADIUS] = meters }
    }

    suspend fun setPlaceCooldownHours(hours: Int) {
        context.datewiseDataStore.edit { it[Keys.PLACE_COOLDOWN_HOURS] = hours.coerceIn(1, 24) }
    }

    suspend fun setPlaceQuietHours(enabled: Boolean, startHour: Int, endHour: Int) {
        context.datewiseDataStore.edit {
            it[Keys.PLACE_QUIET_HOURS_ENABLED] = enabled
            it[Keys.PLACE_QUIET_START_HOUR] = startHour.coerceIn(0, 23)
            it[Keys.PLACE_QUIET_END_HOUR] = endHour.coerceIn(0, 23)
        }
    }

    suspend fun setReminderStyle(style: ReminderStyle) {
        context.datewiseDataStore.edit { it[Keys.REMINDER_STYLE] = style.name }
    }

    suspend fun setAlarmSound(uri: String, name: String) {
        context.datewiseDataStore.edit {
            it[Keys.ALARM_SOUND_URI] = uri
            it[Keys.ALARM_SOUND_NAME] = name
        }
    }

    suspend fun setAlarmGradualVolume(enabled: Boolean) {
        context.datewiseDataStore.edit { it[Keys.ALARM_GRADUAL_VOLUME] = enabled }
    }

    suspend fun setAlarmVibrate(enabled: Boolean) {
        context.datewiseDataStore.edit { it[Keys.ALARM_VIBRATE] = enabled }
    }

    suspend fun setAlarmSnoozeMinutes(minutes: Int) {
        context.datewiseDataStore.edit { it[Keys.ALARM_SNOOZE_MINUTES] = minutes.coerceIn(5, 15) }
    }

    suspend fun setAlarmRingAgainIfMissed(enabled: Boolean) {
        context.datewiseDataStore.edit { it[Keys.ALARM_RING_AGAIN_IF_MISSED] = enabled }
    }

    suspend fun setCalendarLinkTidyDone(done: Boolean) {
        context.datewiseDataStore.edit { it[Keys.CALENDAR_LINK_TIDY_DONE] = done }
    }
}
