package com.example.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.EventAvailable
import androidx.compose.material.icons.outlined.HourglassTop
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.local.EventEntity
import com.example.data.local.EventStatus
import com.example.data.local.WaitingItemEntity
import com.example.data.local.WaitingStatus
import com.example.domain.ClashDetector
import com.example.domain.ClashSeverity
import com.example.domain.DateTimeFormatting
import com.example.domain.ExternalBusySlot
import com.example.ui.components.DatewiseCard
import com.example.ui.components.EventListCard
import com.example.ui.components.LocationPausedBanner
import com.example.ui.components.MeaningBadge
import com.example.ui.theme.DatewiseDimens
import com.example.ui.theme.DatewiseThemeTokens
import com.example.ui.theme.TimeTextStyle
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

private data class AgendaSection(
    val title: String,
    val events: List<EventEntity>,
    val showDate: Boolean,
)

@Composable
fun HomeScreen(
    events: List<EventEntity>,
    waitingItems: List<WaitingItemEntity>,
    externalBusySlots: List<ExternalBusySlot>,
    tightGapMinutes: Int,
    onEventClick: (Long) -> Unit,
    onWaitingItemClick: (WaitingItemEntity) -> Unit,
    onManualEnterWaitingItem: (WaitingItemEntity) -> Unit,
    onDeleteWaitingItem: (Long) -> Unit,
    onOpenSearch: () -> Unit,
    onOpenFreeDayChecker: () -> Unit,
    showLocationPausedBanner: Boolean = false,
    onOpenCheckPlaceReminders: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val semantic = DatewiseThemeTokens.semantic
    val today = remember { LocalDate.now() }
    val now = remember { LocalDateTime.now() }

    val todayAvailability = remember(events, externalBusySlots, today) {
        ClashDetector.evaluateDay(today, events, externalBusySlots)
    }

    val nextUpEvent = remember(events, now) {
        events.filter { ev ->
            if (ev.eventStatus == EventStatus.NOT_GOING) return@filter false
            val date = DateTimeFormatting.parseLocalDate(ev.startDate) ?: return@filter false
            val time = DateTimeFormatting.parseLocalTime(ev.startTime) ?: LocalTime.of(23, 59)
            !LocalDateTime.of(date, time).isBefore(now)
        }.minByOrNull { ev ->
            val date = DateTimeFormatting.parseLocalDate(ev.startDate) ?: LocalDate.MAX
            val time = DateTimeFormatting.parseLocalTime(ev.startTime) ?: LocalTime.of(9, 0)
            LocalDateTime.of(date, time)
        }
    }

    val clashingEventIds = remember(events, externalBusySlots, tightGapMinutes) {
        events.filter { ev ->
            ev.eventStatus != EventStatus.NOT_GOING &&
                ClashDetector.evaluateCandidate(
                    title = ev.title,
                    startDateIso = ev.startDate,
                    startTimeRaw = ev.startTime,
                    endDateIso = ev.endDate,
                    endTimeRaw = ev.endTime,
                    allDay = ev.allDay,
                    existingEvents = events,
                    excludeEventId = ev.id,
                    tightGapMinutes = tightGapMinutes,
                    externalSlots = externalBusySlots,
                ).severity == ClashSeverity.CLASH
        }.map { it.id }.toSet()
    }

    val todayStatusLine = todayAvailability.headerStatusLine

    val hasTodayOrFutureEvents = remember(events, externalBusySlots, today) {
        ClashDetector.hasEventsTodayOrFuture(today, events, externalBusySlots)
    }

    val sections = remember(events, today) {
        val tomorrow = today.plusDays(1)
        val upcomingByDate = linkedMapOf<LocalDate, MutableList<EventEntity>>()
        val pastList = mutableListOf<EventEntity>()

        events.forEach { ev ->
            val d = DateTimeFormatting.parseLocalDate(ev.startDate)
            val end = DateTimeFormatting.parseLocalDate(ev.endDate)?.takeIf { d != null && !it.isBefore(d) } ?: d
            when {
                d == null -> upcomingByDate.getOrPut(LocalDate.MAX) { mutableListOf() }.add(ev)
                end != null && end.isBefore(today) -> pastList.add(ev)
                d.isBefore(today) -> upcomingByDate.getOrPut(today) { mutableListOf() }.add(ev)
                else -> upcomingByDate.getOrPut(d) { mutableListOf() }.add(ev)
            }
        }
        buildList {
            upcomingByDate.toSortedMap().forEach { (date, list) ->
                val heading = when (date) {
                    today -> "Today"
                    tomorrow -> "Tomorrow"
                    LocalDate.MAX -> "Date not set"
                    else -> DateTimeFormatting.formatDate(date)
                }
                add(AgendaSection(heading, list, showDate = false))
            }
            if (pastList.isNotEmpty()) {
                add(AgendaSection("Past", pastList.reversed(), showDate = true))
            }
        }
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = DatewiseDimens.ScreenMargin,
            end = DatewiseDimens.ScreenMargin,
            top = 12.dp,
            bottom = 24.dp,
        ),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        // Header row
        item(key = "home_header") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.app_name),
                        style = MaterialTheme.typography.headlineMedium,
                        color = MaterialTheme.colorScheme.onBackground,
                    )
                    Text(
                        text = "${DateTimeFormatting.formatDate(today)}  •  $todayStatusLine",
                        style = MaterialTheme.typography.labelMedium,
                        color = semantic.softText,
                    )
                }

                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    IconButton(
                        onClick = onOpenFreeDayChecker,
                        modifier = Modifier.testTag("home_free_day_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.EventAvailable,
                            contentDescription = stringResource(R.string.cd_check_free_day),
                            tint = MaterialTheme.colorScheme.onBackground,
                        )
                    }
                    IconButton(
                        onClick = onOpenSearch,
                        modifier = Modifier.testTag("home_search_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Search,
                            contentDescription = stringResource(R.string.cd_search),
                            tint = MaterialTheme.colorScheme.onBackground,
                        )
                    }
                }
            }
        }

        if (showLocationPausedBanner) {
            item(key = "home_location_paused") {
                LocationPausedBanner(onTurnOn = onOpenCheckPlaceReminders)
            }
        }

        // Today Summary Card
        item(key = "today_summary") {
            DatewiseCard(
                onClick = onOpenFreeDayChecker,
                modifier = Modifier.testTag("home_today_summary_card"),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "Today",
                        style = MaterialTheme.typography.labelMedium,
                        color = semantic.softText,
                    )
                    if (todayAvailability.isFree) {
                        MeaningBadge(
                            label = stringResource(R.string.day_status_free),
                            color = semantic.free,
                            icon = Icons.Outlined.CheckCircle,
                        )
                    } else {
                        MeaningBadge(
                            label = stringResource(R.string.day_status_busy),
                            color = semantic.busy,
                            icon = Icons.Outlined.Schedule,
                        )
                    }
                }
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = todayAvailability.summaryText,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
        }

        // Next Up Countdown Card
        if (nextUpEvent != null) {
            item(key = "next_up_card") {
                val date = DateTimeFormatting.parseLocalDate(nextUpEvent.startDate)
                val time = DateTimeFormatting.parseLocalTime(nextUpEvent.startTime)
                val countdown = if (date != null) {
                    DateTimeFormatting.formatCountdown(date, time, now)
                } else {
                    ""
                }
                DatewiseCard(
                    onClick = { onEventClick(nextUpEvent.id) },
                    borderColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.45f),
                    containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f),
                    modifier = Modifier.testTag("home_next_up_card"),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "Next up",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        Text(
                            text = countdown,
                            style = TimeTextStyle,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = nextUpEvent.title,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    val timeRange = DateTimeFormatting.formatTimeRange(
                        nextUpEvent.startTime,
                        nextUpEvent.endTime,
                        nextUpEvent.allDay,
                    )
                    Text(
                        text = "${DateTimeFormatting.formatDateIso(nextUpEvent.startDate)}  •  $timeRange",
                        style = MaterialTheme.typography.bodySmall,
                        color = semantic.softText,
                    )
                }
            }
        }

        // Offline Waiting / Ready Card
        if (waitingItems.isNotEmpty()) {
            item(key = "waiting_queue_card") {
                val readyItems = waitingItems.filter { it.waitingStatus == WaitingStatus.READY }
                val pendingCount = waitingItems.count { it.waitingStatus == WaitingStatus.WAITING }
                val headerText = if (readyItems.isNotEmpty()) {
                    if (readyItems.size == 1) {
                        stringResource(R.string.ready_notice_singular)
                    } else {
                        stringResource(R.string.ready_notice_plural, readyItems.size)
                    }
                } else {
                    if (pendingCount == 1) {
                        stringResource(R.string.waiting_card_singular)
                    } else {
                        stringResource(R.string.waiting_card_plural, pendingCount)
                    }
                }

                DatewiseCard(
                    borderColor = semantic.headsUp.copy(alpha = 0.5f),
                    containerColor = semantic.headsUp.copy(alpha = 0.08f),
                    modifier = Modifier.testTag("home_waiting_card"),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            imageVector = if (readyItems.isNotEmpty()) {
                                Icons.Outlined.HourglassTop
                            } else {
                                Icons.Outlined.CloudOff
                            },
                            contentDescription = null,
                            tint = semantic.headsUp,
                            modifier = Modifier.size(20.dp),
                        )
                        Text(
                            text = headerText,
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        waitingItems.forEach { item ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onWaitingItemClick(item) }
                                    .padding(vertical = 4.dp)
                                    .testTag("waiting_row_${item.id}"),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(
                                    modifier = Modifier
                                        .weight(1f)
                                        .padding(end = 8.dp),
                                ) {
                                    Text(
                                        text = if (item.waitingStatus == WaitingStatus.READY) {
                                            "Ready to check"
                                        } else {
                                            "Tap to try reading again"
                                        },
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurface,
                                    )
                                    Text(
                                        text = item.rawText?.take(48)
                                            ?: "Saved event flyer",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = semantic.softText,
                                    )
                                }
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    androidx.compose.material3.TextButton(
                                        onClick = { onWaitingItemClick(item) },
                                        modifier = Modifier.testTag("waiting_open_${item.id}"),
                                    ) {
                                        Text(
                                            text = if (item.waitingStatus == WaitingStatus.READY) {
                                                "Check"
                                            } else {
                                                "Read now"
                                            },
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.primary,
                                        )
                                    }
                                    if (item.waitingStatus != WaitingStatus.READY) {
                                        androidx.compose.material3.TextButton(
                                            onClick = { onManualEnterWaitingItem(item) },
                                            modifier = Modifier.testTag("waiting_manual_${item.id}"),
                                        ) {
                                            Text(
                                                text = "Type",
                                                style = MaterialTheme.typography.labelMedium,
                                                color = semantic.softText,
                                            )
                                        }
                                    }
                                    IconButton(
                                        onClick = { onDeleteWaitingItem(item.id) },
                                        modifier = Modifier.testTag("waiting_delete_${item.id}"),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Outlined.DeleteOutline,
                                            contentDescription = stringResource(R.string.cd_delete_event),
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

        // Empty state (only when there are no events today and none in the future)
        if (!hasTodayOrFutureEvents) {
            item(key = "home_empty") {
                DatewiseCard(
                    modifier = Modifier
                        .padding(top = 8.dp)
                        .testTag("home_empty_card"),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.EventAvailable,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(34.dp),
                        )
                        Text(
                            text = stringResource(R.string.empty_home),
                            style = MaterialTheme.typography.bodyLarge,
                            color = semantic.softText,
                        )
                    }
                }
            }
        }

        // Grouped Agenda
        sections.forEach { section ->
            item(key = "section_${section.title}") {
                Text(
                    text = section.title,
                    style = MaterialTheme.typography.labelMedium,
                    color = semantic.softText,
                    modifier = Modifier.padding(top = 6.dp, start = 2.dp),
                )
            }
            items(section.events, key = { it.id }) { event ->
                EventListCard(
                    event = event,
                    hasClash = event.id in clashingEventIds,
                    onClick = { onEventClick(event.id) },
                    showDate = section.showDate,
                )
            }
        }
    }
}
