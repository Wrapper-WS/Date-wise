package com.example.ui.screens

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Alarm
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.R
import com.example.data.prefs.ReminderStyle
import com.example.data.prefs.UserPreferences
import com.example.reminders.ReminderScheduler
import com.example.ui.components.DatewiseCard
import com.example.ui.theme.DatewiseDimens
import com.example.ui.theme.DatewiseThemeTokens

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DefaultRemindersSettingsScreen(
    preferences: UserPreferences,
    onSetDefaultReminders: (Boolean, Boolean, Boolean, Boolean) -> Unit,
    onBack: () -> Unit,
) {
    SettingsSubScreenScaffold(
        title = stringResource(R.string.settings_default_reminders_title),
        onBack = onBack,
    ) {
        item(key = "default_reminders_card") {
            DatewiseCard {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    FilterChip(
                        selected = preferences.defaultReminderDayBefore,
                        onClick = {
                            onSetDefaultReminders(
                                !preferences.defaultReminderDayBefore,
                                preferences.defaultReminderTwoHours,
                                preferences.defaultReminderThirtyMins,
                                preferences.defaultReminderMorningOf,
                            )
                        },
                        label = {
                            Text(
                                text = stringResource(R.string.reminder_day_before),
                                style = MaterialTheme.typography.labelMedium,
                                modifier = Modifier.padding(vertical = 4.dp),
                            )
                        },
                        modifier = Modifier.heightIn(min = 48.dp),
                    )
                    FilterChip(
                        selected = preferences.defaultReminderTwoHours,
                        onClick = {
                            onSetDefaultReminders(
                                preferences.defaultReminderDayBefore,
                                !preferences.defaultReminderTwoHours,
                                preferences.defaultReminderThirtyMins,
                                preferences.defaultReminderMorningOf,
                            )
                        },
                        label = {
                            Text(
                                text = stringResource(R.string.reminder_two_hours),
                                style = MaterialTheme.typography.labelMedium,
                                modifier = Modifier.padding(vertical = 4.dp),
                            )
                        },
                        modifier = Modifier.heightIn(min = 48.dp),
                    )
                    FilterChip(
                        selected = preferences.defaultReminderThirtyMins,
                        onClick = {
                            onSetDefaultReminders(
                                preferences.defaultReminderDayBefore,
                                preferences.defaultReminderTwoHours,
                                !preferences.defaultReminderThirtyMins,
                                preferences.defaultReminderMorningOf,
                            )
                        },
                        label = {
                            Text(
                                text = stringResource(R.string.reminder_thirty_mins),
                                style = MaterialTheme.typography.labelMedium,
                                modifier = Modifier.padding(vertical = 4.dp),
                            )
                        },
                        modifier = Modifier.heightIn(min = 48.dp),
                    )
                    FilterChip(
                        selected = preferences.defaultReminderMorningOf,
                        onClick = {
                            onSetDefaultReminders(
                                preferences.defaultReminderDayBefore,
                                preferences.defaultReminderTwoHours,
                                preferences.defaultReminderThirtyMins,
                                !preferences.defaultReminderMorningOf,
                            )
                        },
                        label = {
                            Text(
                                text = stringResource(R.string.reminder_morning_of),
                                style = MaterialTheme.typography.labelMedium,
                                modifier = Modifier.padding(vertical = 4.dp),
                            )
                        },
                        modifier = Modifier.heightIn(min = 48.dp),
                    )
                }
            }
        }
    }
}

