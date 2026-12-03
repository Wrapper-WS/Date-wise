package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.KeyboardArrowUp
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material.icons.outlined.ZoomIn
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusEvent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.R
import com.example.data.ai.ExtractedEventDraft
import com.example.data.local.EventStatus
import com.example.domain.ClashCheckResult
import com.example.domain.ClashSeverity
import com.example.domain.DateTimeFormatting
import com.example.ui.components.MeaningBadge
import com.example.ui.components.PhoneCalendarChip
import com.example.ui.theme.DatewiseDimens
import com.example.ui.theme.DatewiseThemeTokens
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File
import java.time.format.DateTimeFormatter
import java.util.Locale

internal enum class CheckFieldKey {
    NAME,
    DATE,
    START_TIME,
    END_TIME,
    PLACE,
    ADDRESS,
}

internal enum class AccordionSection {
    DETAILS,
    PLAN,
    EXTRA,
    REMINDERS,
}

internal data class EditableCheckEvent(
    val id: Int,
    val draft: ExtractedEventDraft,
    val status: EventStatus,
    val reminderDayBefore: Boolean,
    val reminderTwoHours: Boolean,
    val reminderThirtyMins: Boolean,
    val reminderMorningOf: Boolean,
    val customReminderEpochMillis: Long?,
    val ringLikeAlarm: Boolean = true,
    val clearedFields: Set<CheckFieldKey> = emptySet(),
    val clashDismissed: Boolean = false,
)

internal sealed interface CheckWarningItem {
    val eventId: Int
    val eventTitle: String

    data class Clash(
        override val eventId: Int,
        override val eventTitle: String,
        val clash: ClashCheckResult,
    ) : CheckWarningItem

    data class Unsure(
        override val eventId: Int,
        override val eventTitle: String,
        val field: CheckFieldKey,
        val plainLine: String,
    ) : CheckWarningItem
}

private val compactDayMonthFormatter: DateTimeFormatter =
    DateTimeFormatter.ofPattern("EEE d MMM", Locale.ENGLISH)

internal fun formatCompactDateTimeSummary(draft: ExtractedEventDraft): String {
    val date = DateTimeFormatting.parseLocalDate(draft.startDate)
        ?: return "Date needed"
    val datePart = date.format(compactDayMonthFormatter)
    return when {
        draft.allDay -> "$datePart, All day"
        draft.startTime.isNotBlank() -> {
            val formattedTime = DateTimeFormatting.formatTimeRaw(draft.startTime)
            if (formattedTime.isNotBlank()) "$datePart, $formattedTime" else datePart
        }
        else -> datePart
    }
}

internal fun computeUnsureFields(
    event: EditableCheckEvent,
    isManualOrEdit: Boolean,
): Map<CheckFieldKey, String> {
    if (isManualOrEdit) return emptyMap()
    val draft = event.draft
    val result = linkedMapOf<CheckFieldKey, String>()

    for (raw in draft.needsCheck) {
        val lower = raw.lowercase(Locale.ENGLISH)
        when {
            lower.contains("am/pm") || lower.contains("am or pm") ||
                lower.contains("meridiem") || lower.contains("morning or evening") -> {
                result.putIfAbsent(CheckFieldKey.START_TIME, "AM or PM was not given.")
            }
            lower.contains("end time") || lower.contains("finish time") || lower.contains("closing time") -> {
                result.putIfAbsent(CheckFieldKey.END_TIME, "End time was not given.")
            }
            lower.contains("time") || lower.contains("hour") || lower.contains("clock") -> {
                val hint = if (draft.startTime.isBlank()) {
                    "The time was not given."
                } else {
                    "AM or PM was not given."
                }
                result.putIfAbsent(CheckFieldKey.START_TIME, hint)
            }
            lower.contains("year") -> {
                result.putIfAbsent(CheckFieldKey.DATE, "The year was not given.")
            }
            lower.contains("date") || lower.contains("day") || lower.contains("month") ||
                lower.contains("week") || lower.contains("tomorrow") -> {
                val hint = if (draft.startDate.isBlank()) {
                    "The date was not given."
                } else {
                    "Please check the date."
                }
                result.putIfAbsent(CheckFieldKey.DATE, hint)
            }
            lower.contains("address") || lower.contains("street") -> {
                result.putIfAbsent(CheckFieldKey.ADDRESS, "The address was not clear.")
            }
            lower.contains("place") || lower.contains("venue") || lower.contains("location") -> {
                result.putIfAbsent(CheckFieldKey.PLACE, "The place was not clear.")
            }
            lower.contains("name") || lower.contains("title") -> {
                result.putIfAbsent(CheckFieldKey.NAME, "Please check the event name.")
            }
        }
    }

    if (draft.startDate.isBlank()) {
        result[CheckFieldKey.DATE] = "The date was not given."
    }
    if (!draft.allDay && draft.startTime.isBlank() && CheckFieldKey.START_TIME !in result) {
        result[CheckFieldKey.START_TIME] = "The time was not given."
    }
    if (draft.confidence.equals("low", ignoreCase = true) && result.isEmpty()) {
        result[CheckFieldKey.DATE] = "Please check the date."
    }

    for (cleared in event.clearedFields) {
        if (cleared == CheckFieldKey.DATE && draft.startDate.isBlank()) continue
        result.remove(cleared)
    }

    return result
}

