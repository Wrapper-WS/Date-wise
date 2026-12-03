package com.example.ui.screens

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.DoNotDisturbOn
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.R
import com.example.reminders.ReminderScheduler
import com.example.ui.components.DatewiseCard
import com.example.ui.components.DatewisePrimaryButton
import com.example.ui.components.MeaningBadge
import com.example.ui.theme.DatewiseDimens
import com.example.ui.theme.DatewiseThemeTokens

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CheckRemindersScreen(
    reminderScheduler: ReminderScheduler,
    onTestAlarm: () -> Unit,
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

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = stringResource(R.string.check_my_reminders),
                        style = MaterialTheme.typography.titleLarge,
                    )
                },
                navigationIcon = {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.testTag("check_reminders_back"),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                            contentDescription = stringResource(R.string.cd_back),
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                    titleContentColor = MaterialTheme.colorScheme.onBackground,
                ),
            )
        },
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .navigationBarsPadding(),
            contentPadding = PaddingValues(
                start = DatewiseDimens.ScreenMargin,
                end = DatewiseDimens.ScreenMargin,
                top = 8.dp,
                bottom = 32.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item(key = "alarm_checklist_card") {
                DatewiseCard {
                    AlarmCheckRow(
                        title = "Notifications allowed",
                        subtitle = if (readiness.notificationsAllowed) {
                            "Ready"
                        } else {
                            "Allow notifications so reminders can appear"
                        },
                        isReady = readiness.notificationsAllowed,
                        actionLabel = "Allow",
                        onFix = {
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                            } else {
                                runCatching {
                                    context.startActivity(reminderScheduler.buildNotificationSettingsIntent())
                                }
                            }
                        },
                        tag = "check_alarm_notifications",
                    )
                    Spacer(modifier = Modifier.height(10.dp))

                    AlarmCheckRow(
                        title = "Alarms and reminders allowed",
                        subtitle = if (readiness.exactAlarmsAllowed) {
                            "Ready"
                        } else {
                            "Needed so alarms ring on the exact minute"
                        },
                        isReady = readiness.exactAlarmsAllowed,
                        actionLabel = "Allow",
                        onFix = {
                            runCatching {
                                context.startActivity(reminderScheduler.buildExactAlarmSettingsIntent())
                            }
                        },
                        tag = "check_alarm_exact",
                    )
                    Spacer(modifier = Modifier.height(10.dp))

                    AlarmCheckRow(
                        title = "Full screen alerts allowed",
                        subtitle = if (readiness.fullScreenAllowed) {
                            "Ready"
                        } else {
                            "Lets the alarm screen appear over your lock screen"
                        },
                        isReady = readiness.fullScreenAllowed,
                        actionLabel = "Allow",
                        onFix = {
                            runCatching {
                                context.startActivity(reminderScheduler.buildFullScreenIntentSettingsIntent())
                            }
                        },
                        tag = "check_alarm_fullscreen",
                    )
                    Spacer(modifier = Modifier.height(10.dp))

                    AlarmCheckRow(
                        title = "Keep Datewise awake",
                        subtitle = if (readiness.batteryUnrestricted) {
                            "Ready"
                        } else {
                            "Stops battery saving from delaying alarms"
                        },
                        isReady = readiness.batteryUnrestricted,
                        actionLabel = "Turn on",
                        onFix = {
                            runCatching {
                                context.startActivity(reminderScheduler.buildBatterySettingsIntent())
                            }
                        },
                        tag = "check_alarm_awake",
                    )
                    Spacer(modifier = Modifier.height(10.dp))

                    AlarmCheckRow(
                        title = "Alarm volume",
                        subtitle = if (!readiness.alarmVolumeZero) {
                            "Ready"
                        } else {
                            stringResource(R.string.check_alarm_volume_zero)
                        },
                        isReady = !readiness.alarmVolumeZero,
                        actionLabel = "Check again",
                        onFix = {
                            readiness = reminderScheduler.checkAlarmReadiness()
                        },
                        tag = "check_alarm_volume",
                    )
                }
            }

            // Plain note about Do Not Disturb
            item(key = "dnd_note_card") {
                DatewiseCard {
                    Row(
                        verticalAlignment = Alignment.Top,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.DoNotDisturbOn,
                            contentDescription = null,
                            tint = semantic.softText,
                            modifier = Modifier
                                .padding(top = 2.dp)
                                .size(20.dp),
                        )
                        Text(
                            text = stringResource(R.string.check_dnd_note),
                            style = MaterialTheme.typography.bodyMedium,
                            color = semantic.softText,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }

            if (readiness.allReady) {
                item(key = "everything_ready") {
                    DatewiseCard(
                        borderColor = semantic.free.copy(alpha = 0.5f),
                        containerColor = semantic.free.copy(alpha = 0.12f),
                        modifier = Modifier.testTag("check_reminders_ready_card"),
                    ) {
                        MeaningBadge(
                            label = stringResource(R.string.place_check_ready),
                            color = semantic.free,
                            icon = Icons.Outlined.CheckCircle,
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = "Datewise is ready to ring like an alarm on time.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
            }

            item(key = "test_alarm_card") {
                DatewiseCard {
                    Text(
                        text = stringResource(R.string.alarm_test_button),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "Rings the real alarm in 10 seconds so you can lock your phone and check it.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = semantic.softText,
                    )
                    Spacer(modifier = Modifier.height(14.dp))
                    DatewisePrimaryButton(
                        text = stringResource(R.string.alarm_test_button),
                        onClick = onTestAlarm,
                        modifier = Modifier.testTag("check_reminders_test_alarm_button"),
                    )
                }
            }
        }
    }
}

@Composable
private fun AlarmCheckRow(
    title: String,
    subtitle: String,
    isReady: Boolean,
    actionLabel: String,
    onFix: () -> Unit,
    tag: String,
) {
    val semantic = DatewiseThemeTokens.semantic
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .testTag(tag),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Icon(
            imageVector = if (isReady) Icons.Outlined.CheckCircle else Icons.Outlined.ErrorOutline,
            contentDescription = null,
            tint = if (isReady) semantic.free else semantic.headsUp,
            modifier = Modifier.size(22.dp),
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = if (!isReady && tag == "check_alarm_volume") semantic.headsUp else semantic.softText,
            )
        }
        if (!isReady) {
            TextButton(
                onClick = onFix,
                modifier = Modifier.heightIn(min = 48.dp),
            ) {
                Text(
                    text = actionLabel,
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
        }
    }
}