@Composable
fun AlarmStyleSettingsScreen(
    preferences: UserPreferences,
    onSetReminderStyle: (ReminderStyle) -> Unit,
    onSetAlarmSound: (String, String) -> Unit,
    onSetAlarmGradualVolume: (Boolean) -> Unit,
    onSetAlarmVibrate: (Boolean) -> Unit,
    onSetAlarmSnoozeMinutes: (Int) -> Unit,
    onSetAlarmRingAgainIfMissed: (Boolean) -> Unit,
    onTestAlarm: () -> Unit,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val semantic = DatewiseThemeTokens.semantic

    val ringtonePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val data = result.data
            val pickedUri: Uri? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                data?.getParcelableExtra(RingtoneManager.EXTRA_RINGTONE_PICKED_URI, Uri::class.java)
            } else {
                @Suppress("DEPRECATION")
                data?.getParcelableExtra(RingtoneManager.EXTRA_RINGTONE_PICKED_URI)
            }
            val resolvedTitle = if (pickedUri != null) {
                runCatching {
                    RingtoneManager.getRingtone(context, pickedUri)?.getTitle(context)
                }.getOrNull().orEmpty()
            } else {
                ""
            }
            onSetAlarmSound(pickedUri?.toString().orEmpty(), resolvedTitle)
        }
    }

    val defaultSoundFallback = stringResource(R.string.settings_alarm_sound_default)
    val alarmSoundDisplayName = remember(preferences.alarmSoundUri, preferences.alarmSoundName, defaultSoundFallback) {
        if (preferences.alarmSoundName.isNotBlank()) {
            preferences.alarmSoundName
        } else {
            val uri = preferences.alarmSoundUri
                .takeIf { it.isNotBlank() }
                ?.let { runCatching { Uri.parse(it) }.getOrNull() }
                ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
            val resolved = uri?.let {
                runCatching { RingtoneManager.getRingtone(context, it)?.getTitle(context) }.getOrNull()
            }?.trim().orEmpty()
            if (resolved.isNotBlank() && !resolved.equals("Unknown ringtone", ignoreCase = true)) {
                resolved
            } else {
                defaultSoundFallback
            }
        }
    }

    SettingsSubScreenScaffold(
        title = stringResource(R.string.settings_alarm_style_title),
        onBack = onBack,
    ) {
        item(key = "alarm_style_card") {
            DatewiseCard {
                Text(
                    text = stringResource(R.string.settings_reminder_style_label),
                    style = MaterialTheme.typography.labelMedium,
                    color = semantic.softText,
                )
                Spacer(modifier = Modifier.height(6.dp))

                val styleOptions = listOf(
                    ReminderStyle.ALARM to stringResource(R.string.settings_style_alarm),
                    ReminderStyle.LOUD_NOTIFICATION to stringResource(R.string.settings_style_loud),
                    ReminderStyle.QUIET_NOTIFICATION to stringResource(R.string.settings_style_quiet),
                )
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    styleOptions.forEach { (styleOption, label) ->
                        val isSelected = preferences.reminderStyle == styleOption
                        Surface(
                            onClick = { onSetReminderStyle(styleOption) },
                            shape = RoundedCornerShape(10.dp),
                            color = if (isSelected) {
                                MaterialTheme.colorScheme.primaryContainer
                            } else {
                                MaterialTheme.colorScheme.surface
                            },
                            border = BorderStroke(
                                1.dp,
                                if (isSelected) {
                                    MaterialTheme.colorScheme.primary.copy(alpha = 0.65f)
                                } else {
                                    semantic.cardBorder
                                },
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .testTag("settings_reminder_style_${styleOption.name.lowercase()}"),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 12.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = label,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = if (isSelected) {
                                        MaterialTheme.colorScheme.onPrimaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.onSurface
                                    },
                                    modifier = Modifier.weight(1f),
                                )
                                if (isSelected) {
                                    Icon(
                                        imageVector = Icons.Outlined.Check,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .clickable {
                            val currentUri = preferences.alarmSoundUri
                                .takeIf { it.isNotBlank() }
                                ?.let { runCatching { Uri.parse(it) }.getOrNull() }
                                ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
                            val pickerIntent = Intent(RingtoneManager.ACTION_RINGTONE_PICKER).apply {
                                putExtra(RingtoneManager.EXTRA_RINGTONE_TYPE, RingtoneManager.TYPE_ALARM)
                                putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_DEFAULT, true)
                                putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_SILENT, false)
                                putExtra(
                                    RingtoneManager.EXTRA_RINGTONE_TITLE,
                                    context.getString(R.string.settings_alarm_sound_label),
                                )
                                putExtra(RingtoneManager.EXTRA_RINGTONE_EXISTING_URI, currentUri)
                            }
                            runCatching { ringtonePickerLauncher.launch(pickerIntent) }
                        }
                        .padding(horizontal = 4.dp, vertical = 8.dp)
                        .testTag("settings_alarm_sound_row"),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.weight(1f),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.MusicNote,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp),
                        )
                        Column {
                            Text(
                                text = stringResource(R.string.settings_alarm_sound_label),
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = alarmSoundDisplayName,
                                style = MaterialTheme.typography.bodySmall,
                                color = semantic.softText,
                            )
                        }
                    }
                    Icon(
                        imageVector = Icons.AutoMirrored.Outlined.KeyboardArrowRight,
                        contentDescription = null,
                        tint = semantic.softText,
                        modifier = Modifier.size(20.dp),
                    )
                }

                Spacer(modifier = Modifier.height(10.dp))
                SettingsToggleRow(
                    title = stringResource(R.string.settings_alarm_gradual),
                    subtitle = "Rise to full volume over 10 seconds",
                    checked = preferences.alarmGradualVolume,
                    onCheckedChange = onSetAlarmGradualVolume,
                    tag = "settings_alarm_gradual_switch",
                )

                Spacer(modifier = Modifier.height(10.dp))
                SettingsToggleRow(
                    title = stringResource(R.string.settings_alarm_vibrate),
                    subtitle = "Vibrate while the alarm is ringing",
                    checked = preferences.alarmVibrate,
                    onCheckedChange = onSetAlarmVibrate,
                    tag = "settings_alarm_vibrate_switch",
                )

                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    text = stringResource(R.string.settings_alarm_snooze_length),
                    style = MaterialTheme.typography.labelMedium,
                    color = semantic.softText,
                )
                Spacer(modifier = Modifier.height(6.dp))
                SettingsOptionChipRow(
                    options = listOf(5 to "5 min", 10 to "10 min", 15 to "15 min"),
                    selectedValue = preferences.alarmSnoozeMinutes,
                    onSelect = onSetAlarmSnoozeMinutes,
                    tagPrefix = "settings_snooze_",
                )

                Spacer(modifier = Modifier.height(12.dp))
                SettingsToggleRow(
                    title = stringResource(R.string.settings_alarm_ring_again),
                    subtitle = stringResource(R.string.settings_alarm_ring_again_sub),
                    checked = preferences.alarmRingAgainIfMissed,
                    onCheckedChange = onSetAlarmRingAgainIfMissed,
                    tag = "settings_alarm_ring_again_switch",
                )

                Spacer(modifier = Modifier.height(14.dp))
                OutlinedButton(
                    onClick = onTestAlarm,
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 52.dp)
                        .testTag("settings_test_alarm_button"),
                    shape = RoundedCornerShape(DatewiseDimens.ButtonCorner),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.55f)),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Alarm,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.size(8.dp))
                    Text(
                        text = stringResource(R.string.alarm_test_button),
                        style = MaterialTheme.typography.labelLarge,
                        textAlign = TextAlign.Center,
                    )
                }
            }
        }
    }
}

