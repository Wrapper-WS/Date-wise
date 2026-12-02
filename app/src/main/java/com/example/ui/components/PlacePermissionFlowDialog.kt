package com.example.ui.components

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.BatteryChargingFull
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.LocationOn
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.R
import com.example.places.PlaceGeofenceEngine
import com.example.reminders.ReminderScheduler
import com.example.ui.theme.DatewiseDimens
import com.example.ui.theme.DatewiseThemeTokens

/**
 * Plain-word step-by-step permission flow shown only when the user first creates
 * or turns on a place reminder (Section 4.7).
 * Refusing at any step still lets the user save the reminder as Paused.
 */
@Composable
fun PlacePermissionFlowDialog(
    placeEngine: PlaceGeofenceEngine,
    reminderScheduler: ReminderScheduler,
    onCompleted: (grantedAllTheTime: Boolean) -> Unit,
    onSaveAsPaused: () -> Unit,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val semantic = DatewiseThemeTokens.semantic

    var hasForeground by remember { mutableStateOf(placeEngine.hasForegroundLocationPermission()) }
    var hasBackground by remember { mutableStateOf(placeEngine.hasBackgroundLocationPermission()) }
    var hasNotifications by remember { mutableStateOf(placeEngine.hasNotificationPermission()) }
    var triedBackgroundOnce by remember { mutableStateOf(false) }
    var currentStep by remember {
        mutableIntStateOf(
            when {
                !hasForeground -> 1
                !hasBackground -> 2
                !hasNotifications -> 3
                else -> 4
            },
        )
    }

    fun refreshAndAdvance() {
        hasForeground = placeEngine.hasForegroundLocationPermission()
        hasBackground = placeEngine.hasBackgroundLocationPermission()
        hasNotifications = placeEngine.hasNotificationPermission()
        if (hasForeground && hasBackground && hasNotifications) {
            onCompleted(true)
        } else if (!hasForeground) {
            currentStep = 1
        } else if (!hasBackground) {
            currentStep = 2
        } else {
            currentStep = 3
        }
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                val nowBg = placeEngine.hasBackgroundLocationPermission()
                val nowFg = placeEngine.hasForegroundLocationPermission()
                val nowNotif = placeEngine.hasNotificationPermission()
                hasForeground = nowFg
                hasBackground = nowBg
                hasNotifications = nowNotif
                if (nowFg && nowBg && nowNotif) {
                    onCompleted(true)
                } else if (nowFg && currentStep == 1) {
                    currentStep = if (!nowBg) 2 else 3
                } else if (nowBg && currentStep == 2) {
                    currentStep = if (!nowNotif) 3 else 4
                    if (nowNotif) onCompleted(true)
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val fgLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions(),
    ) {
        refreshAndAdvance()
    }

    val bgLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) {
        triedBackgroundOnce = true
        refreshAndAdvance()
    }

    val notifLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) {
        hasNotifications = placeEngine.hasNotificationPermission()
        onCompleted(placeEngine.hasBackgroundLocationPermission())
    }

    Dialog(onDismissRequest = onSaveAsPaused) {
        DatewiseCard(
            modifier = Modifier.testTag("place_permission_dialog"),
        ) {
            when (currentStep) {
                1 -> {
                    MeaningBadge(
                        label = stringResource(R.string.place_badge_label),
                        color = semantic.place,
                        icon = Icons.Outlined.LocationOn,
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    Text(
                        text = stringResource(R.string.place_perm_step1_title),
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = stringResource(R.string.place_perm_step1_body),
                        style = MaterialTheme.typography.bodyMedium,
                        color = semantic.softText,
                    )
                    Spacer(modifier = Modifier.height(18.dp))
                    DatewisePrimaryButton(
                        text = "Allow location",
                        onClick = {
                            fgLauncher.launch(
                                arrayOf(
                                    Manifest.permission.ACCESS_FINE_LOCATION,
                                    Manifest.permission.ACCESS_COARSE_LOCATION,
                                ),
                            )
                        },
                        modifier = Modifier.testTag("place_perm_step1_allow"),
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    TextButton(
                        onClick = onSaveAsPaused,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("place_perm_save_paused"),
                    ) {
                        Text("Not now (save paused)", color = semantic.softText)
                    }
                }

                2 -> {
                    MeaningBadge(
                        label = stringResource(R.string.place_badge_label),
                        color = semantic.place,
                        icon = Icons.Outlined.LocationOn,
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    Text(
                        text = stringResource(R.string.place_perm_step2_title),
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = stringResource(R.string.place_perm_step2_body),
                        style = MaterialTheme.typography.bodyMedium,
                        color = semantic.softText,
                    )
                    if (triedBackgroundOnce && !hasBackground) {
                        Spacer(modifier = Modifier.height(10.dp))
                        Text(
                            text = stringResource(R.string.place_perm_still_needed),
                            style = MaterialTheme.typography.bodySmall,
                            color = semantic.headsUp,
                        )
                    }
                    Spacer(modifier = Modifier.height(18.dp))
                    DatewisePrimaryButton(
                        text = "Open location setting",
                        onClick = {
                            triedBackgroundOnce = true
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                                runCatching { context.startActivity(placeEngine.buildAppSettingsIntent()) }
                            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                                bgLauncher.launch(Manifest.permission.ACCESS_BACKGROUND_LOCATION)
                            } else {
                                onCompleted(true)
                            }
                        },
                        modifier = Modifier.testTag("place_perm_step2_allow"),
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    TextButton(
                        onClick = onSaveAsPaused,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp),
                    ) {
                        Text("Not now (save paused)", color = semantic.softText)
                    }
                }

                else -> {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.CheckCircle,
                            contentDescription = null,
                            tint = semantic.free,
                            modifier = Modifier.size(22.dp),
                        )
                        Text(
                            text = "Location all the time is on",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = stringResource(R.string.awake_help),
                        style = MaterialTheme.typography.bodyMedium,
                        color = semantic.softText,
                    )
                    Spacer(modifier = Modifier.height(14.dp))
                    if (!hasNotifications && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        DatewisePrimaryButton(
                            text = stringResource(R.string.setup_allow_notifications),
                            onClick = { notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS) },
                            modifier = Modifier.testTag("place_perm_step3_notif"),
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                    }
                    if (!reminderScheduler.isIgnoringBatteryOptimizations()) {
                        OutlinedButton(
                            onClick = {
                                runCatching {
                                    context.startActivity(reminderScheduler.buildBatterySettingsIntent())
                                }
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp),
                            shape = RoundedCornerShape(DatewiseDimens.ButtonCorner),
                            border = BorderStroke(1.dp, semantic.cardBorder),
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.BatteryChargingFull,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(modifier = Modifier.size(8.dp))
                            Text(stringResource(R.string.setup_keep_awake))
                        }
                        Spacer(modifier = Modifier.height(10.dp))
                    }
                    DatewisePrimaryButton(
                        text = "Continue",
                        onClick = { onCompleted(placeEngine.hasBackgroundLocationPermission()) },
                        modifier = Modifier.testTag("place_perm_step3_done"),
                    )
                }
            }
        }
    }
}

