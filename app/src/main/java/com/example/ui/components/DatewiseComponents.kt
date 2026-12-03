package com.example.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.CalendarToday
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.LocationOff
import androidx.compose.material.icons.outlined.LocationOn
import androidx.compose.material.icons.outlined.Place
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import com.example.R
import com.example.data.local.EventEntity
import com.example.data.local.EventStatus
import com.example.data.local.PlaceReminderEntity
import com.example.data.local.PlaceStatus
import com.example.data.local.PlaceTrigger
import com.example.domain.ClashCheckResult
import com.example.domain.ClashSeverity
import com.example.domain.DateTimeFormatting
import com.example.domain.ExternalBusySlot
import com.example.ui.ReadingUiState
import com.example.ui.theme.DatewiseDimens
import com.example.ui.theme.DatewiseMotion
import com.example.ui.theme.DatewiseThemeTokens
import com.example.ui.theme.TimeTextStyle
import java.io.File

@Composable
fun DatewiseCard(
    modifier: Modifier = Modifier,
    borderColor: Color = DatewiseThemeTokens.semantic.cardBorder,
    containerColor: Color = MaterialTheme.colorScheme.surface,
    onClick: (() -> Unit)? = null,
    contentPadding: PaddingValues = PaddingValues(16.dp),
    content: @Composable ColumnScope.() -> Unit,
) {
    val shape = RoundedCornerShape(DatewiseDimens.CardCorner)
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .let { if (onClick != null) it.clip(shape).clickable(onClick = onClick) else it },
        shape = shape,
        color = containerColor,
        border = BorderStroke(DatewiseDimens.CardBorderWidth, borderColor),
        shadowElevation = 0.dp,
        tonalElevation = 0.dp,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(contentPadding),
            content = content,
        )
    }
}

@Composable
fun DatewisePrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    Button(
        onClick = onClick,
        enabled = enabled,
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = DatewiseDimens.ButtonHeight),
        shape = RoundedCornerShape(DatewiseDimens.ButtonCorner),
        colors = ButtonDefaults.buttonColors(
            containerColor = MaterialTheme.colorScheme.primary,
            contentColor = MaterialTheme.colorScheme.onPrimary,
            disabledContainerColor = DatewiseThemeTokens.semantic.cardBorder,
            disabledContentColor = DatewiseThemeTokens.semantic.softText,
        ),
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelLarge,
        )
    }
}

/**
 * Meaning pill — ALWAYS pairs colour with an icon and a clear word (never colour alone).
 */
