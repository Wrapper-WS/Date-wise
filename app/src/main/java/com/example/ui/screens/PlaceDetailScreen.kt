package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Event
import androidx.compose.material.icons.outlined.LocationOn
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.PauseCircleOutline
import androidx.compose.material.icons.outlined.PlayCircleOutline
import androidx.compose.material.icons.outlined.Radar
import androidx.compose.material.icons.outlined.Repeat
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.local.PlaceFrequency
import com.example.data.local.PlaceReminderEntity
import com.example.data.local.PlaceStatus
import com.example.data.local.PlaceTrigger
import com.example.domain.DateTimeFormatting
import com.example.places.PlaceRuleEvaluator
import com.example.ui.components.DatewiseCard
import com.example.ui.components.DatewisePrimaryButton
import com.example.ui.components.MeaningBadge
import com.example.ui.theme.DatewiseDimens
import com.example.ui.theme.DatewiseThemeTokens

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlaceDetailScreen(
    reminder: PlaceReminderEntity?,
    onBack: () -> Unit,
    onEdit: (PlaceReminderEntity) -> Unit,
    onTogglePause: (PlaceReminderEntity) -> Unit,
    onMarkDone: (PlaceReminderEntity) -> Unit,
    onOpenLinkedEvent: (Long) -> Unit,
    onDelete: (Long) -> Unit,
) {
    val semantic = DatewiseThemeTokens.semantic
    var showDeleteConfirm by remember { mutableStateOf(false) }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = stringResource(R.string.place_badge_label),
                        style = MaterialTheme.typography.titleLarge,
                    )
                },
                navigationIcon = {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.testTag("place_detail_back"),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                            contentDescription = stringResource(R.string.cd_back),
                        )
                    }
                },
                actions = {
                    if (reminder != null) {
                        IconButton(
                            onClick = { onEdit(reminder) },
                            modifier = Modifier.testTag("place_detail_edit"),
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Edit,
                                contentDescription = stringResource(R.string.cd_edit_event),
                            )
                        }
                        IconButton(
                            onClick = { showDeleteConfirm = true },
                            modifier = Modifier.testTag("place_detail_delete"),
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.DeleteOutline,
                                contentDescription = stringResource(R.string.cd_delete_event),
                                tint = semantic.clash,
                            )
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                    titleContentColor = MaterialTheme.colorScheme.onBackground,
                ),
            )
        },
    ) { innerPadding ->
        if (reminder == null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .navigationBarsPadding(),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "This place reminder has been removed.",
                    style = MaterialTheme.typography.bodyLarge,
                    color = semantic.softText,
                )
            }
            return@Scaffold
        }

        val triggerLabel = when (reminder.placeTrigger) {
            PlaceTrigger.ARRIVE -> stringResource(R.string.place_trigger_arrive)
            PlaceTrigger.LEAVE -> stringResource(R.string.place_trigger_leave)
        }
        val freqLabel = when (reminder.placeFrequency) {
            PlaceFrequency.JUST_ONCE -> stringResource(R.string.place_repeat_once)
            PlaceFrequency.EVERY_TIME -> stringResource(R.string.place_repeat_every)
            PlaceFrequency.ONCE_A_DAY -> stringResource(R.string.place_repeat_daily)
        }
        val distanceLabel = when (reminder.radiusMeters) {
            150 -> stringResource(R.string.place_distance_close)
            600 -> stringResource(R.string.place_distance_wide)
            else -> stringResource(R.string.place_distance_around)
        }
        val statusLabel = when (reminder.placeStatus) {
            PlaceStatus.WAITING -> "Waiting"
            PlaceStatus.PAUSED -> "Paused"
            PlaceStatus.DONE -> "Done"
        }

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
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item(key = "header") {
                DatewiseCard {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        MeaningBadge(
                            label = stringResource(R.string.place_badge_label),
                            color = semantic.place,
                            icon = Icons.Outlined.LocationOn,
                        )
                        Text(
                            text = statusLabel,
                            style = MaterialTheme.typography.labelLarge,
                            color = when (reminder.placeStatus) {
                                PlaceStatus.WAITING -> semantic.free
                                PlaceStatus.PAUSED -> semantic.headsUp
                                PlaceStatus.DONE -> semantic.softText
                            },
                        )
                    }
                    Spacer(modifier = Modifier.height(12.dp))
                    Text(
                        text = reminder.name,
                        style = MaterialTheme.typography.headlineMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    if (reminder.note.isNotBlank()) {
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = reminder.note,
                            style = MaterialTheme.typography.bodyLarge,
                            color = semantic.softText,
                        )
                    }
                }
            }

            item(key = "rules") {
                DatewiseCard {
                    PlaceDetailRow(icon = Icons.Outlined.NotificationsActive, label = "When", value = triggerLabel)
                    Spacer(modifier = Modifier.height(10.dp))
                    PlaceDetailRow(icon = Icons.Outlined.Radar, label = "Distance", value = distanceLabel)
                    Spacer(modifier = Modifier.height(10.dp))
                    PlaceDetailRow(icon = Icons.Outlined.Repeat, label = "How often", value = freqLabel)
                    Spacer(modifier = Modifier.height(10.dp))
                    PlaceDetailRow(
                        icon = Icons.Outlined.Schedule,
                        label = "Hours",
                        value = PlaceRuleEvaluator.formatAllowedSchedulePlain(reminder),
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    PlaceDetailRow(
                        icon = Icons.Outlined.NotificationsActive,
                        label = "Alert",
                        value = if (reminder.ringLikeAlarm) "Alarm" else "Normal notification",
                    )
                    if (reminder.lastRangAt != null) {
                        Spacer(modifier = Modifier.height(10.dp))
                        PlaceDetailRow(
                            icon = Icons.Outlined.CheckCircle,
                            label = "Last rang",
                            value = DateTimeFormatting.formatEpochDateTime(reminder.lastRangAt),
                        )
                    }
                }
            }

            val linkedEventId = reminder.linkedEventId
            if (linkedEventId != null) {
                item(key = "linked_event") {
                    DatewiseCard(
                        onClick = { onOpenLinkedEvent(linkedEventId) },
                        modifier = Modifier.testTag("place_detail_linked_event"),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Event,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Linked event",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                                Text(
                                    text = stringResource(R.string.place_notif_see_flyer),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                            }
                        }
                    }
                }
            }

            item(key = "actions") {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    DatewisePrimaryButton(
                        text = if (reminder.placeStatus == PlaceStatus.WAITING) "Pause" else stringResource(R.string.place_fix_button),
                        onClick = { onTogglePause(reminder) },
                        modifier = Modifier.testTag("place_detail_pause_toggle"),
                    )

                    if (reminder.placeStatus != PlaceStatus.DONE) {
                        OutlinedButton(
                            onClick = { onMarkDone(reminder) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("place_detail_mark_done"),
                            shape = RoundedCornerShape(DatewiseDimens.ButtonCorner),
                            border = BorderStroke(1.dp, semantic.cardBorder),
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.CheckCircle,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(modifier = Modifier.size(8.dp))
                            Text("Mark done", style = MaterialTheme.typography.labelLarge)
                        }
                    }

                    OutlinedButton(
                        onClick = { onEdit(reminder) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("place_detail_edit_button"),
                        shape = RoundedCornerShape(DatewiseDimens.ButtonCorner),
                        border = BorderStroke(1.dp, semantic.cardBorder),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Edit,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.size(8.dp))
                        Text("Edit", style = MaterialTheme.typography.labelLarge)
                    }
                }
            }
        }
    }

    if (showDeleteConfirm && reminder != null) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            title = {
                Text(
                    text = stringResource(R.string.place_delete_confirm),
                    style = MaterialTheme.typography.titleLarge,
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showDeleteConfirm = false
                        onDelete(reminder.id)
                        onBack()
                    },
                    modifier = Modifier.testTag("place_detail_delete_confirm"),
                ) {
                    Text(stringResource(R.string.action_delete), color = semantic.clash)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirm = false }) {
                    Text(stringResource(R.string.action_cancel))
                }
            },
        )
    }
}

@Composable
private fun PlaceDetailRow(
    icon: ImageVector,
    label: String,
    value: String,
) {
    val semantic = DatewiseThemeTokens.semantic
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = semantic.place,
            modifier = Modifier.size(18.dp),
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = semantic.softText,
            )
            Text(
                text = value,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
    }
}