/**
 * Plain-word "Remind me later" picker opened from a Place reminder notification action.
 */
@Composable
fun PlaceRemindLaterDialog(
    placeName: String,
    onInThirtyMinutes: () -> Unit,
    onInOneHour: () -> Unit,
    onWhenNextPass: () -> Unit,
    onDismiss: () -> Unit,
) {
    val semantic = DatewiseThemeTokens.semantic
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    imageVector = Icons.Outlined.Schedule,
                    contentDescription = null,
                    tint = semantic.place,
                )
                Text(
                    text = stringResource(R.string.place_notif_remind_later),
                    style = MaterialTheme.typography.titleLarge,
                )
            }
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = placeName,
                    style = MaterialTheme.typography.bodyMedium,
                    color = semantic.softText,
                )
                OutlinedButton(
                    onClick = onInThirtyMinutes,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("place_later_30m_btn"),
                    shape = RoundedCornerShape(12.dp),
                ) {
                    Text(stringResource(R.string.place_later_30m))
                }
                OutlinedButton(
                    onClick = onInOneHour,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("place_later_1h_btn"),
                    shape = RoundedCornerShape(12.dp),
                ) {
                    Text(stringResource(R.string.place_later_1h))
                }
                OutlinedButton(
                    onClick = onWhenNextPass,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("place_later_next_pass_btn"),
                    shape = RoundedCornerShape(12.dp),
                ) {
                    Text(stringResource(R.string.place_later_next_pass))
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_cancel))
            }
        },
    )
}