@Composable
fun KeepRemindersOnTimeScreen(
    reminderScheduler: ReminderScheduler,
    onOpenCheckReminders: () -> Unit,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val semantic = DatewiseThemeTokens.semantic
    var readiness by remember { mutableStateOf(reminderScheduler.checkAlarmReadiness()) }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                readiness = reminderScheduler.checkAlarmReadiness()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val notifLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) {
        readiness = reminderScheduler.checkAlarmReadiness()
    }

    SettingsSubScreenScaffold(
        title = stringResource(R.string.settings_keep_on_time_title),
        onBack = onBack,
    ) {
        item(key = "reliability_help_card") {
            DatewiseCard {
                Text(
                    text = stringResource(R.string.awake_help),
                    style = MaterialTheme.typography.bodySmall,
                    color = semantic.softText,
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = stringResource(R.string.setup_phone_tip),
                    style = MaterialTheme.typography.bodySmall,
                    color = semantic.softText,
                )
                Spacer(modifier = Modifier.height(12.dp))
                OutlinedButton(
                    onClick = {
                        runCatching {
                            context.startActivity(reminderScheduler.buildBatterySettingsIntent())
                        }
                    },
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 52.dp)
                        .testTag("settings_battery_help_button"),
                    shape = RoundedCornerShape(DatewiseDimens.ButtonCorner),
                    border = BorderStroke(1.dp, semantic.cardBorder),
                ) {
                    Text(
                        text = "Open battery settings",
                        style = MaterialTheme.typography.labelLarge,
                        textAlign = TextAlign.Center,
                    )
                }
                Spacer(modifier = Modifier.height(10.dp))
                OutlinedButton(
                    onClick = onOpenCheckReminders,
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 52.dp)
                        .testTag("settings_check_reminders_button"),
                    shape = RoundedCornerShape(DatewiseDimens.ButtonCorner),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.NotificationsActive,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.size(8.dp))
                    Text(
                        text = stringResource(R.string.check_my_reminders),
                        style = MaterialTheme.typography.labelLarge,
                        textAlign = TextAlign.Center,
                    )
                }
            }
        }

        item(key = "reliability_checklist_card") {
            AlarmReadinessChecklistCard(
                readiness = readiness,
                reminderScheduler = reminderScheduler,
                onRequestNotifications = {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    } else {
                        runCatching {
                            context.startActivity(reminderScheduler.buildNotificationSettingsIntent())
                        }
                    }
                },
                onRecheckVolume = {
                    readiness = reminderScheduler.checkAlarmReadiness()
                },
            )
        }

        item(key = "reliability_dnd_note") {
            AlarmDndNoteCard()
        }

        if (readiness.allReady) {
            item(key = "reliability_all_ready") {
                AlarmEverythingReadyCard()
            }
        }
    }
}