internal fun formatPlainUnsureSummaryLine(
    eventTitle: String,
    hint: String,
): String {
    val cleanTitle = eventTitle.trim()
    val lowerHint = hint.replaceFirstChar { it.lowercase(Locale.ENGLISH) }
    if (cleanTitle.isBlank()) return hint
    val maxTitleChars = (56 - lowerHint.length).coerceAtLeast(16)
    val shortTitle = if (cleanTitle.length > maxTitleChars) {
        cleanTitle.take(maxTitleChars - 1).trimEnd() + "…"
    } else {
        cleanTitle
    }
    return "$shortTitle: $lowerHint"
}

@Composable
internal fun AmberDot(
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .size(8.dp)
            .clip(CircleShape)
            .background(DatewiseThemeTokens.semantic.headsUp),
    )
}

@Composable
internal fun CompactFieldLabel(
    label: String,
    showAmberDot: Boolean,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis,
        )
        if (showAmberDot) {
            AmberDot()
        }
    }
}

@Composable
internal fun UnsureFieldHint(
    hint: String?,
    modifier: Modifier = Modifier,
) {
    if (hint.isNullOrBlank()) return
    Text(
        text = hint,
        style = MaterialTheme.typography.bodySmall,
        color = DatewiseThemeTokens.semantic.headsUp,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier.padding(top = 4.dp),
    )
}

