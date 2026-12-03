package com.example.ui.screens

import android.app.DatePickerDialog
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.CalendarToday
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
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
import java.time.temporal.TemporalAdjusters

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun FreeDayCheckerScreen(
    events: List<EventEntity>,
    externalBusySlots: List<ExternalBusySlot>,
    onBack: () -> Unit,
    onEventClick: (Long) -> Unit,
    onAddEventForDate: (LocalDate) -> Unit,
) {
    val context = LocalContext.current
    val semantic = DatewiseThemeTokens.semantic
    val today = remember { LocalDate.now() }
    var selectedDate by remember { mutableStateOf(today) }

    val quickDates = remember(today) {
        listOf(
            "Today" to today,
            "Tomorrow" to today.plusDays(1),
            "This Friday" to today.with(TemporalAdjusters.nextOrSame(DayOfWeek.FRIDAY)),
            "This Saturday" to today.with(TemporalAdjusters.nextOrSame(DayOfWeek.SATURDAY)),
            "This Sunday" to today.with(TemporalAdjusters.nextOrSame(DayOfWeek.SUNDAY)),
        ).distinctBy { it.second }
    }

    val availability = remember(selectedDate, events, externalBusySlots) {
        ClashDetector.evaluateDay(selectedDate, events, externalBusySlots)
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = stringResource(R.string.free_day_checker_title),
                        style = MaterialTheme.typography.titleLarge,
                    )
                },
                navigationIcon = {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.testTag("free_day_back"),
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
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item(key = "picker_card") {
                DatewiseCard {
                    OutlinedButton(
                        onClick = {
                            DatePickerDialog(
                                context,
                                { _, y, mZero, d -> selectedDate = LocalDate.of(y, mZero + 1, d) },
                                selectedDate.year,
                                selectedDate.monthValue - 1,
                                selectedDate.dayOfMonth,
                            ).show()
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(52.dp)
                            .testTag("free_day_pick_date_button"),
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, semantic.cardBorder),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.CalendarToday,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.size(8.dp))
                        Text(
                            text = DateTimeFormatting.formatDate(selectedDate),
                            style = MaterialTheme.typography.titleMedium,
                        )
                    }

                    Spacer(modifier = Modifier.height(12.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        quickDates.forEach { (label, date) ->
                            FilterChip(
                                selected = selectedDate == date,
                                onClick = { selectedDate = date },
                                label = { Text(label, style = MaterialTheme.typography.labelMedium) },
                            )
                        }
                    }
                }
            }

            item(key = "result_card") {
                val (badgeLabel, badgeColor, badgeIcon) = when {
                    availability.hasClash -> Triple(
                        stringResource(R.string.day_status_clash),
                        semantic.clash,
                        Icons.Outlined.ErrorOutline,
                    )
                    availability.isFree -> Triple(
                        stringResource(R.string.day_status_free),
                        semantic.free,
                        Icons.Outlined.CheckCircle,
                    )
                    else -> Triple(
                        stringResource(R.string.day_status_busy),
                        semantic.busy,
                        Icons.Outlined.Schedule,
                    )
                }

                val plainAnswer = remember(selectedDate, events, externalBusySlots) {
                    ClashDetector.plainAvailabilityAnswer(selectedDate, events, externalBusySlots)
                }

                DatewiseCard(
                    borderColor = badgeColor.copy(alpha = 0.5f),
                    containerColor = badgeColor.copy(alpha = 0.10f),
                    modifier = Modifier.testTag("free_day_result_card"),
                ) {
                    MeaningBadge(label = badgeLabel, color = badgeColor, icon = badgeIcon)
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = plainAnswer,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    if (!availability.isFree) {
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = availability.summaryText,
                            style = MaterialTheme.typography.bodyMedium,
                            color = semantic.softText,
                        )
                    }
                }
            }

            if (availability.activeEvents.isNotEmpty() || availability.externalEvents.isNotEmpty()) {
                item(key = "events_heading") {
                    Text(
                        text = "On ${DateTimeFormatting.formatShortDate(selectedDate)}",
                        style = MaterialTheme.typography.labelMedium,
                        color = semantic.softText,
                    )
                }
                items(availability.activeEvents, key = { "local_${it.id}" }) { ev ->
                    EventListCard(
                        event = ev,
                        hasClash = availability.hasClash && ev.eventStatus != EventStatus.NOT_GOING,
                        onClick = { onEventClick(ev.id) },
                    )
                }
                itemsIndexed(
                    availability.externalEvents,
                    key = { idx, slot -> "ext_${idx}_${slot.startDate}_${slot.startTime}" },
                ) { _, slot ->
                    ExternalCalendarEventCard(slot = slot)
                }
            }

            item(key = "add_for_day") {
                DatewisePrimaryButton(
                    text = "Add event for ${DateTimeFormatting.formatShortDate(selectedDate)}",
                    onClick = { onAddEventForDate(selectedDate) },
                    modifier = Modifier.testTag("free_day_add_button"),
                )
            }
        }
    }
}