@Composable
fun MeaningBadge(
    label: String,
    color: Color,
    icon: ImageVector,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(10.dp),
        color = color.copy(alpha = 0.14f),
        border = BorderStroke(1.dp, color.copy(alpha = 0.35f)),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = color,
                modifier = Modifier.size(15.dp),
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = color,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
fun PhoneCalendarChip(
    modifier: Modifier = Modifier,
) {
    val accent = DatewiseThemeTokens.semantic.busy
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(10.dp),
        color = accent.copy(alpha = 0.14f),
        border = BorderStroke(1.dp, accent.copy(alpha = 0.35f)),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            Icon(
                imageVector = Icons.Outlined.CalendarToday,
                contentDescription = null,
                tint = accent,
                modifier = Modifier.size(14.dp),
            )
            Text(
                text = stringResource(R.string.from_phone_calendar),
                style = MaterialTheme.typography.labelMedium,
                color = accent,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
fun EventListCard(
    event: EventEntity,
    hasClash: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    showDate: Boolean = false,
) {
    val semantic = DatewiseThemeTokens.semantic
    val isNotGoing = event.eventStatus == EventStatus.NOT_GOING
    val timeLabel = DateTimeFormatting.formatTimeRange(event.startTime, event.endTime, event.allDay)
    val borderColor = if (hasClash && !isNotGoing) semantic.clash.copy(alpha = 0.65f) else semantic.cardBorder

    DatewiseCard(
        modifier = modifier
            .alpha(if (isNotGoing) 0.56f else 1f)
            .testTag("event_card_${event.id}"),
        borderColor = borderColor,
        onClick = onClick,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Icon(
                    imageVector = Icons.Outlined.Schedule,
                    contentDescription = null,
                    tint = if (hasClash && !isNotGoing) semantic.clash else MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(16.dp),
                )
                Text(
                    text = if (showDate) {
                        "${DateTimeFormatting.formatDateIso(event.startDate)}  •  $timeLabel"
                    } else {
                        timeLabel
                    },
                    style = TimeTextStyle,
                    color = if (hasClash && !isNotGoing) semantic.clash else MaterialTheme.colorScheme.onSurface,
                )
            }

            if (hasClash && !isNotGoing) {
                MeaningBadge(
                    label = stringResource(R.string.day_status_clash),
                    color = semantic.clash,
                    icon = Icons.Outlined.ErrorOutline,
                )
            } else {
                val (statusLabel, statusColor, statusIcon) = when (event.eventStatus) {
                    EventStatus.GOING -> Triple(
                        stringResource(R.string.status_going),
                        semantic.free,
                        Icons.Outlined.CheckCircle,
                    )
                    EventStatus.MAYBE -> Triple(
                        stringResource(R.string.status_maybe),
                        semantic.headsUp,
                        Icons.Outlined.Info,
                    )
                    EventStatus.NOT_GOING -> Triple(
                        stringResource(R.string.status_not_going),
                        semantic.softText,
                        Icons.Outlined.Close,
                    )
                }
                MeaningBadge(label = statusLabel, color = statusColor, icon = statusIcon)
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        Text(
            text = event.title,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )

        if (event.placeSummary.isNotEmpty()) {
            Spacer(modifier = Modifier.height(6.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Icon(
                    imageVector = Icons.Outlined.Place,
                    contentDescription = null,
                    tint = semantic.softText,
                    modifier = Modifier.size(15.dp),
                )
                Text(
                    text = event.placeSummary,
                    style = MaterialTheme.typography.bodySmall,
                    color = semantic.softText,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
fun ExternalCalendarEventCard(
    slot: ExternalBusySlot,
    modifier: Modifier = Modifier,
) {
    val semantic = DatewiseThemeTokens.semantic
    val density = LocalDensity.current
    val textMeasurer = rememberTextMeasurer()
    val timeLabel = if (slot.allDay) {
        stringResource(R.string.all_day)
    } else {
        "${DateTimeFormatting.formatTime(slot.startTime)} - ${DateTimeFormatting.formatTime(slot.endTime)}"
    }

    DatewiseCard(
        modifier = modifier.testTag("external_calendar_event_card"),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
    ) {
        // 1. Small single-line "Phone calendar" chip at top, left aligned
        PhoneCalendarChip(
            modifier = Modifier.testTag("phone_calendar_chip"),
        )

        Spacer(modifier = Modifier.height(6.dp))

        // 2. Clock icon + time on one line that never wraps, even at largest font size
        BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
            val maxTimeWidthPx = with(density) { (maxWidth - 22.dp).toPx().coerceAtLeast(1f) }
            val fittedTimeStyle = remember(timeLabel, maxTimeWidthPx, density.fontScale) {
                val measuredPx = textMeasurer.measure(
                    text = timeLabel,
                    style = TimeTextStyle,
                    maxLines = 1,
                    softWrap = false,
                ).size.width.toFloat()
                if (measuredPx <= maxTimeWidthPx) {
                    TimeTextStyle
                } else {
                    val ratio = (maxTimeWidthPx / measuredPx).coerceIn(0.68f, 1f)
                    val scaledSp = (TimeTextStyle.fontSize.value * ratio).coerceAtLeast(10f)
                    TimeTextStyle.copy(
                        fontSize = scaledSp.sp,
                        lineHeight = (scaledSp * 1.35f).sp,
                    )
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Icon(
                    imageVector = Icons.Outlined.Schedule,
                    contentDescription = null,
                    tint = semantic.busy,
                    modifier = Modifier.size(16.dp),
                )
                Text(
                    text = timeLabel,
                    style = fittedTimeStyle,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
            }
        }

        Spacer(modifier = Modifier.height(4.dp))

        // 3. Event name (up to 2 lines)
        Text(
            text = slot.title,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/**
 * Place reminder card (Section 3): pin icon in a soft purple tinted circle (#9B7BEA),
 * place name, one-line note, and small chips for distance and trigger.
 */
@Composable
fun PlaceReminderCard(
    reminder: PlaceReminderEntity,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val semantic = DatewiseThemeTokens.semantic
    val isDoneOrPaused = reminder.placeStatus != PlaceStatus.WAITING
    val triggerText = when (reminder.placeTrigger) {
        PlaceTrigger.ARRIVE -> stringResource(R.string.place_trigger_arrive)
        PlaceTrigger.LEAVE -> stringResource(R.string.place_trigger_leave)
    }

    DatewiseCard(
        modifier = modifier
            .alpha(if (isDoneOrPaused) 0.72f else 1f)
            .testTag("place_card_${reminder.id}"),
        onClick = onClick,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Surface(
                shape = CircleShape,
                color = semantic.place.copy(alpha = 0.16f),
                modifier = Modifier.size(40.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Outlined.LocationOn,
                        contentDescription = stringResource(R.string.cd_place_pin),
                        tint = semantic.place,
                        modifier = Modifier.size(22.dp),
                    )
                }
            }
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = reminder.name,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .weight(1f)
                            .padding(end = 8.dp),
                    )
                    MeaningBadge(
                        label = stringResource(R.string.place_badge_label),
                        color = semantic.place,
                        icon = Icons.Outlined.LocationOn,
                    )
                }
                if (reminder.note.isNotBlank()) {
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = reminder.note,
                        style = MaterialTheme.typography.bodyMedium,
                        color = semantic.softText,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Spacer(modifier = Modifier.height(10.dp))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    SmallDetailChip(text = "${reminder.radiusMeters} m")
                    SmallDetailChip(text = triggerText)
                    if (reminder.placeStatus == PlaceStatus.PAUSED) {
                        SmallDetailChip(text = "Paused", accent = semantic.headsUp)
                    } else if (reminder.placeStatus == PlaceStatus.DONE) {
                        SmallDetailChip(text = "Done", accent = semantic.free)
                    }
                }
            }
        }
    }
}

@Composable
private fun SmallDetailChip(
    text: String,
    accent: Color = DatewiseThemeTokens.semantic.softText,
) {
    val semantic = DatewiseThemeTokens.semantic
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = accent.copy(alpha = 0.12f),
        border = BorderStroke(1.dp, semantic.cardBorder),
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelMedium,
            color = accent,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
        )
    }
}

/**
 * Calm banner shown on Home and Places tab when location or permission is off (Section 4.6).
 */
@Composable
fun LocationPausedBanner(
    onTurnOn: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val semantic = DatewiseThemeTokens.semantic
    DatewiseCard(
        modifier = modifier.testTag("location_paused_banner"),
        borderColor = semantic.headsUp.copy(alpha = 0.55f),
        containerColor = semantic.headsUp.copy(alpha = 0.10f),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(
                imageVector = Icons.Outlined.LocationOff,
                contentDescription = null,
                tint = semantic.headsUp,
                modifier = Modifier.size(20.dp),
            )
            Text(
                text = stringResource(R.string.place_paused_banner),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f),
            )
            TextButton(
                onClick = onTurnOn,
                modifier = Modifier.testTag("location_paused_turn_on"),
            ) {
                Text(
                    text = stringResource(R.string.place_fix_button),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ClashBannerCard(
    result: ClashCheckResult,
    onSaveAnyway: (() -> Unit)? = null,
    onChangeDate: (() -> Unit)? = null,
    onMarkNotGoing: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val semantic = DatewiseThemeTokens.semantic
    val (accent, badgeText, icon) = when (result.severity) {
        ClashSeverity.CLASH -> Triple(
            semantic.clash,
            stringResource(R.string.day_status_clash),
            Icons.Outlined.ErrorOutline,
        )
        ClashSeverity.TIGHT, ClashSeverity.SAME_DAY -> Triple(
            semantic.headsUp,
            stringResource(R.string.day_status_heads_up),
            Icons.Outlined.WarningAmber,
        )
        ClashSeverity.FREE -> Triple(
            semantic.free,
            stringResource(R.string.day_status_free),
            Icons.Outlined.CheckCircle,
        )
    }

    DatewiseCard(
        modifier = modifier.testTag("clash_banner_${result.severity.name.lowercase()}"),
        borderColor = accent.copy(alpha = 0.55f),
        containerColor = accent.copy(alpha = 0.10f),
    ) {
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            MeaningBadge(label = badgeText, color = accent, icon = icon)
            if (result.isFromPhoneCalendar) {
                PhoneCalendarChip()
            }
        }
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = result.message,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )

        if (result.isDuplicate) {
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = stringResource(R.string.duplicate_warning),
                style = MaterialTheme.typography.bodySmall,
                color = semantic.headsUp,
            )
        }

        if (result.severity != ClashSeverity.FREE && (onChangeDate != null || onMarkNotGoing != null || onSaveAnyway != null)) {
            Spacer(modifier = Modifier.height(12.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (onChangeDate != null) {
                    OutlinedButton(
                        onClick = onChangeDate,
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("clash_change_date_button"),
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, accent.copy(alpha = 0.5f)),
                        contentPadding = PaddingValues(horizontal = 8.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.clash_change_date),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                if (onMarkNotGoing != null) {
                    OutlinedButton(
                        onClick = onMarkNotGoing,
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("clash_not_going_button"),
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, semantic.cardBorder),
                        contentPadding = PaddingValues(horizontal = 8.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.clash_not_going),
                            style = MaterialTheme.typography.labelMedium,
                            color = semantic.softText,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
            if (onSaveAnyway != null) {
                Spacer(modifier = Modifier.height(6.dp))
                TextButton(
                    onClick = onSaveAnyway,
                    modifier = Modifier
                        .align(Alignment.End)
                        .testTag("clash_save_anyway_button"),
                ) {
                    Text(
                        text = stringResource(R.string.clash_save_anyway),
                        style = MaterialTheme.typography.labelMedium,
                        color = accent,
                    )
                }
            }
        }
    }
}

enum class MainTab { HOME, CALENDAR, PLACES, SETTINGS }

@Composable
fun DatewiseBottomBar(
    currentTab: MainTab,
    onSelectTab: (MainTab) -> Unit,
    onAddClick: () -> Unit,
    showPlacesTab: Boolean = true,
    modifier: Modifier = Modifier,
) {
    val semantic = DatewiseThemeTokens.semantic
    val addInteraction = remember { MutableInteractionSource() }
    val isAddPressed by addInteraction.collectIsPressedAsState()
    val addScale by animateFloatAsState(
        targetValue = if (isAddPressed) 0.92f else 1f,
        animationSpec = tween(durationMillis = DatewiseMotion.FastMs),
        label = "add_button_scale",
    )

    Surface(
        modifier = modifier.fillMaxWidth(),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(DatewiseDimens.CardBorderWidth, semantic.cardBorder),
        shadowElevation = 0.dp,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .windowInsetsPadding(WindowInsets.navigationBars)
                .padding(horizontal = 8.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceEvenly,
        ) {
            BottomNavTabItem(
                label = stringResource(R.string.nav_home),
                selected = currentTab == MainTab.HOME,
                selectedIcon = Icons.Rounded.Home,
                unselectedIcon = Icons.Outlined.Home,
                onClick = { onSelectTab(MainTab.HOME) },
                modifier = Modifier
                    .weight(1f)
                    .testTag("nav_home_tab"),
            )

            BottomNavTabItem(
                label = stringResource(R.string.nav_calendar),
                selected = currentTab == MainTab.CALENDAR,
                selectedIcon = Icons.Rounded.CalendarMonth,
                unselectedIcon = Icons.Outlined.CalendarMonth,
                onClick = { onSelectTab(MainTab.CALENDAR) },
                modifier = Modifier
                    .weight(1f)
                    .testTag("nav_calendar_tab"),
            )

            // Center large round Add button
            Box(
                modifier = Modifier.weight(1f),
                contentAlignment = Alignment.Center,
            ) {
                Surface(
                    onClick = onAddClick,
                    interactionSource = addInteraction,
                    modifier = Modifier
                        .size(54.dp)
                        .scale(addScale)
                        .testTag("center_add_button"),
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Outlined.Add,
                            contentDescription = stringResource(R.string.cd_add_event),
                            modifier = Modifier.size(28.dp),
                        )
                    }
                }
            }

            if (showPlacesTab) {
                BottomNavTabItem(
                    label = stringResource(R.string.nav_places),
                    selected = currentTab == MainTab.PLACES,
                    selectedIcon = Icons.Rounded.LocationOn,
                    unselectedIcon = Icons.Outlined.LocationOn,
                    onClick = { onSelectTab(MainTab.PLACES) },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("nav_places_tab"),
                )
            }

            BottomNavTabItem(
                label = stringResource(R.string.nav_settings),
                selected = currentTab == MainTab.SETTINGS,
                selectedIcon = Icons.Rounded.Settings,
                unselectedIcon = Icons.Outlined.Settings,
                onClick = { onSelectTab(MainTab.SETTINGS) },
                modifier = Modifier
                    .weight(1f)
                    .testTag("nav_settings_tab"),
            )
        }
    }
}

@Composable
private fun BottomNavTabItem(
    label: String,
    selected: Boolean,
    selectedIcon: ImageVector,
    unselectedIcon: ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val color = if (selected) {
        MaterialTheme.colorScheme.primary
    } else {
        DatewiseThemeTokens.semantic.softText
    }
    Column(
        modifier = modifier
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        Icon(
            imageVector = if (selected) selectedIcon else unselectedIcon,
            contentDescription = label,
            tint = color,
            modifier = Modifier.size(24.dp),
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = color,
            maxLines = 1,
        )
    }
}

@Composable
fun ZoomableFlyerDialog(
    flyerPath: String,
    onDismiss: () -> Unit,
) {
    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.94f))
                .pointerInput(Unit) {
                    detectTransformGestures { _, pan, zoom, _ ->
                        val nextScale = (scale * zoom).coerceIn(1f, 4f)
                        scale = nextScale
                        offset = if (nextScale > 1f) offset + pan else Offset.Zero
                    }
                },
        ) {
            AsyncImage(
                model = File(flyerPath),
                contentDescription = stringResource(R.string.cd_flyer_image),
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer(
                        scaleX = scale,
                        scaleY = scale,
                        translationX = offset.x,
                        translationY = offset.y,
                    ),
            )
            IconButton(
                onClick = onDismiss,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(16.dp)
                    .size(48.dp)
                    .background(Color.Black.copy(alpha = 0.5f), CircleShape)
                    .testTag("close_zoom_flyer_button"),
            ) {
                Icon(
                    imageVector = Icons.Outlined.Close,
                    contentDescription = stringResource(R.string.cd_close),
                    tint = Color.White,
                )
            }
        }
    }
}

@Composable
fun ReadingStatusOverlay(
    state: ReadingUiState,
    cooldownSeconds: Int = 0,
    isReadingBusy: Boolean = false,
    onRetry: (flyerPath: String?, messageText: String?, waitingItemId: Long?) -> Unit,
    onSetItUp: () -> Unit = {},
    onTypeYourself: () -> Unit,
    onKeepForLater: (flyerPath: String?, messageText: String?, waitingItemId: Long?) -> Unit,
    onDetailsCopied: () -> Unit = {},
    onDismiss: () -> Unit,
) {
    when (state) {
        ReadingUiState.Idle -> Unit
        is ReadingUiState.Loading -> {
            Dialog(onDismissRequest = {}) {
                DatewiseCard(
                    modifier = Modifier.testTag("reading_loading_dialog"),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        val flyerPath = state.flyerPath
                        if (!flyerPath.isNullOrBlank()) {
                            val accentColor = MaterialTheme.colorScheme.primary
                            val infiniteTransition = rememberInfiniteTransition(label = "flyer_scan_transition")
                            val scanProgress by infiniteTransition.animateFloat(
                                initialValue = 0.08f,
                                targetValue = 0.92f,
                                animationSpec = infiniteRepeatable(
                                    animation = tween(durationMillis = 1600, easing = LinearEasing),
                                    repeatMode = RepeatMode.Reverse,
                                ),
                                label = "flyer_scan_line",
                            )
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(220.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .testTag("reading_flyer_scan_preview"),
                            ) {
                                AsyncImage(
                                    model = File(flyerPath),
                                    contentDescription = stringResource(R.string.cd_flyer_image),
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize(),
                                )
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .background(Color.Black.copy(alpha = 0.22f)),
                                )
                                Canvas(modifier = Modifier.fillMaxSize()) {
                                    val y = size.height * scanProgress
                                    val bandHeight = 44.dp.toPx()
                                    val bandTop = (y - bandHeight / 2f).coerceIn(0f, size.height)
                                    drawRect(
                                        brush = Brush.verticalGradient(
                                            colors = listOf(
                                                Color.Transparent,
                                                accentColor.copy(alpha = 0.26f),
                                                Color.Transparent,
                                            ),
                                            startY = bandTop,
                                            endY = bandTop + bandHeight,
                                        ),
                                        topLeft = Offset(0f, bandTop),
                                        size = Size(size.width, bandHeight),
                                    )
                                    drawLine(
                                        color = accentColor,
                                        start = Offset(0f, y),
                                        end = Offset(size.width, y),
                                        strokeWidth = 2.5.dp.toPx(),
                                    )
                                }
                            }
                        } else {
                            CircularProgressIndicator(
                                color = MaterialTheme.colorScheme.primary,
                                strokeWidth = 3.dp,
                            )
                        }
                        Text(
                            text = state.label,
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
            }
        }
        is ReadingUiState.Error -> {
            val context = androidx.compose.ui.platform.LocalContext.current
            var copied by remember(state) { mutableStateOf(false) }
            var retryTapped by remember(state, isReadingBusy, cooldownSeconds) { mutableStateOf(false) }

            val liveMessage = when {
                state.isZeroAllowance -> stringResource(R.string.error_no_free_allowance)
                state.isRateLimited && cooldownSeconds > 0 -> {
                    if (cooldownSeconds == 1) {
                        stringResource(R.string.error_too_many_requests_countdown_one)
                    } else {
                        stringResource(R.string.error_too_many_requests_countdown, cooldownSeconds)
                    }
                }
                state.isRateLimited -> stringResource(R.string.error_too_many_requests)
                else -> state.message
            }
            val secondaryCooldownLine = if (state.isZeroAllowance && cooldownSeconds > 0) {
                if (cooldownSeconds == 1) {
                    stringResource(R.string.error_too_many_requests_countdown_one)
                } else {
                    stringResource(R.string.error_too_many_requests_countdown, cooldownSeconds)
                }
            } else {
                null
            }
            val retryEnabled = !retryTapped && !isReadingBusy && cooldownSeconds <= 0

            Dialog(onDismissRequest = onDismiss) {
                DatewiseCard {
                    Text(
                        text = liveMessage,
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.testTag("reading_error_message"),
                    )
                    if (secondaryCooldownLine != null) {
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = secondaryCooldownLine,
                            style = MaterialTheme.typography.bodySmall,
                            color = DatewiseThemeTokens.semantic.softText,
                        )
                    }
                    if (!state.diagnosticsText.isNullOrBlank()) {
                        Spacer(modifier = Modifier.height(4.dp))
                        TextButton(
                            onClick = {
                                val clipboard = context.getSystemService(android.content.Context.CLIPBOARD_SERVICE)
                                    as? android.content.ClipboardManager
                                clipboard?.setPrimaryClip(
                                    android.content.ClipData.newPlainText("Datewise details", state.diagnosticsText),
                                )
                                copied = true
                                onDetailsCopied()
                            },
                            contentPadding = PaddingValues(horizontal = 4.dp, vertical = 4.dp),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("reading_copy_details_button"),
                        ) {
                            Text(
                                text = if (copied) {
                                    stringResource(R.string.details_copied)
                                } else {
                                    stringResource(R.string.action_copy_details)
                                },
                                style = MaterialTheme.typography.labelMedium,
                                color = DatewiseThemeTokens.semantic.softText,
                            )
                        }
                    } else {
                        Spacer(modifier = Modifier.height(16.dp))
                    }
                    if (state.isKeyMissing) {
                        DatewisePrimaryButton(
                            text = stringResource(R.string.action_set_it_up),
                            onClick = {
                                onDismiss()
                                onSetItUp()
                            },
                            modifier = Modifier.testTag("reading_set_it_up_button"),
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                    } else if (state.retryFlyerPath != null || state.retryMessageText != null) {
                        DatewisePrimaryButton(
                            text = stringResource(R.string.action_try_again),
                            enabled = retryEnabled,
                            onClick = {
                                if (!retryTapped && !isReadingBusy && cooldownSeconds <= 0) {
                                    retryTapped = true
                                    onRetry(state.retryFlyerPath, state.retryMessageText, state.fromWaitingItemId)
                                }
                            },
                            modifier = Modifier.testTag("reading_retry_button"),
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                    }
                    OutlinedButton(
                        onClick = {
                            onDismiss()
                            onTypeYourself()
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = DatewiseDimens.ButtonHeight)
                            .testTag("reading_type_yourself_button"),
                        shape = RoundedCornerShape(DatewiseDimens.ButtonCorner),
                    ) {
                        Text(
                            text = stringResource(R.string.add_type_yourself),
                            style = MaterialTheme.typography.labelLarge,
                        )
                    }
                    if (!state.isKeyMissing && (state.retryFlyerPath != null || state.retryMessageText != null)) {
                        Spacer(modifier = Modifier.height(6.dp))
                        TextButton(
                            onClick = {
                                onKeepForLater(state.retryFlyerPath, state.retryMessageText, state.fromWaitingItemId)
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .testTag("reading_keep_later_button"),
                        ) {
                            Text(
                                text = stringResource(R.string.action_keep_for_later),
                                style = MaterialTheme.typography.labelLarge,
                                color = DatewiseThemeTokens.semantic.softText,
                            )
                        }
                    }
                }
            }
        }
    }
}