@Composable
internal fun SlimWarningStrip(
    count: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val semantic = DatewiseThemeTokens.semantic
    val label = if (count == 1) {
        stringResource(R.string.check_things_one)
    } else {
        stringResource(R.string.check_things_many, count)
    }
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 44.dp)
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .testTag("check_warning_strip"),
        shape = RoundedCornerShape(14.dp),
        color = semantic.headsUp.copy(alpha = 0.14f),
        border = BorderStroke(1.dp, semantic.headsUp.copy(alpha = 0.45f)),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(
                imageVector = Icons.Outlined.WarningAmber,
                contentDescription = null,
                tint = semantic.headsUp,
                modifier = Modifier.size(18.dp),
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Icon(
                imageVector = Icons.AutoMirrored.Outlined.KeyboardArrowRight,
                contentDescription = null,
                tint = semantic.headsUp,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

@Composable
internal fun SourceFlyerPill(
    flyerPath: String,
    onOpenFlyer: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val semantic = DatewiseThemeTokens.semantic
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .clip(RoundedCornerShape(26.dp))
            .clickable(onClick = onOpenFlyer)
            .testTag("check_flyer_pill"),
        shape = RoundedCornerShape(26.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, semantic.cardBorder),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            AsyncImage(
                model = File(flyerPath),
                contentDescription = stringResource(R.string.cd_flyer_image),
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(36.dp)
                    .clip(RoundedCornerShape(10.dp)),
            )
            Text(
                text = stringResource(R.string.check_flyer_label),
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Icon(
                imageVector = Icons.Outlined.ZoomIn,
                contentDescription = null,
                tint = semantic.softText,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

@Composable
internal fun OriginalMessagePill(
    message: String,
    modifier: Modifier = Modifier,
) {
    val semantic = DatewiseThemeTokens.semantic
    var expanded by remember(message) { mutableStateOf(false) }
    var showAll by remember(message) { mutableStateOf(false) }
    var hasOverflow by remember(message) { mutableStateOf(false) }
    val preview = remember(message) { DateTimeFormatting.flattenMessagePreview(message) }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .testTag("check_original_message_pill"),
        shape = RoundedCornerShape(if (expanded) 18.dp else 26.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, semantic.cardBorder),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .clickable { expanded = !expanded }
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = stringResource(R.string.check_original_message),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    softWrap = false,
                )
                if (!expanded) {
                    Text(
                        text = preview,
                        style = MaterialTheme.typography.bodySmall,
                        color = semantic.softText,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                } else {
                    Spacer(modifier = Modifier.weight(1f))
                }
                Icon(
                    imageVector = if (expanded) {
                        Icons.Outlined.KeyboardArrowUp
                    } else {
                        Icons.Outlined.KeyboardArrowDown
                    },
                    contentDescription = null,
                    tint = semantic.softText,
                    modifier = Modifier.size(20.dp),
                )
            }

            if (expanded) {
                HorizontalDivider(color = semantic.cardBorder)
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                ) {
                    Text(
                        text = message.trim(),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = if (showAll) Int.MAX_VALUE else 8,
                        overflow = TextOverflow.Ellipsis,
                        onTextLayout = { layoutResult ->
                            if (!showAll) {
                                hasOverflow = layoutResult.hasVisualOverflow
                            }
                        },
                    )
                    if (hasOverflow || showAll) {
                        Spacer(modifier = Modifier.height(6.dp))
                        TextButton(
                            onClick = { showAll = !showAll },
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                            modifier = Modifier
                                .heightIn(min = 44.dp)
                                .testTag("check_original_message_show_all"),
                        ) {
                            Text(
                                text = if (showAll) {
                                    stringResource(R.string.check_show_less)
                                } else {
                                    stringResource(R.string.check_show_all)
                                },
                                style = MaterialTheme.typography.labelLarge,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun AccordionPillSection(
    title: String,
    summary: String,
    expanded: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
    showAmberDot: Boolean = false,
    summaryColor: Color = DatewiseThemeTokens.semantic.softText,
    content: @Composable () -> Unit,
) {
    val semantic = DatewiseThemeTokens.semantic
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(if (expanded) 18.dp else 26.dp),
        color = MaterialTheme.colorScheme.background,
        border = BorderStroke(
            width = 1.dp,
            color = if (expanded) {
                MaterialTheme.colorScheme.primary.copy(alpha = 0.50f)
            } else {
                semantic.cardBorder
            },
        ),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .clickable(onClick = onToggle)
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        softWrap = false,
                    )
                    if (showAmberDot) {
                        AmberDot()
                    }
                }
                Text(
                    text = summary,
                    style = MaterialTheme.typography.bodySmall,
                    color = summaryColor,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.End,
                    modifier = Modifier
                        .weight(1f)
                        .padding(start = 10.dp, end = 6.dp),
                )
                Icon(
                    imageVector = if (expanded) {
                        Icons.Outlined.KeyboardArrowUp
                    } else {
                        Icons.Outlined.KeyboardArrowDown
                    },
                    contentDescription = null,
                    tint = semantic.softText,
                    modifier = Modifier.size(20.dp),
                )
            }

            if (expanded) {
                HorizontalDivider(color = semantic.cardBorder)
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 14.dp),
                ) {
                    content()
                }
            }
        }
    }
}

@Composable
internal fun PlanChoiceRow(
    selectedStatus: EventStatus,
    onSelect: (EventStatus) -> Unit,
    modifier: Modifier = Modifier,
) {
    val semantic = DatewiseThemeTokens.semantic
    val options = listOf(
        EventStatus.GOING to stringResource(R.string.status_going),
        EventStatus.MAYBE to stringResource(R.string.status_maybe),
        EventStatus.NOT_GOING to stringResource(R.string.status_not_going),
    )
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        options.forEach { (status, label) ->
            val selected = selectedStatus == status
            Surface(
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .clickable { onSelect(status) }
                    .testTag("check_status_${status.name.lowercase()}"),
                shape = RoundedCornerShape(14.dp),
                color = if (selected) {
                    MaterialTheme.colorScheme.primaryContainer
                } else {
                    MaterialTheme.colorScheme.surface
                },
                border = BorderStroke(
                    width = 1.dp,
                    color = if (selected) {
                        MaterialTheme.colorScheme.primary.copy(alpha = 0.65f)
                    } else {
                        semantic.cardBorder
                    },
                ),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 6.dp, vertical = 10.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    FittedSingleLineText(
                        text = label,
                        style = MaterialTheme.typography.labelLarge,
                        color = if (selected) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurface
                        },
                        textAlign = TextAlign.Center,
                    )
                }
            }
        }
    }
}

