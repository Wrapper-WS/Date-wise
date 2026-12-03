package com.example.ui.screens

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Alarm
import androidx.compose.material.icons.outlined.BatteryChargingFull
import androidx.compose.material.icons.outlined.CalendarToday
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Fullscreen
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.VolumeUp
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.text.style.TextAlign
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
import com.example.ui.theme.DatewiseMotion
import com.example.ui.theme.DatewiseThemeTokens

private enum class AlarmSetupItem {
    NOTIFICATIONS,
    EXACT_ALARMS,
    FULL_SCREEN,
    KEEP_AWAKE,
    ALARM_VOLUME,
}

@Composable
fun WelcomeSetupScreen(
    reminderScheduler: ReminderScheduler,
    onFinishSetup: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val semantic = DatewiseThemeTokens.semantic

    var showSetupStep by remember { mutableStateOf(false) }
    var readiness by remember { mutableStateOf(reminderScheduler.checkAlarmReadiness()) }
    var skippedItems by remember { mutableStateOf(setOf<AlarmSetupItem>()) }

    // Live-refresh permissions whenever the user returns from Android system settings
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                readiness = reminderScheduler.checkAlarmReadiness()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val notificationLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) {
        readiness = reminderScheduler.checkAlarmReadiness()
    }

    val missingItems = remember(readiness, skippedItems) {
        buildList {
            if (!readiness.notificationsAllowed && AlarmSetupItem.NOTIFICATIONS !in skippedItems) {
                add(AlarmSetupItem.NOTIFICATIONS)
            }
            if (!readiness.exactAlarmsAllowed && AlarmSetupItem.EXACT_ALARMS !in skippedItems) {
                add(AlarmSetupItem.EXACT_ALARMS)
            }
            if (!readiness.fullScreenAllowed && AlarmSetupItem.FULL_SCREEN !in skippedItems) {
                add(AlarmSetupItem.FULL_SCREEN)
            }
            if (!readiness.batteryUnrestricted && AlarmSetupItem.KEEP_AWAKE !in skippedItems) {
                add(AlarmSetupItem.KEEP_AWAKE)
            }
            if (readiness.alarmVolumeZero && AlarmSetupItem.ALARM_VOLUME !in skippedItems) {
                add(AlarmSetupItem.ALARM_VOLUME)
            }
        }
    }

    val currentMissing = missingItems.firstOrNull()

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets.systemBars,
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .padding(innerPadding)
                .padding(horizontal = DatewiseDimens.ScreenMargin, vertical = 20.dp),
            contentAlignment = Alignment.Center,
        ) {
            AnimatedContent(
                targetState = showSetupStep,
                transitionSpec = {
                    fadeIn(tween(DatewiseMotion.StandardMs)) togetherWith
                        fadeOut(tween(DatewiseMotion.FastMs))
                },
                label = "welcome_setup_transition",
            ) { onSetupStep ->
                if (!onSetupStep) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .widthIn(max = 520.dp)
                            .verticalScroll(rememberScrollState()),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(20.dp),
                    ) {
                        Surface(
                            modifier = Modifier.size(68.dp),
                            shape = RoundedCornerShape(DatewiseDimens.CardCorner),
                            color = MaterialTheme.colorScheme.primaryContainer,
                            border = BorderStroke(DatewiseDimens.CardBorderWidth, semantic.cardBorder),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Outlined.CalendarToday,
                                    contentDescription = stringResource(R.string.cd_app_mark),
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(30.dp),
                                )
                            }
                        }

                        Text(
                            text = stringResource(R.string.welcome_title),
                            style = MaterialTheme.typography.headlineMedium,
                            color = MaterialTheme.colorScheme.onBackground,
                            textAlign = TextAlign.Center,
                        )

                        Text(
                            text = stringResource(R.string.welcome_subtitle),
                            style = MaterialTheme.typography.bodyLarge,
                            color = semantic.softText,
                            textAlign = TextAlign.Center,
                        )

                        DatewiseCard {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                verticalAlignment = Alignment.Top,
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Shield,
                                    contentDescription = stringResource(R.string.cd_privacy_shield),
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier
                                        .padding(top = 2.dp)
                                        .size(22.dp),
                                )
                                Text(
                                    text = stringResource(R.string.privacy_note),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = semantic.softText,
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(8.dp))

                        DatewisePrimaryButton(
                            text = stringResource(R.string.welcome_cta),
                            onClick = {
                                readiness = reminderScheduler.checkAlarmReadiness()
                                if (readiness.allReady) {
                                    onFinishSetup()
                                } else {
                                    showSetupStep = true
                                }
                            },
                            modifier = Modifier.testTag("welcome_get_started_button"),
                        )
                    }
                } else {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .widthIn(max = 520.dp)
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.setup_alarm_title),
                            style = MaterialTheme.typography.headlineMedium,
                            color = MaterialTheme.colorScheme.onBackground,
                        )

                        Text(
                            text = "Set up these quick permissions so Datewise rings clearly even when your phone is locked.",
                            style = MaterialTheme.typography.bodyLarge,
                            color = semantic.softText,
                        )

                        if (currentMissing == null) {
                            DatewiseCard(
                                borderColor = semantic.free.copy(alpha = 0.5f),
                                containerColor = semantic.free.copy(alpha = 0.10f),
                            ) {
                                MeaningBadge(
                                    label = stringResource(R.string.place_check_ready),
                                    color = semantic.free,
                                    icon = Icons.Outlined.CheckCircle,
                                )
                                Spacer(modifier = Modifier.height(8.dp))
                                Text(
                                    text = "Your phone is set up so Datewise reminders ring like an alarm on time.",
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                            }
                        } else {
                            val remainingCount = missingItems.size
                            Text(
                                text = if (remainingCount == 1) {
                                    "1 step left"
                                } else {
                                    "$remainingCount steps left"
                                },
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary,
                            )

                            when (currentMissing) {
                                AlarmSetupItem.NOTIFICATIONS -> {
                                    SetupSingleStepCard(
                                        icon = Icons.Outlined.NotificationsActive,
                                        title = "Allow notifications",
                                        body = "Needed so Datewise can ring and show your reminders.",
                                        actionLabel = stringResource(R.string.setup_allow_notifications),
                                        actionTag = "setup_allow_notifications_button",
                                        onAction = {
                                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                                notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                            } else {
                                                runCatching {
                                                    context.startActivity(reminderScheduler.buildNotificationSettingsIntent())
                                                }
                                            }
                                        },
                                        onSkip = { skippedItems = skippedItems + AlarmSetupItem.NOTIFICATIONS },
                                    )
                                }

                                AlarmSetupItem.EXACT_ALARMS -> {
                                    SetupSingleStepCard(
                                        icon = Icons.Outlined.Alarm,
                                        title = "Allow alarms and reminders",
                                        body = "Lets Datewise wake your phone and ring on the exact minute.",
                                        actionLabel = "Allow alarms and reminders",
                                        actionTag = "setup_exact_alarms_button",
                                        onAction = {
                                            runCatching {
                                                context.startActivity(reminderScheduler.buildExactAlarmSettingsIntent())
                                            }
                                        },
                                        onSkip = { skippedItems = skippedItems + AlarmSetupItem.EXACT_ALARMS },
                                    )
                                }

                                AlarmSetupItem.FULL_SCREEN -> {
                                    SetupSingleStepCard(
                                        icon = Icons.Outlined.Fullscreen,
                                        title = "Allow full screen alerts",
                                        body = "Shows the full alarm screen over your lock screen so you can slide to dismiss or snooze.",
                                        actionLabel = "Allow full screen alerts",
                                        actionTag = "setup_fullscreen_button",
                                        onAction = {
                                            runCatching {
                                                context.startActivity(reminderScheduler.buildFullScreenIntentSettingsIntent())
                                            }
                                        },
                                        onSkip = { skippedItems = skippedItems + AlarmSetupItem.FULL_SCREEN },
                                    )
                                }

                                AlarmSetupItem.KEEP_AWAKE -> {
                                    SetupSingleStepCard(
                                        icon = Icons.Outlined.BatteryChargingFull,
                                        title = "Keep Datewise awake",
                                        body = stringResource(R.string.setup_phone_tip),
                                        actionLabel = "Open battery settings",
                                        actionTag = "setup_battery_settings_button",
                                        onAction = {
                                            runCatching {
                                                context.startActivity(reminderScheduler.buildBatterySettingsIntent())
                                            }
                                        },
                                        onSkip = { skippedItems = skippedItems + AlarmSetupItem.KEEP_AWAKE },
                                    )
                                }

                                AlarmSetupItem.ALARM_VOLUME -> {
                                    SetupSingleStepCard(
                                        icon = Icons.Outlined.VolumeUp,
                                        title = "Turn up alarm volume",
                                        body = stringResource(R.string.check_alarm_volume_zero),
                                        actionLabel = "Check again",
                                        actionTag = "setup_alarm_volume_button",
                                        onAction = {
                                            readiness = reminderScheduler.checkAlarmReadiness()
                                        },
                                        onSkip = { skippedItems = skippedItems + AlarmSetupItem.ALARM_VOLUME },
                                    )
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(8.dp))

                        DatewisePrimaryButton(
                            text = stringResource(R.string.setup_continue),
                            onClick = onFinishSetup,
                            modifier = Modifier.testTag("setup_continue_button"),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SetupSingleStepCard(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    body: String,
    actionLabel: String,
    actionTag: String,
    onAction: () -> Unit,
    onSkip: () -> Unit,
) {
    val semantic = DatewiseThemeTokens.semantic
    DatewiseCard {
        Row(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
            )
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = body,
            style = MaterialTheme.typography.bodyMedium,
            color = semantic.softText,
        )
        Spacer(modifier = Modifier.height(14.dp))
        OutlinedButton(
            onClick = onAction,
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 50.dp)
                .testTag(actionTag),
            shape = RoundedCornerShape(DatewiseDimens.ButtonCorner),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.65f)),
        ) {
            Text(
                text = actionLabel,
                style = MaterialTheme.typography.labelLarge,
                textAlign = TextAlign.Center,
            )
        }
        Spacer(modifier = Modifier.height(4.dp))
        TextButton(
            onClick = onSkip,
            modifier = Modifier
                .align(Alignment.End)
                .heightIn(min = 48.dp),
        ) {
            Text(
                text = "Skip for now",
                style = MaterialTheme.typography.labelMedium,
                color = semantic.softText,
            )
        }
    }
}
