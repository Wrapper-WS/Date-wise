package com.example.ui.screens

import android.Manifest
import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.CalendarToday
import androidx.compose.material.icons.outlined.Checkroom
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.LocationOn
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.Payments
import androidx.compose.material.icons.outlined.PersonOutline
import androidx.compose.material.icons.outlined.Phone
import androidx.compose.material.icons.outlined.Place
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.ZoomIn
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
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
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.R
import com.example.data.local.EventEntity
import com.example.data.local.EventSourceType
import com.example.data.local.EventStatus
import com.example.domain.ClashDetector
import com.example.domain.ClashSeverity
import com.example.domain.DateTimeFormatting
import com.example.domain.ExternalBusySlot
import com.example.domain.ScheduleExporter
import com.example.ui.components.ClashBannerCard
import com.example.ui.components.DatewiseCard
import com.example.ui.components.MeaningBadge
import com.example.ui.components.ZoomableFlyerDialog
import com.example.ui.theme.DatewiseDimens
import com.example.ui.theme.DatewiseThemeTokens
import com.example.ui.theme.TimeTextStyle
import java.io.File
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun EventDetailScreen(
    event: EventEntity?,
    allEvents: List<EventEntity>,
    externalBusySlots: List<ExternalBusySlot>,
    tightGapMinutes: Int,
    onBack: () -> Unit,
    onEdit: (EventEntity) -> Unit,
    onStatusChange: (EventEntity, EventStatus) -> Unit,
    onUpdateReminders: (
        event: EventEntity,
        dayBefore: Boolean,
        twoHours: Boolean,
        thirtyMins: Boolean,
        morningOf: Boolean,
        customEpochMillis: Long?,
        ringLikeAlarm: Boolean,
    ) -> Unit,
    onDelete: (EventEntity) -> Unit,
    showRemindNearPlace: Boolean = true,
    onRemindNearPlace: (EventEntity) -> Unit = {},
    addEventsToPhoneCalendar: Boolean = false,
    onAddToPhoneCalendar: (EventEntity) -> Unit = {},
) {
    val context = LocalContext.current
    val semantic = DatewiseThemeTokens.semantic
    var showZoomFlyer by remember { mutableStateOf(false) }
    var showDeleteConfirm by remember { mutableStateOf(false) }

    val writeCalendarLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions(),
    ) { results ->
        val granted = results[Manifest.permission.WRITE_CALENDAR] == true
        if (granted && event != null) {
            onAddToPhoneCalendar(event)
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = "Event",
                        style = MaterialTheme.typography.titleLarge,
                    )
                },
                navigationIcon = {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.testTag("event_detail_back"),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                            contentDescription = stringResource(R.string.cd_back),
                        )
                    }
                },
                actions = {
                    if (event != null) {
                        IconButton(
                            onClick = { onEdit(event) },
                            modifier = Modifier.testTag("event_detail_edit"),
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Edit,
                                contentDescription = stringResource(R.string.cd_edit_event),
                            )
                        }
                        IconButton(
                            onClick = {
                                val text = ScheduleExporter.formatSingleEvent(event)
                                val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                    type = "text/plain"
                                    putExtra(Intent.EXTRA_TEXT, text)
                                }
                                context.startActivity(Intent.createChooser(shareIntent, "Share event"))
                            },
                            modifier = Modifier.testTag("event_detail_share"),
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Share,
                                contentDescription = stringResource(R.string.cd_share_event),
                            )
                        }
                        IconButton(
                            onClick = { showDeleteConfirm = true },
                            modifier = Modifier.testTag("event_detail_delete"),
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
        if (event == null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .navigationBarsPadding(),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "This event is no longer on your schedule.",
                    style = MaterialTheme.typography.bodyLarge,
                    color = semantic.softText,
                )
            }
            return@Scaffold
        }

        val clashResult = remember(event, allEvents, externalBusySlots, tightGapMinutes) {
            if (event.eventStatus == EventStatus.NOT_GOING) {
                null
            } else {
                ClashDetector.evaluateCandidate(
                    title = event.title,
                    startDateIso = event.startDate,
                    startTimeRaw = event.startTime,
                    endDateIso = event.endDate,
                    endTimeRaw = event.endTime,
                    allDay = event.allDay,
                    existingEvents = allEvents,
                    excludeEventId = event.id,
                    tightGapMinutes = tightGapMinutes,
                    externalSlots = externalBusySlots,
                ).takeIf { it.severity != ClashSeverity.FREE }
            }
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
            // Zoomable flyer banner
            if (!event.flyerPath.isNullOrBlank()) {
                item(key = "flyer") {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(220.dp)
                            .clip(RoundedCornerShape(DatewiseDimens.CardCorner))
                            .clickable { showZoomFlyer = true }
                            .testTag("event_detail_flyer"),
                    ) {
                        AsyncImage(
                            model = File(event.flyerPath),
                            contentDescription = stringResource(R.string.cd_flyer_image),
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                        )
                        MeaningBadge(
                            label = "Tap to zoom",
                            color = MaterialTheme.colorScheme.onSurface,
                            icon = Icons.Outlined.ZoomIn,
                            modifier = Modifier
                                .align(Alignment.BottomEnd)
                                .padding(10.dp),
                        )
                    }
                }
            }

            // Title & date/time header card
            item(key = "header") {
                val isNotGoing = event.eventStatus == EventStatus.NOT_GOING
                val sourceLabel = when (event.eventSourceType) {
                    EventSourceType.FLYER -> "Added from a flyer"
                    EventSourceType.MESSAGE -> "Added from a message"
                    EventSourceType.MANUAL -> "Typed by you"
                }
                DatewiseCard(
                    modifier = Modifier.alpha(if (isNotGoing) 0.62f else 1f),
                ) {
                    Text(
                        text = sourceLabel,
                        style = MaterialTheme.typography.labelMedium,
                        color = semantic.softText,
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = event.title,
                        style = MaterialTheme.typography.headlineMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    DetailInfoRow(
                        icon = Icons.Outlined.CalendarToday,
                        label = DateTimeFormatting.formatDateIso(event.startDate),
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    DetailInfoRow(
                        icon = Icons.Outlined.Schedule,
                        label = DateTimeFormatting.formatTimeRange(
                            event.startTime,
                            event.endTime,
                            event.allDay,
                        ),
                        isTime = true,
                    )
                    if (event.organizer.isNotBlank()) {
                        Spacer(modifier = Modifier.height(8.dp))
                        DetailInfoRow(
                            icon = Icons.Outlined.PersonOutline,
                            label = event.organizer,
                        )
                    }
                    if (event.linkedCalendarEventId != null) {
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = stringResource(R.string.event_in_phone_calendar),
                            style = MaterialTheme.typography.bodySmall,
                            color = semantic.softText,
                            modifier = Modifier.testTag("event_detail_in_phone_calendar"),
                        )
                    } else if (addEventsToPhoneCalendar && event.eventStatus != EventStatus.NOT_GOING) {
                        Spacer(modifier = Modifier.height(4.dp))
                        TextButton(
                            onClick = {
                                val hasWrite = ContextCompat.checkSelfPermission(
                                    context,
                                    Manifest.permission.WRITE_CALENDAR,
                                ) == PackageManager.PERMISSION_GRANTED
                                if (hasWrite) {
                                    onAddToPhoneCalendar(event)
                                } else {
                                    writeCalendarLauncher.launch(
                                        arrayOf(
                                            Manifest.permission.READ_CALENDAR,
                                            Manifest.permission.WRITE_CALENDAR,
                                        ),
                                    )
                                }
                            },
                            contentPadding = PaddingValues(horizontal = 0.dp, vertical = 4.dp),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("event_detail_add_to_phone_calendar"),
                        ) {
                            Text(
                                text = stringResource(R.string.event_add_to_phone_calendar),
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                    }
                }
            }

            // Status Chips (Going / Maybe / Not going)
            item(key = "status_chips") {
                DatewiseCard {
                    Text(
                        text = "Your plan",
                        style = MaterialTheme.typography.labelMedium,
                        color = semantic.softText,
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        val options = listOf(
                            EventStatus.GOING to stringResource(R.string.status_going),
                            EventStatus.MAYBE to stringResource(R.string.status_maybe),
                            EventStatus.NOT_GOING to stringResource(R.string.status_not_going),
                        )
                        options.forEach { (status, label) ->
                            val selected = event.eventStatus == status
                            FilterChip(
                                selected = selected,
                                onClick = { onStatusChange(event, status) },
                                label = {
                                    Text(
                                        text = label,
                                        style = MaterialTheme.typography.labelMedium,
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
                                    .weight(1f)
                                    .testTag("status_chip_${status.name.lowercase()}"),
                            )
                        }
                    }
                }
            }

            // Clash Banner (only shown if Going or Maybe and clashing/tight/same-day)
            if (clashResult != null) {
                item(key = "clash") {
                    ClashBannerCard(
                        result = clashResult,
                        onMarkNotGoing = { onStatusChange(event, EventStatus.NOT_GOING) },
                    )
                }
            }

            // Place (tap for Maps), Dress Code, Cost, Contact (Call), Link (Open)
            if (
                event.placeSummary.isNotBlank() ||
                event.dressCode.isNotBlank() ||
                event.cost.isNotBlank() ||
                event.contact.isNotBlank() ||
                event.link.isNotBlank()
            ) {
                item(key = "details_actions") {
                    DatewiseCard {
                        if (event.placeSummary.isNotBlank()) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable {
                                        val mapUri = Uri.parse(
                                            "geo:0,0?q=${Uri.encode(event.placeSummary)}",
                                        )
                                        runCatching {
                                            context.startActivity(Intent(Intent.ACTION_VIEW, mapUri))
                                        }
                                    }
                                    .padding(vertical = 6.dp)
                                    .testTag("event_detail_maps_row"),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Place,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(20.dp),
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = event.placeSummary,
                                        style = MaterialTheme.typography.bodyLarge,
                                        color = MaterialTheme.colorScheme.onSurface,
                                    )
                                    Text(
                                        text = "Tap to open in Maps",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.primary,
                                    )
                                }
                            }
                            if (showRemindNearPlace) {
                                Spacer(modifier = Modifier.height(10.dp))
                                OutlinedButton(
                                    onClick = { onRemindNearPlace(event) },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(48.dp)
                                        .testTag("event_detail_remind_near_place"),
                                    shape = RoundedCornerShape(12.dp),
                                    border = BorderStroke(1.dp, semantic.place.copy(alpha = 0.55f)),
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.LocationOn,
                                        contentDescription = stringResource(R.string.cd_place_pin),
                                        tint = semantic.place,
                                        modifier = Modifier.size(18.dp),
                                    )
                                    Spacer(modifier = Modifier.size(8.dp))
                                    Text(
                                        text = stringResource(R.string.event_remind_near_place),
                                        style = MaterialTheme.typography.labelLarge,
                                        color = MaterialTheme.colorScheme.onSurface,
                                    )
                                }
                            }
                        }

                        if (event.dressCode.isNotBlank()) {
                            Spacer(modifier = Modifier.height(10.dp))
                            DetailInfoRow(icon = Icons.Outlined.Checkroom, label = "Dress code: ${event.dressCode}")
                        }
                        if (event.cost.isNotBlank()) {
                            Spacer(modifier = Modifier.height(10.dp))
                            DetailInfoRow(icon = Icons.Outlined.Payments, label = "Cost: ${event.cost}")
                        }

                        if (event.contact.isNotBlank() || event.link.isNotBlank()) {
                            Spacer(modifier = Modifier.height(12.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                if (event.contact.isNotBlank()) {
                                    OutlinedButton(
                                        onClick = {
                                            val dialUri = Uri.parse("tel:${Uri.encode(event.contact)}")
                                            runCatching {
                                                context.startActivity(Intent(Intent.ACTION_DIAL, dialUri))
                                            }
                                        },
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(48.dp)
                                            .testTag("event_detail_call_button"),
                                        shape = RoundedCornerShape(12.dp),
                                        border = BorderStroke(1.dp, semantic.cardBorder),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Outlined.Phone,
                                            contentDescription = null,
                                            modifier = Modifier.size(16.dp),
                                        )
                                        Spacer(modifier = Modifier.size(6.dp))
                                        Text("Call", style = MaterialTheme.typography.labelLarge)
                                    }
                                }
                                if (event.link.isNotBlank()) {
                                    OutlinedButton(
                                        onClick = {
                                            val normalized = if (
                                                event.link.startsWith("http://") ||
                                                event.link.startsWith("https://")
                                            ) {
                                                event.link
                                            } else {
                                                "https://${event.link}"
                                            }
                                            runCatching {
                                                context.startActivity(
                                                    Intent(Intent.ACTION_VIEW, Uri.parse(normalized)),
                                                )
                                            }
                                        },
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(48.dp)
                                            .testTag("event_detail_link_button"),
                                        shape = RoundedCornerShape(12.dp),
                                        border = BorderStroke(1.dp, semantic.cardBorder),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Outlined.Link,
                                            contentDescription = null,
                                            modifier = Modifier.size(16.dp),
                                        )
                                        Spacer(modifier = Modifier.size(6.dp))
                                        Text("Open link", style = MaterialTheme.typography.labelLarge)
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Interactive Reminders card
            item(key = "reminders_summary") {
                DatewiseCard {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.NotificationsActive,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp),
                        )
                        Text(
                            text = "Reminders",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                    if (event.eventStatus == EventStatus.NOT_GOING) {
                        Text(
                            text = "Paused while marked Not going.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = semantic.softText,
                        )
                    } else {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            FilterChip(
                                selected = event.reminderDayBefore,
                                onClick = {
                                    onUpdateReminders(
                                        event,
                                        !event.reminderDayBefore,
                                        event.reminderTwoHours,
                                        event.reminderThirtyMins,
                                        event.reminderMorningOf,
                                        event.customReminderEpochMillis,
                                        event.ringLikeAlarm,
                                    )
                                },
                                label = {
                                    Text(
                                        text = stringResource(R.string.reminder_day_before),
                                        style = MaterialTheme.typography.labelMedium,
                                    )
                                },
                                modifier = Modifier.testTag("detail_rem_day_before"),
                            )
                            if (!event.allDay) {
                                FilterChip(
                                    selected = event.reminderTwoHours,
                                    onClick = {
                                        onUpdateReminders(
                                            event,
                                            event.reminderDayBefore,
                                            !event.reminderTwoHours,
                                            event.reminderThirtyMins,
                                            event.reminderMorningOf,
                                            event.customReminderEpochMillis,
                                            event.ringLikeAlarm,
                                        )
                                    },
                                    label = {
                                        Text(
                                            text = stringResource(R.string.reminder_two_hours),
                                            style = MaterialTheme.typography.labelMedium,
                                        )
                                    },
                                    modifier = Modifier.testTag("detail_rem_two_hours"),
                                )
                                FilterChip(
                                    selected = event.reminderThirtyMins,
                                    onClick = {
                                        onUpdateReminders(
                                            event,
                                            event.reminderDayBefore,
                                            event.reminderTwoHours,
                                            !event.reminderThirtyMins,
                                            event.reminderMorningOf,
                                            event.customReminderEpochMillis,
                                            event.ringLikeAlarm,
                                        )
                                    },
                                    label = {
                                        Text(
                                            text = stringResource(R.string.reminder_thirty_mins),
                                            style = MaterialTheme.typography.labelMedium,
                                        )
                                    },
                                    modifier = Modifier.testTag("detail_rem_thirty_mins"),
                                )
                            }
                            FilterChip(
                                selected = event.reminderMorningOf,
                                onClick = {
                                    onUpdateReminders(
                                        event,
                                        event.reminderDayBefore,
                                        event.reminderTwoHours,
                                        event.reminderThirtyMins,
                                        !event.reminderMorningOf,
                                        event.customReminderEpochMillis,
                                        event.ringLikeAlarm,
                                    )
                                },
                                label = {
                                    Text(
                                        text = stringResource(R.string.reminder_morning_of),
                                        style = MaterialTheme.typography.labelMedium,
                                    )
                                },
                                modifier = Modifier.testTag("detail_rem_morning_of"),
                            )
                            FilterChip(
                                selected = event.customReminderEpochMillis != null,
                                onClick = {
                                    if (event.customReminderEpochMillis != null) {
                                        onUpdateReminders(
                                            event,
                                            event.reminderDayBefore,
                                            event.reminderTwoHours,
                                            event.reminderThirtyMins,
                                            event.reminderMorningOf,
                                            null,
                                            event.ringLikeAlarm,
                                        )
                                    } else {
                                        val seed = DateTimeFormatting.parseLocalDate(event.startDate)
                                            ?: LocalDate.now()
                                        DatePickerDialog(
                                            context,
                                            { _, year, monthZero, day ->
                                                TimePickerDialog(
                                                    context,
                                                    { _, hour, minute ->
                                                        val dt = LocalDateTime.of(year, monthZero + 1, day, hour, minute)
                                                        val millis = dt.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
                                                        onUpdateReminders(
                                                            event,
                                                            event.reminderDayBefore,
                                                            event.reminderTwoHours,
                                                            event.reminderThirtyMins,
                                                            event.reminderMorningOf,
                                                            millis,
                                                            event.ringLikeAlarm,
                                                        )
                                                    },
                                                    9,
                                                    0,
                                                    false,
                                                ).show()
                                            },
                                            seed.year,
                                            seed.monthValue - 1,
                                            seed.dayOfMonth,
                                        ).show()
                                    }
                                },
                                label = {
                                    Text(
                                        text = event.customReminderEpochMillis?.let {
                                            "Custom: ${DateTimeFormatting.formatEpochDateTime(it)}"
                                        } ?: stringResource(R.string.reminder_custom),
                                        style = MaterialTheme.typography.labelMedium,
                                    )
                                },
                                modifier = Modifier.testTag("detail_rem_custom"),
                            )
                        }
                        Spacer(modifier = Modifier.height(12.dp))
                        HorizontalDivider(color = semantic.cardBorder)
                        Spacer(modifier = Modifier.height(8.dp))
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .padding(end = 10.dp),
                            ) {
                                Text(
                                    text = stringResource(R.string.alarm_ring_like_alarm),
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                                Text(
                                    text = stringResource(R.string.alarm_ring_like_alarm_sub),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = semantic.softText,
                                )
                            }
                            Switch(
                                checked = event.ringLikeAlarm,
                                onCheckedChange = { enabled ->
                                    onUpdateReminders(
                                        event,
                                        event.reminderDayBefore,
                                        event.reminderTwoHours,
                                        event.reminderThirtyMins,
                                        event.reminderMorningOf,
                                        event.customReminderEpochMillis,
                                        enabled,
                                    )
                                },
                                modifier = Modifier.testTag("detail_ring_like_alarm_switch"),
                            )
                        }
                    }
                }
            }

            // Notes card
            if (event.notes.isNotBlank()) {
                item(key = "notes") {
                    DatewiseCard {
                        Text(
                            text = "Notes",
                            style = MaterialTheme.typography.labelMedium,
                            color = semantic.softText,
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = event.notes,
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
            }
        }

        if (showZoomFlyer && !event.flyerPath.isNullOrBlank()) {
            ZoomableFlyerDialog(
                flyerPath = event.flyerPath,
                onDismiss = { showZoomFlyer = false },
            )
        }

        if (showDeleteConfirm) {
            AlertDialog(
                onDismissRequest = { showDeleteConfirm = false },
                title = {
                    Text(
                        text = stringResource(R.string.delete_confirm_title),
                        style = MaterialTheme.typography.titleLarge,
                    )
                },
                confirmButton = {
                    TextButton(
                        onClick = {
                            showDeleteConfirm = false
                            onDelete(event)
                            onBack()
                        },
                        modifier = Modifier.testTag("delete_confirm_button"),
                    ) {
                        Text(
                            text = stringResource(R.string.action_delete),
                            color = semantic.clash,
                        )
                    }
                },
                dismissButton = {
                    TextButton(onClick = { showDeleteConfirm = false }) {
                        Text(text = stringResource(R.string.action_cancel))
                    }
                },
            )
        }
    }
}

@Composable
private fun DetailInfoRow(
    icon: ImageVector,
    label: String,
    isTime: Boolean = false,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = DatewiseThemeTokens.semantic.softText,
            modifier = Modifier.size(18.dp),
        )
        Text(
            text = label,
            style = if (isTime) TimeTextStyle else MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}
