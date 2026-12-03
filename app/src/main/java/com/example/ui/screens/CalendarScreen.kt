package com.example.ui.screens

import android.app.DatePickerDialog
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.EventAvailable
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.local.EventEntity
import com.example.data.local.EventStatus
import com.example.domain.ClashDetector
import com.example.domain.DateTimeFormatting
import com.example.domain.ExternalBusySlot
import com.example.ui.components.DatewiseCard
import com.example.ui.components.DatewisePrimaryButton
import com.example.ui.components.EventListCard
import com.example.ui.components.ExternalCalendarEventCard
import com.example.ui.components.MeaningBadge
import com.example.ui.theme.DatewiseDimens
import com.example.ui.theme.DatewiseThemeTokens
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CalendarScreen(
    events: List<EventEntity>,
    externalBusySlots: List<ExternalBusySlot>,
    onEventClick: (Long) -> Unit,
    onAddEventForDate: (LocalDate) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val semantic = DatewiseThemeTokens.semantic
    val today = remember { LocalDate.now() }
    val currentMonthNow = remember { YearMonth.from(today) }

    var currentMonth by remember { mutableStateOf(currentMonthNow) }
    var highlightFreeDays by remember { mutableStateOf(false) }
    var selectedDate by remember { mutableStateOf<LocalDate?>(null) }
    var checkedDate by remember { mutableStateOf<LocalDate?>(null) }

    val dayCells = remember(currentMonth) { buildMonthGrid(currentMonth) }

    val dayAvailabilityMap = remember(currentMonth, events, externalBusySlots) {
        dayCells.filterNotNull().associateWith { date ->
            ClashDetector.evaluateDay(date, events, externalBusySlots)
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .statusBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = DatewiseDimens.ScreenMargin, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        // Screen title + Free days toggle
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.nav_calendar),
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.onBackground,
            )

            FilterChip(
                selected = highlightFreeDays,
                onClick = { highlightFreeDays = !highlightFreeDays },
                label = {
                    Text(
                        text = stringResource(R.string.free_days_toggle),
                        style = MaterialTheme.typography.labelMedium,
                    )
                },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Outlined.CheckCircle,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                },
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = semantic.free.copy(alpha = 0.16f),
                    selectedLabelColor = semantic.free,
                    selectedLeadingIconColor = semantic.free,
                ),
                border = FilterChipDefaults.filterChipBorder(
                    enabled = true,
                    selected = highlightFreeDays,
                    borderColor = semantic.cardBorder,
                    selectedBorderColor = semantic.free.copy(alpha = 0.5f),
                ),
                modifier = Modifier.testTag("calendar_free_days_toggle"),
            )
        }

        // Instant "Is this day free?" quick date checker at top of Calendar
        DatewiseCard(
            onClick = {
                val seed = checkedDate ?: today
                DatePickerDialog(
                    context,
                    { _, y, mZero, d ->
                        val picked = LocalDate.of(y, mZero + 1, d)
                        checkedDate = picked
                        currentMonth = YearMonth.from(picked)
                    },
                    seed.year,
                    seed.monthValue - 1,
                    seed.dayOfMonth,
                ).show()
            },
            modifier = Modifier.testTag("calendar_is_day_free_box"),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.EventAvailable,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp),
                    )
                    Text(
                        text = stringResource(R.string.free_day_checker_title),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
                Text(
                    text = checkedDate?.let { DateTimeFormatting.formatShortDate(it) } ?: "Pick a date",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                )
            }

            checkedDate?.let { picked ->
                val availability = ClashDetector.evaluateDay(picked, events, externalBusySlots)
                val answer = ClashDetector.plainAvailabilityAnswer(picked, events, externalBusySlots)
                Spacer(modifier = Modifier.height(10.dp))
                when {
                    availability.hasClash -> MeaningBadge(
                        label = stringResource(R.string.day_status_clash),
                        color = semantic.clash,
                        icon = Icons.Outlined.ErrorOutline,
                    )
                    availability.isFree -> MeaningBadge(
                        label = stringResource(R.string.day_status_free),
                        color = semantic.free,
                        icon = Icons.Outlined.CheckCircle,
                    )
                    else -> MeaningBadge(
                        label = stringResource(R.string.day_status_busy),
                        color = semantic.busy,
                        icon = Icons.Outlined.Schedule,
                    )
                }
                Spacer(modifier = Modifier.height(6.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = answer,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(
                        onClick = { selectedDate = picked },
                        modifier = Modifier.testTag("calendar_checked_day_view"),
                    ) {
                        Text(
                            text = "Open",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
            }
        }

        // Swipeable Month Grid Card with Quick Today button
        var accumulatedDrag by remember { mutableFloatStateOf(0f) }
        DatewiseCard(
            modifier = Modifier
                .pointerInput(currentMonth) {
                    detectHorizontalDragGestures(
                        onDragStart = { accumulatedDrag = 0f },
                        onHorizontalDrag = { _, dragAmount -> accumulatedDrag += dragAmount },
                        onDragEnd = {
                            if (accumulatedDrag < -80f) {
                                currentMonth = currentMonth.plusMonths(1)
                            } else if (accumulatedDrag > 80f) {
                                currentMonth = currentMonth.minusMonths(1)
                            }
                            accumulatedDrag = 0f
                        },
                    )
                }
                .testTag("calendar_month_grid"),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(
                    onClick = { currentMonth = currentMonth.minusMonths(1) },
                    modifier = Modifier.testTag("calendar_prev_month"),
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Outlined.KeyboardArrowLeft,
                        contentDescription = stringResource(R.string.cd_prev_month),
                        tint = MaterialTheme.colorScheme.onSurface,
                    )
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = DateTimeFormatting.formatMonthYear(currentMonth.atDay(1)),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    if (currentMonth != currentMonthNow) {
                        OutlinedButton(
                            onClick = { currentMonth = currentMonthNow },
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp),
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)),
                            modifier = Modifier
                                .height(32.dp)
                                .testTag("calendar_today_button"),
                        ) {
                            Text(
                                text = "Today",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                    }
                }

                IconButton(
                    onClick = { currentMonth = currentMonth.plusMonths(1) },
                    modifier = Modifier.testTag("calendar_next_month"),
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Outlined.KeyboardArrowRight,
                        contentDescription = stringResource(R.string.cd_next_month),
                        tint = MaterialTheme.colorScheme.onSurface,
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            val dayHeaders = listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun")
            Row(modifier = Modifier.fillMaxWidth()) {
                dayHeaders.forEach { label ->
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelMedium,
                        color = semantic.softText,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.weight(1f),
                    )
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            dayCells.chunked(7).forEach { week ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 2.dp),
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    week.forEach { date ->
                        if (date == null) {
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .aspectRatio(1f),
                            )
                        } else {
                            val availability = dayAvailabilityMap[date]
                            val localDotColors = availability?.activeEvents
                                ?.filter { it.eventStatus != EventStatus.NOT_GOING }
                                ?.map { ev ->
                                    when (ev.eventStatus) {
                                        EventStatus.MAYBE -> semantic.headsUp
                                        else -> semantic.busy
                                    }
                                }
                                .orEmpty()
                            val externalDotColors = availability?.externalEvents
                                ?.map { semantic.busy }
                                .orEmpty()
                            val allDotColors = (localDotColors + externalDotColors).take(3)
                            val hasClash = availability?.hasClash == true
                            val isFree = availability?.isFree != false
                            val isToday = date == today

                            val cellBg = when {
                                highlightFreeDays && isFree -> semantic.free.copy(alpha = 0.16f)
                                isToday -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
                                else -> Color.Transparent
                            }

                            val borderModifier = when {
                                hasClash -> Modifier.border(1.5.dp, semantic.clash, RoundedCornerShape(12.dp))
                                highlightFreeDays && isFree -> Modifier.border(
                                    1.dp,
                                    semantic.free.copy(alpha = 0.45f),
                                    RoundedCornerShape(12.dp),
                                )
                                isToday -> Modifier.border(1.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(12.dp))
                                else -> Modifier
                            }

                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .aspectRatio(1f)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(cellBg)
                                    .then(borderModifier)
                                    .clickable { selectedDate = date }
                                    .testTag("calendar_day_$date"),
                                contentAlignment = Alignment.Center,
                            ) {
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.Center,
                                ) {
                                    Text(
                                        text = date.dayOfMonth.toString(),
                                        style = MaterialTheme.typography.bodySmall.copy(
                                            fontWeight = if (isToday || allDotColors.isNotEmpty()) {
                                                FontWeight.SemiBold
                                            } else {
                                                FontWeight.Normal
                                            },
                                        ),
                                        color = if (isToday) {
                                            MaterialTheme.colorScheme.primary
                                        } else {
                                            MaterialTheme.colorScheme.onSurface
                                        },
                                    )
                                    Spacer(modifier = Modifier.height(3.dp))
                                    // Up to 3 status dots: blue (#5B8DEF) for Going/Phone calendar, amber (#E0A23A) for Maybe
                                    Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                                        allDotColors.forEach { dotColor ->
                                            Box(
                                                modifier = Modifier
                                                    .size(5.dp)
                                                    .clip(CircleShape)
                                                    .background(dotColor),
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // Clear meaning legend (always colour + icon + word)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            MeaningBadge(
                label = stringResource(R.string.status_going),
                color = semantic.busy,
                icon = Icons.Outlined.Schedule,
            )
            MeaningBadge(
                label = stringResource(R.string.status_maybe),
                color = semantic.headsUp,
                icon = Icons.Outlined.Info,
            )
            MeaningBadge(
                label = stringResource(R.string.day_status_clash),
                color = semantic.clash,
                icon = Icons.Outlined.ErrorOutline,
            )
        }
    }

    // Day Bottom Sheet
    val tappedDate = selectedDate
    if (tappedDate != null) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        val availability = ClashDetector.evaluateDay(tappedDate, events, externalBusySlots)

        ModalBottomSheet(
            onDismissRequest = { selectedDate = null },
            sheetState = sheetState,
            shape = RoundedCornerShape(
                topStart = DatewiseDimens.SheetTopCorner,
                topEnd = DatewiseDimens.SheetTopCorner,
            ),
            containerColor = MaterialTheme.colorScheme.surface,
            dragHandle = { BottomSheetDefaults.DragHandle() },
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = DatewiseDimens.ScreenMargin)
                    .padding(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = DateTimeFormatting.formatDate(tappedDate),
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    when {
                        availability.hasClash -> MeaningBadge(
                            label = stringResource(R.string.day_status_clash),
                            color = semantic.clash,
                            icon = Icons.Outlined.ErrorOutline,
                        )
                        availability.isFree -> MeaningBadge(
                            label = stringResource(R.string.day_status_free),
                            color = semantic.free,
                            icon = Icons.Outlined.CheckCircle,
                        )
                        else -> MeaningBadge(
                            label = stringResource(R.string.day_status_busy),
                            color = semantic.busy,
                            icon = Icons.Outlined.Schedule,
                        )
                    }
                }

                Text(
                    text = availability.summaryText,
                    style = MaterialTheme.typography.bodyLarge,
                    color = semantic.softText,
                )

                if (availability.activeEvents.isNotEmpty() || availability.externalEvents.isNotEmpty()) {
                    LazyColumn(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        items(availability.activeEvents, key = { "local_${it.id}" }) { ev ->
                            EventListCard(
                                event = ev,
                                hasClash = availability.hasClash && ev.eventStatus != EventStatus.NOT_GOING,
                                onClick = {
                                    selectedDate = null
                                    onEventClick(ev.id)
                                },
                            )
                        }
                        itemsIndexed(
                            availability.externalEvents,
                            key = { idx, slot -> "ext_${idx}_${slot.startDate}_${slot.startTime}" },
                        ) { _, slot ->
                            ExternalCalendarEventCard(slot = slot)
                        }
                    }
                }

                Spacer(modifier = Modifier.height(4.dp))
                DatewisePrimaryButton(
                    text = "Add event for ${DateTimeFormatting.formatShortDate(tappedDate)}",
                    onClick = {
                        val dateToUse = tappedDate
                        selectedDate = null
                        onAddEventForDate(dateToUse)
                    },
                    modifier = Modifier.testTag("calendar_day_add_button"),
                )
            }
        }
    }
}

private fun buildMonthGrid(month: YearMonth): List<LocalDate?> {
    val firstDay = month.atDay(1)
    val leadingBlanks = (firstDay.dayOfWeek.value - DayOfWeek.MONDAY.value).mod(7)
    val totalDays = month.lengthOfMonth()
    val cells = mutableListOf<LocalDate?>()
    repeat(leadingBlanks) { cells.add(null) }
    for (day in 1..totalDays) {
        cells.add(month.atDay(day))
    }
    while (cells.size % 7 != 0) {
        cells.add(null)
    }
    return cells
}