@Composable
internal fun FittedSingleLineText(
    text: String,
    style: TextStyle,
    color: Color,
    modifier: Modifier = Modifier,
    textAlign: TextAlign = TextAlign.Start,
) {
    val density = LocalDensity.current
    val textMeasurer = rememberTextMeasurer()
    BoxWithConstraints(modifier = modifier) {
        val maxWidthPx = with(density) { maxWidth.toPx().coerceAtLeast(1f) }
        val fittedStyle = remember(text, style, maxWidthPx, density.fontScale) {
            val measuredPx = textMeasurer.measure(
                text = text,
                style = style,
                maxLines = 1,
                softWrap = false,
            ).size.width.toFloat()
            if (measuredPx <= maxWidthPx) {
                style
            } else {
                val ratio = (maxWidthPx / measuredPx).coerceIn(0.66f, 1f)
                val scaledSp = (style.fontSize.value * ratio).coerceAtLeast(10f)
                style.copy(
                    fontSize = scaledSp.sp,
                    lineHeight = (scaledSp * 1.3f).sp,
                )
            }
        }
        Text(
            text = text,
            style = fittedStyle,
            color = color,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis,
            textAlign = textAlign,
        )
    }
}

@Composable
internal fun CheckReminderChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    tag: String,
) {
    val semantic = DatewiseThemeTokens.semantic
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                modifier = Modifier.padding(vertical = 4.dp),
            )
        },
        colors = FilterChipDefaults.filterChipColors(
            selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
            selectedLabelColor = MaterialTheme.colorScheme.primary,
        ),
        border = FilterChipDefaults.filterChipBorder(
            enabled = true,
            selected = selected,
            borderColor = semantic.cardBorder,
            selectedBorderColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.6f),
        ),
        modifier = Modifier
            .heightIn(min = 48.dp)
            .testTag(tag),
    )
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun CheckWarningsBottomSheet(
    items: List<CheckWarningItem>,
    showEventNames: Boolean,
    onDismiss: () -> Unit,
    onChangeDate: (Int) -> Unit,
    onMarkNotGoing: (Int) -> Unit,
    onSaveAnyway: (Int) -> Unit,
    onJumpToEvent: (Int) -> Unit,
) {
    val semantic = DatewiseThemeTokens.semantic
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val heading = if (items.size == 1) {
        stringResource(R.string.check_things_one)
    } else {
        stringResource(R.string.check_things_many, items.size)
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface,
        contentColor = MaterialTheme.colorScheme.onSurface,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = DatewiseDimens.ScreenMargin)
                .padding(bottom = 24.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = heading,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f),
                )
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.testTag("check_warnings_sheet_close"),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Close,
                        contentDescription = stringResource(R.string.cd_close),
                    )
                }
            }

            Spacer(modifier = Modifier.height(6.dp))

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
            ) {
                items.forEachIndexed { idx, item ->
                    if (idx > 0) {
                        HorizontalDivider(
                            color = semantic.cardBorder,
                            modifier = Modifier.padding(vertical = 12.dp),
                        )
                    }
                    when (item) {
                        is CheckWarningItem.Clash -> {
                            ClashWarningBlock(
                                item = item,
                                showEventName = showEventNames,
                                onChangeDate = { onChangeDate(item.eventId) },
                                onMarkNotGoing = { onMarkNotGoing(item.eventId) },
                                onSaveAnyway = { onSaveAnyway(item.eventId) },
                            )
                        }
                        is CheckWarningItem.Unsure -> {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 44.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable { onJumpToEvent(item.eventId) }
                                    .padding(vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                AmberDot()
                                Text(
                                    text = item.plainLine,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.weight(1f),
                                )
                                Icon(
                                    imageVector = Icons.AutoMirrored.Outlined.KeyboardArrowRight,
                                    contentDescription = null,
                                    tint = semantic.softText,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ClashWarningBlock(
    item: CheckWarningItem.Clash,
    showEventName: Boolean,
    onChangeDate: () -> Unit,
    onMarkNotGoing: () -> Unit,
    onSaveAnyway: () -> Unit,
) {
    val semantic = DatewiseThemeTokens.semantic
    val clash = item.clash
    val badgeColor = when (clash.severity) {
        ClashSeverity.CLASH -> semantic.clash
        ClashSeverity.TIGHT -> semantic.headsUp
        ClashSeverity.SAME_DAY -> semantic.busy
        ClashSeverity.FREE -> semantic.headsUp
    }
    val badgeLabel = when {
        clash.isDuplicate -> "Already saved"
        clash.severity == ClashSeverity.CLASH -> stringResource(R.string.day_status_clash)
        clash.severity == ClashSeverity.TIGHT -> stringResource(R.string.day_status_heads_up)
        else -> "Same day"
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
    ) {
        if (clash.isFromPhoneCalendar) {
            PhoneCalendarChip()
        } else {
            MeaningBadge(
                label = badgeLabel,
                color = badgeColor,
                icon = Icons.Outlined.WarningAmber,
            )
        }
        if (showEventName && item.eventTitle.isNotBlank()) {
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = item.eventTitle,
                style = MaterialTheme.typography.labelMedium,
                color = semantic.softText,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = clash.message,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Spacer(modifier = Modifier.height(10.dp))
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            OutlinedButton(
                onClick = onChangeDate,
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.65f)),
                colors = ButtonDefaults.outlinedButtonColors(
                    contentColor = MaterialTheme.colorScheme.primary,
                ),
                modifier = Modifier
                    .heightIn(min = 44.dp)
                    .testTag("warning_change_date_${item.eventId}"),
            ) {
                Text(
                    text = stringResource(R.string.clash_change_date),
                    style = MaterialTheme.typography.labelLarge,
                )
            }
            OutlinedButton(
                onClick = onMarkNotGoing,
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, semantic.cardBorder),
                colors = ButtonDefaults.outlinedButtonColors(
                    contentColor = MaterialTheme.colorScheme.onSurface,
                ),
                modifier = Modifier
                    .heightIn(min = 44.dp)
                    .testTag("warning_not_going_${item.eventId}"),
            ) {
                Text(
                    text = stringResource(R.string.clash_not_going),
                    style = MaterialTheme.typography.labelLarge,
                )
            }
            TextButton(
                onClick = onSaveAnyway,
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                modifier = Modifier
                    .heightIn(min = 44.dp)
                    .testTag("warning_save_anyway_${item.eventId}"),
            ) {
                Text(
                    text = stringResource(R.string.clash_save_anyway),
                    style = MaterialTheme.typography.labelLarge,
                    color = semantic.softText,
                )
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun FocusableFieldGroup(
    modifier: Modifier = Modifier,
    content: @Composable (focusModifier: Modifier) -> Unit,
) {
    val bringIntoViewRequester = remember { BringIntoViewRequester() }
    val scope = rememberCoroutineScope()
    Column(
        modifier = modifier
            .fillMaxWidth()
            .bringIntoViewRequester(bringIntoViewRequester),
    ) {
        content(
            Modifier.onFocusEvent { state ->
                if (state.isFocused) {
                    scope.launch {
                        delay(180L)
                        bringIntoViewRequester.bringIntoView()
                    }
                }
            },
        )
    }
}
