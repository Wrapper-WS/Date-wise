package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.CloudQueue
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.EventAvailable
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.R
import com.example.data.local.EventEntity
import com.example.data.local.EventStatus
import com.example.data.local.WaitingItemEntity
import com.example.data.local.WaitingKind
import com.example.data.local.WaitingStatus
import com.example.domain.ClashDetector
import com.example.domain.ClashSeverity
import com.example.domain.DateTimeFormatting
import com.example.domain.ExternalBusySlot
import com.example.ui.WaitingItemFailure
import com.example.ui.components.DatewiseCard
import com.example.ui.components.EventListCard
import com.example.ui.components.LocationPausedBanner
import com.example.ui.components.MeaningBadge
import com.example.ui.theme.DatewiseDimens
import com.example.ui.theme.DatewiseThemeTokens
import com.example.ui.theme.TimeTextStyle
import java.io.File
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
    onReadAllWaiting: () -> Unit = {},
    onManualEnterWaitingItem: (WaitingItemEntity) -> Unit,
    onDeleteWaitingItem: (Long) -> Unit,
    onOpenSearch: () -> Unit,
    onOpenFreeDayChecker: () -> Unit,
    showLocationPausedBanner: Boolean = false,
    onOpenCheckPlaceReminders: () -> Unit = {},
    cooldownSeconds: Int = 0,
    isReadingBusy: Boolean = false,
    isReadingAllWaiting: Boolean = false,
    activeReadingWaitingId: Long? = null,
    waitingItemFailures: Map<Long, WaitingItemFailure> = emptyMap(),
    modifier: Modifier = Modifier,
) {
    val semantic = DatewiseThemeTokens.semantic
    var tappedWaitingId by remember(isReadingBusy, cooldownSeconds) { mutableStateOf<Long?>(null) }
    var showAllWaiting by remember { mutableStateOf(false) }
    var pendingDeleteWaitingItem by remember { mutableStateOf<WaitingItemEntity?>(null) }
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
        modifier = modifier
            .fillMaxSize()
            .statusBarsPadding(),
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
                        text = DateTimeFormatting.formatDate(today),
                        style = MaterialTheme.typography.labelMedium,
                        color = semantic.softText,
                        modifier = Modifier.testTag("home_header_date"),
                    )
                    Text(
                        text = todayStatusLine,
                        style = MaterialTheme.typography.labelMedium,
                        color = semantic.softText,
                        modifier = Modifier.testTag("home_header_status"),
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
                val headerText = if (pendingCount > 0) {
                    if (pendingCount == 1) {
                        stringResource(R.string.waiting_card_singular)
                    } else {
                        stringResource(R.string.waiting_card_plural, pendingCount)
                    }
                } else {
                    if (readyItems.size == 1) {
                        stringResource(R.string.ready_notice_singular)
                    } else {
                        stringResource(R.string.ready_notice_plural, readyItems.size)
                    }
                }
                val visibleWaitingItems = if (showAllWaiting || waitingItems.size <= 3) {
                    waitingItems
                } else {
                    waitingItems.take(3)
                }
                val anyVisibleHasRateLimitSubtitle = visibleWaitingItems.any { item ->
                    waitingItemFailures[item.id]?.isRateLimited == true
                }
                val canReadAll = !isReadingBusy && !isReadingAllWaiting && cooldownSeconds <= 0

                DatewiseCard(
                    borderColor = semantic.headsUp.copy(alpha = 0.5f),
                    containerColor = semantic.headsUp.copy(alpha = 0.08f),
                    modifier = Modifier.testTag("home_waiting_card"),
                ) {
                    // 1. Card header: cloud icon + count on one line + "Read all" on the right
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.CloudQueue,
                            contentDescription = null,
                            tint = semantic.headsUp,
                            modifier = Modifier.size(20.dp),
                        )
                        Text(
                            text = headerText,
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        if (pendingCount > 0) {
                            TextButton(
                                onClick = onReadAllWaiting,
                                enabled = canReadAll,
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                                modifier = Modifier
                                    .heightIn(min = 44.dp)
                                    .testTag("waiting_read_all_button"),
                            ) {
                                Text(
                                    text = if (isReadingAllWaiting) {
                                        stringResource(R.string.waiting_reading_all)
                                    } else {
                                        stringResource(R.string.waiting_read_all)
                                    },
                                    style = MaterialTheme.typography.labelMedium,
                                    color = if (canReadAll) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        semantic.softText
                                    },
                                    maxLines = 1,
                                    softWrap = false,
                                )
                            }
                        }
                    }

                    if (cooldownSeconds > 0 && pendingCount > 0 && !anyVisibleHasRateLimitSubtitle) {
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = if (cooldownSeconds == 1) {
                                stringResource(R.string.waiting_error_rate_limit_countdown_one)
                            } else {
                                stringResource(R.string.waiting_error_rate_limit_countdown, cooldownSeconds)
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = semantic.headsUp,
                            modifier = Modifier.testTag("home_waiting_cooldown_message"),
                        )
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    // 2. Waiting items separated by thin horizontal lines
                    Column(modifier = Modifier.fillMaxWidth()) {
                        visibleWaitingItems.forEachIndexed { index, item ->
                            HorizontalDivider(
                                color = semantic.cardBorder,
                                thickness = 1.dp,
                            )
                            val isReady = item.waitingStatus == WaitingStatus.READY
                            val isThisReading = activeReadingWaitingId == item.id
                            val canReadNow = isReady || (!isReadingBusy && !isReadingAllWaiting && cooldownSeconds <= 0 && tappedWaitingId == null)
                            val itemFailure = waitingItemFailures[item.id]
                            val savedAtText = remember(item.createdAt, today) {
                                DateTimeFormatting.formatSavedAt(item.createdAt, today)
                            }
                            val itemTitle = remember(item.kind, item.rawText) {
                                if (item.waitingKind == WaitingKind.FLYER) {
                                    null
                                } else {
                                    DateTimeFormatting.flattenMessagePreview(item.rawText)
                                }
                            }

                            val subtitleText: String
                            val subtitleColor: androidx.compose.ui.graphics.Color
                            if (isThisReading) {
                                subtitleText = "$savedAtText · ${stringResource(R.string.waiting_status_reading)}"
                                subtitleColor = MaterialTheme.colorScheme.primary
                            } else if (itemFailure != null && !isReady) {
                                subtitleText = when {
                                    itemFailure.isRateLimited && !itemFailure.isZeroAllowance && cooldownSeconds > 0 -> {
                                        if (cooldownSeconds == 1) {
                                            stringResource(R.string.waiting_error_rate_limit_countdown_one)
                                        } else {
                                            stringResource(R.string.waiting_error_rate_limit_countdown, cooldownSeconds)
                                        }
                                    }
                                    else -> itemFailure.shortReason
                                }
                                subtitleColor = semantic.headsUp
                            } else {
                                val statusWord = if (isReady) {
                                    stringResource(R.string.waiting_status_ready)
                                } else {
                                    stringResource(R.string.waiting_status_waiting)
                                }
                                subtitleText = "$savedAtText · $statusWord"
                                subtitleColor = semantic.softText
                            }

                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(
                                        top = 12.dp,
                                        bottom = if (index == visibleWaitingItems.lastIndex && !(waitingItems.size > 3 && !showAllWaiting)) 2.dp else 12.dp,
                                    )
                                    .testTag("waiting_row_${item.id}"),
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                // 2a. Full-width top row: 56dp thumbnail/icon + title & subtitle
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                ) {
                                    if (item.waitingKind == WaitingKind.FLYER && !item.flyerPath.isNullOrBlank()) {
                                        Surface(
                                            shape = RoundedCornerShape(10.dp),
                                            color = MaterialTheme.colorScheme.surface,
                                            border = BorderStroke(1.dp, semantic.cardBorder),
                                            modifier = Modifier.size(56.dp),
                                        ) {
                                            AsyncImage(
                                                model = File(item.flyerPath),
                                                contentDescription = stringResource(R.string.cd_flyer_image),
                                                contentScale = ContentScale.Crop,
                                                modifier = Modifier.fillMaxSize(),
                                            )
                                        }
                                    } else {
                                        Surface(
                                            shape = CircleShape,
                                            color = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
                                            modifier = Modifier.size(56.dp),
                                        ) {
                                            Box(contentAlignment = Alignment.Center) {
                                                Icon(
                                                    imageVector = if (item.waitingKind == WaitingKind.FLYER) {
                                                        Icons.Outlined.Image
                                                    } else {
                                                        Icons.Outlined.ChatBubbleOutline
                                                    },
                                                    contentDescription = null,
                                                    tint = MaterialTheme.colorScheme.primary,
                                                    modifier = Modifier.size(24.dp),
                                                )
                                            }
                                        }
                                    }

                                    Column(
                                        modifier = Modifier.weight(1f),
                                        verticalArrangement = Arrangement.spacedBy(3.dp),
                                    ) {
                                        Text(
                                            text = itemTitle?.ifBlank { stringResource(R.string.waiting_event_flyer) }
                                                ?: stringResource(R.string.waiting_event_flyer),
                                            style = MaterialTheme.typography.titleSmall,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        Text(
                                            text = subtitleText,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = subtitleColor,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }

                                // 2b. Full-width row of three equal-height buttons (min 44dp)
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(IntrinsicSize.Max),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Button(
                                        onClick = {
                                            if (isReady) {
                                                onWaitingItemClick(item)
                                            } else if (canReadNow) {
                                                tappedWaitingId = item.id
                                                onWaitingItemClick(item)
                                            }
                                        },
                                        enabled = canReadNow,
                                        shape = RoundedCornerShape(10.dp),
                                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = MaterialTheme.colorScheme.primary,
                                            contentColor = MaterialTheme.colorScheme.onPrimary,
                                            disabledContainerColor = semantic.cardBorder,
                                            disabledContentColor = semantic.softText,
                                        ),
                                        modifier = Modifier
                                            .weight(1f)
                                            .fillMaxHeight()
                                            .heightIn(min = 44.dp)
                                            .testTag("waiting_open_${item.id}"),
                                    ) {
                                        Text(
                                            text = if (isReady) {
                                                stringResource(R.string.waiting_action_check)
                                            } else {
                                                stringResource(R.string.waiting_action_read_now)
                                            },
                                            style = MaterialTheme.typography.labelLarge,
                                            textAlign = TextAlign.Center,
                                            maxLines = 2,
                                        )
                                    }

                                    OutlinedButton(
                                        onClick = { onManualEnterWaitingItem(item) },
                                        shape = RoundedCornerShape(10.dp),
                                        border = BorderStroke(1.dp, semantic.cardBorder),
                                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                                        modifier = Modifier
                                            .weight(1f)
                                            .fillMaxHeight()
                                            .heightIn(min = 44.dp)
                                            .testTag("waiting_manual_${item.id}"),
                                    ) {
                                        Text(
                                            text = stringResource(R.string.waiting_action_type_it),
                                            style = MaterialTheme.typography.labelLarge,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            textAlign = TextAlign.Center,
                                            maxLines = 2,
                                        )
                                    }

                                    OutlinedButton(
                                        onClick = { pendingDeleteWaitingItem = item },
                                        shape = RoundedCornerShape(10.dp),
                                        border = BorderStroke(1.dp, semantic.cardBorder),
                                        contentPadding = PaddingValues(0.dp),
                                        modifier = Modifier
                                            .width(44.dp)
                                            .fillMaxHeight()
                                            .heightIn(min = 44.dp)
                                            .testTag("waiting_delete_${item.id}"),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Outlined.DeleteOutline,
                                            contentDescription = stringResource(R.string.action_delete),
                                            tint = semantic.softText,
                                            modifier = Modifier.size(20.dp),
                                        )
                                    }
                                }
                            }
                        }

                        if (waitingItems.size > 3 && !showAllWaiting) {
                            HorizontalDivider(
                                color = semantic.cardBorder,
                                thickness = 1.dp,
                            )
                            TextButton(
                                onClick = { showAllWaiting = true },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 44.dp)
                                    .testTag("waiting_show_all_button"),
                            ) {
                                Text(
                                    text = stringResource(R.string.waiting_show_all),
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.primary,
                                )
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

    val itemToRemove = pendingDeleteWaitingItem
    if (itemToRemove != null) {
        AlertDialog(
            onDismissRequest = { pendingDeleteWaitingItem = null },
            text = {
                Text(
                    text = stringResource(R.string.waiting_remove_confirm_title),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        pendingDeleteWaitingItem = null
                        onDeleteWaitingItem(itemToRemove.id)
                    },
                    modifier = Modifier.testTag("waiting_delete_confirm_button"),
                ) {
                    Text(
                        text = stringResource(R.string.waiting_action_remove),
                        style = MaterialTheme.typography.labelLarge,
                        color = semantic.clash,
                    )
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { pendingDeleteWaitingItem = null },
                    modifier = Modifier.testTag("waiting_delete_cancel_button"),
                ) {
                    Text(
                        text = stringResource(R.string.action_cancel),
                        style = MaterialTheme.typography.labelLarge,
                    )
                }
            },
        )
    }
}
