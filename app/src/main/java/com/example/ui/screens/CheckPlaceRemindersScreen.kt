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
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.LocationOn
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
import com.example.places.PlaceGeofenceEngine
import com.example.places.PlaceReadinessState
import com.example.reminders.ReminderScheduler
import com.example.ui.components.DatewiseCard
import com.example.ui.components.DatewisePrimaryButton
import com.example.ui.components.MeaningBadge
import com.example.ui.components.PlacePermissionFlowDialog
import com.example.ui.theme.DatewiseDimens
import com.example.ui.theme.DatewiseThemeTokens

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CheckPlaceRemindersScreen(
    readiness: PlaceReadinessState,
    placeEngine: PlaceGeofenceEngine,
    reminderScheduler: ReminderScheduler,
    onRefreshReadiness: () -> Unit,
    onCreateTestPlaceReminder: () -> Unit,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val semantic = DatewiseThemeTokens.semantic

    var showPermFlow by remember { mutableStateOf(false) }
    var testCreatedMessage by remember { mutableStateOf(false) }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                onRefreshReadiness()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val notifLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) {
        onRefreshReadiness()
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = stringResource(R.string.settings_place_check),
                        style = MaterialTheme.typography.titleLarge,
                    )
                },
                navigationIcon = {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.testTag("check_places_back"),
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
            if (!readiness.playServicesAvailable) {
                item(key = "no_google_services") {
                    DatewiseCard(
                        borderColor = semantic.headsUp.copy(alpha = 0.55f),
                        containerColor = semantic.headsUp.copy(alpha = 0.10f),
                    ) {
                        Text(
                            text = stringResource(R.string.place_no_google_services),
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
                return@LazyColumn
            }

            item(key = "checklist_card") {
                DatewiseCard {
                    CheckRequirementRow(
                        title = "Location is on",
                        subtitle = if (readiness.locationEnabled) "Ready" else "Switch your phone location on",
                        isReady = readiness.locationEnabled,
                        onFix = { runCatching { context.startActivity(placeEngine.buildLocationSettingsIntent()) } },
                        tag = "check_req_location_on",
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    CheckRequirementRow(
                        title = "Location allowed all the time",
                        subtitle = if (readiness.backgroundLocationGranted) "Ready" else "Needed so reminders ring when Datewise is closed",
                        isReady = readiness.backgroundLocationGranted,
                        onFix = { showPermFlow = true },
                        tag = "check_req_bg_location",
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    CheckRequirementRow(
                        title = "Notifications allowed",
                        subtitle = if (readiness.notificationsGranted) "Ready" else "Needed to ring and show alerts",
                        isReady = readiness.notificationsGranted,
                        onFix = {
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                            } else {
                                runCatching { context.startActivity(placeEngine.buildAppSettingsIntent()) }
                            }
                        },
                        tag = "check_req_notifications",
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    CheckRequirementRow(
                        title = "Keep Datewise awake",
                        subtitle = if (readiness.batteryUnrestricted) "Ready" else "Helps reminders ring reliably in the background",
                        isReady = readiness.batteryUnrestricted,
                        onFix = { runCatching { context.startActivity(reminderScheduler.buildBatterySettingsIntent()) } },
                        tag = "check_req_keep_awake",
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.LocationOn,
                            contentDescription = null,
                            tint = semantic.place,
                            modifier = Modifier.size(18.dp),
                        )
                        Text(
                            text = when (readiness.waitingCount) {
                                0 -> "No place reminders waiting right now"
                                1 -> "1 place reminder waiting"
                                else -> "${readiness.waitingCount} place reminders waiting"
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = semantic.softText,
                        )
                    }
                }
            }

            if (readiness.everythingReady) {
                item(key = "everything_ready") {
                    DatewiseCard(
                        borderColor = semantic.free.copy(alpha = 0.5f),
                        containerColor = semantic.free.copy(alpha = 0.12f),
                        modifier = Modifier.testTag("check_places_ready_card"),
                    ) {
                        MeaningBadge(
                            label = stringResource(R.string.place_check_ready),
                            color = semantic.free,
                            icon = Icons.Outlined.CheckCircle,
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = "Datewise is ready to ring when you arrive at or leave your saved places.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
            }

            item(key = "try_it_now_card") {
                DatewiseCard {
                    Text(
                        text = stringResource(R.string.place_try_it_now),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = if (testCreatedMessage) {
                            stringResource(R.string.place_try_it_help)
                        } else {
                            "Set a test place right where you are standing to confirm it rings when you leave and come back."
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (testCreatedMessage) semantic.place else semantic.softText,
                    )
                    Spacer(modifier = Modifier.height(14.dp))
                    DatewisePrimaryButton(
                        text = stringResource(R.string.place_try_it_now),
                        onClick = {
                            if (!readiness.allLocationReady) {
                                showPermFlow = true
                            } else {
                                onCreateTestPlaceReminder()
                                testCreatedMessage = true
                            }
                        },
                        modifier = Modifier.testTag("check_places_try_now_button"),
                    )
                }
            }
        }
    }

    if (showPermFlow) {
        PlacePermissionFlowDialog(
            placeEngine = placeEngine,
            reminderScheduler = reminderScheduler,
            onCompleted = {
                showPermFlow = false
                onRefreshReadiness()
            },
            onSaveAsPaused = {
                showPermFlow = false
                onRefreshReadiness()
            },
        )
    }
}

@Composable
private fun CheckRequirementRow(
    title: String,
    subtitle: String,
    isReady: Boolean,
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
                color = semantic.softText,
            )
        }
        if (!isReady) {
            TextButton(onClick = onFix) {
                Text(
                    text = stringResource(R.string.place_fix_button),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
        }
    }
}