@Composable
fun DailySummariesSettingsScreen(
    preferences: UserPreferences,
    onSetMorningSummary: (Boolean) -> Unit,
    onSetSundayLookAhead: (Boolean) -> Unit,
    onBack: () -> Unit,
) {
    SettingsSubScreenScaffold(
        title = stringResource(R.string.settings_daily_summaries_title),
        onBack = onBack,
    ) {
        item(key = "summaries_card") {
            DatewiseCard {
                SettingsToggleRow(
                    title = "Morning summary",
                    subtitle = "Every day at 7:00 am",
                    checked = preferences.morningSummaryEnabled,
                    onCheckedChange = onSetMorningSummary,
                    tag = "settings_morning_summary_switch",
                )
                Spacer(modifier = Modifier.height(10.dp))
                SettingsToggleRow(
                    title = "Sunday look-ahead",
                    subtitle = "Every Sunday at 7:00 pm",
                    checked = preferences.sundayLookAheadEnabled,
                    onCheckedChange = onSetSundayLookAhead,
                    tag = "settings_sunday_lookahead_switch",
                )
            }
        }
    }
}

@Composable
fun ScheduleWarningsSettingsScreen(
    preferences: UserPreferences,
    onSetTightGapMinutes: (Int) -> Unit,
    onBack: () -> Unit,
) {
    SettingsSubScreenScaffold(
        title = stringResource(R.string.settings_schedule_warnings_title),
        onBack = onBack,
    ) {
        item(key = "gap_card") {
            DatewiseCard {
                Text(
                    text = stringResource(R.string.settings_schedule_warnings_heading),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Spacer(modifier = Modifier.height(12.dp))
                SettingsOptionChipRow(
                    options = listOf(30 to "30m", 60 to "60m", 90 to "90m", 120 to "120m"),
                    selectedValue = preferences.tightGapMinutes,
                    onSelect = onSetTightGapMinutes,
                    tagPrefix = "gap_chip_",
                )
            }
        }
    }
}
