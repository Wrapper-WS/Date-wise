package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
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
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Alarm
import androidx.compose.material.icons.outlined.BatteryChargingFull
import androidx.compose.material.icons.outlined.CalendarToday
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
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

@Composable
fun WelcomeSetupScreen(
    reminderScheduler: ReminderScheduler,
    onFinishSetup: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val semantic = DatewiseThemeTokens.semantic

    fun checkNotificationsGranted(): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS,
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }

    var showSetupStep by remember { mutableStateOf(false) }
    var notificationsGranted by remember { mutableStateOf(checkNotificationsGranted()) }
    var exactAlarmsGranted by remember { mutableStateOf(reminderScheduler.canScheduleExactAlarms()) }
    var batteryUnrestricted by remember { mutableStateOf(reminderScheduler.isIgnoringBatteryOptimizations()) }

    // Live-refresh permissions whenever the user returns from Android system settings
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                notificationsGranted = checkNotificationsGranted()
                exactAlarmsGranted = reminderScheduler.canScheduleExactAlarms()
                batteryUnrestricted = reminderScheduler.isIgnoringBatteryOptimizations()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val notificationLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        notificationsGranted = granted
    }

    val allPermissionsReady = notificationsGranted && exactAlarmsGranted && batteryUnrestricted

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets.safeDrawing,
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
                                if (allPermissionsReady) {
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
                            text = stringResource(R.string.setup_reminders_title),
                            style = MaterialTheme.typography.headlineMedium,
                            color = MaterialTheme.colorScheme.onBackground,
                        )

                        Text(
                            text = stringResource(R.string.awake_help),
                            style = MaterialTheme.typography.bodyLarge,
                            color = semantic.softText,
                        )

                        if (allPermissionsReady) {
                            DatewiseCard(
                                borderColor = semantic.free.copy(alpha = 0.5f),
                                containerColor = semantic.free.copy(alpha = 0.10f),
                            ) {
                                MeaningBadge(
                                    label = "Ready",
                                    color = semantic.free,
                                    icon = Icons.Outlined.CheckCircle,
                                )
                                Spacer(modifier = Modifier.height(8.dp))
                                Text(
                                    text = "Your phone is set up so reminders ring on time.",
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                            }
                        } else {
                            // 1. Notifications card (only shown while missing)
                            if (!notificationsGranted && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                DatewiseCard {
                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Icon(
                                            imageVector = Icons.Outlined.NotificationsActive,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary,
                                        )
                                        Text(
                                            text = stringResource(R.string.channel_event_reminders),
                                            style = MaterialTheme.typography.titleMedium,
                                            color = MaterialTheme.colorScheme.onSurface,
                                        )
                                    }
                                    Spacer(modifier = Modifier.height(6.dp))
                                    Text(
                                        text = "Allow Datewise to show reminders before each event.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = semantic.softText,
                                    )
                                    Spacer(modifier = Modifier.height(12.dp))
                                    OutlinedButton(
                                        onClick = {
                                            notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                        },
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(48.dp)
                                            .testTag("setup_allow_notifications_button"),
                                        shape = RoundedCornerShape(DatewiseDimens.ButtonCorner),
                                    ) {
                                        Text(
                                            text = stringResource(R.string.setup_allow_notifications),
                                            style = MaterialTheme.typography.labelLarge,
                                        )
                                    }
                                }
                            }

                            // 2. Exact alarms card (only shown while missing on Android 12+)
                            if (!exactAlarmsGranted) {
                                DatewiseCard {
                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Icon(
                                            imageVector = Icons.Outlined.Alarm,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary,
                                        )
                                        Text(
                                            text = "Ring on the exact minute",
                                            style = MaterialTheme.typography.titleMedium,
                                            color = MaterialTheme.colorScheme.onSurface,
                                        )
                                    }
                                    Spacer(modifier = Modifier.height(6.dp))
                                    Text(
                                        text = "Allow alarms and reminders so Datewise never rings late.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = semantic.softText,
                                    )
                                    Spacer(modifier = Modifier.height(12.dp))
                                    OutlinedButton(
                                        onClick = {
                                            runCatching {
                                                context.startActivity(reminderScheduler.buildExactAlarmSettingsIntent())
                                            }
                                        },
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(48.dp)
                                            .testTag("setup_exact_alarms_button"),
                                        shape = RoundedCornerShape(DatewiseDimens.ButtonCorner),
                                    ) {
                                        Text(
                                            text = "Allow exact reminders",
                                            style = MaterialTheme.typography.labelLarge,
                                        )
                                    }
                                }
                            }

                            // 3. Keep Datewise awake card (only shown while battery saver restricts app)
                            if (!batteryUnrestricted) {
                                DatewiseCard {
                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Icon(
                                            imageVector = Icons.Outlined.BatteryChargingFull,
                                            contentDescription = null,
                                            tint = semantic.headsUp,
                                        )
                                        Text(
                                            text = "Keep Datewise awake",
                                            style = MaterialTheme.typography.titleMedium,
                                            color = MaterialTheme.colorScheme.onSurface,
                                        )
                                    }
                                    Spacer(modifier = Modifier.height(8.dp))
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
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(48.dp)
                                            .testTag("setup_battery_settings_button"),
                                        shape = RoundedCornerShape(DatewiseDimens.ButtonCorner),
                                    ) {
                                        Text(
                                            text = "Open battery settings",
                                            style = MaterialTheme.typography.labelLarge,
                                        )
                                    }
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
