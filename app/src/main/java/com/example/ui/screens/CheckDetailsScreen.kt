package com.example.ui.screens

import android.app.DatePickerDialog
import android.app.TimePickerDialog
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.AccessTime
import androidx.compose.material.icons.outlined.CalendarToday
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material.icons.outlined.ZoomIn
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.R
import com.example.data.ai.ExtractedEventDraft
import com.example.data.local.EventEntity
import com.example.data.local.EventStatus
import com.example.data.prefs.UserPreferences
import com.example.domain.ClashDetector
import com.example.domain.DateTimeFormatting
import com.example.domain.ExternalBusySlot
import com.example.ui.CheckSession
import com.example.ui.components.ClashBannerCard
import com.example.ui.components.DatewiseCard
import com.example.ui.components.DatewisePrimaryButton
import com.example.ui.components.MeaningBadge
import com.example.ui.components.ZoomableFlyerDialog
import com.example.ui.theme.DatewiseDimens
import com.example.ui.theme.DatewiseThemeTokens
import java.io.File
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun CheckDetailsScreen(
    session: CheckSession,
    existingEvents: List<EventEntity>,
    externalBusySlots: List<ExternalBusySlot>,
    preferences: UserPreferences,
    onBack: () -> Unit,
    onSave: (
        drafts: List<ExtractedEventDraft>,
        status: EventStatus,
        dayBefore: Boolean,
        twoHours: Boolean,
        thirtyMins: Boolean,
        morningOf: Boolean,
        customEpochMillis: Long?,
    ) -> Unit,
) {
    val context = LocalContext.current
    val semantic = DatewiseThemeTokens.semantic
    val isEditing = session.editingEventId != null
    val editingExisting = remember(session.editingEventId, existingEvents) {
        existingEvents.firstOrNull { it.id == session.editingEventId }
    }

    val drafts = remember(session) {
        mutableStateListOf<ExtractedEventDraft>().apply { addAll(session.drafts) }
    }
    var activeIndex by remember(session) { mutableIntStateOf(0) }
    var eventStatus by remember(editingExisting) {
        mutableStateOf(editingExisting?.eventStatus ?: EventStatus.GOING)
    }
    var remDayBefore by remember(editingExisting, preferences) {
        mutableStateOf(editingExisting?.reminderDayBefore ?: preferences.defaultReminderDayBefore)
    }
    var remTwoHours by remember(editingExisting, preferences) {
        mutableStateOf(editingExisting?.reminderTwoHours ?: preferences.defaultReminderTwoHours)
    }
    var remThirtyMins by remember(editingExisting, preferences) {
        mutableStateOf(editingExisting?.reminderThirtyMins ?: preferences.defaultReminderThirtyMins)
    }
    var remMorningOf by remember(editingExisting, preferences) {
        mutableStateOf(editingExisting?.reminderMorningOf ?: preferences.defaultReminderMorningOf)
    }
    var customReminderMillis by remember(editingExisting) {
        mutableStateOf(editingExisting?.customReminderEpochMillis)
    }
    var zoomFlyerPath by remember { mutableStateOf<String?>(null) }

    val safeIndex = activeIndex.coerceIn(0, (drafts.size - 1).coerceAtLeast(0))
    val currentDraft = drafts.getOrNull(safeIndex) ?: ExtractedEventDraft()

    fun updateCurrent(transform: (ExtractedEventDraft) -> ExtractedEventDraft) {
        if (safeIndex in drafts.indices) {
            drafts[safeIndex] = transform(drafts[safeIndex])
        }
    }

    fun openDatePicker(initialIso: String = currentDraft.startDate, onPicked: (LocalDate) -> Unit) {
        val seed = DateTimeFormatting.parseLocalDate(initialIso) ?: LocalDate.now()
        DatePickerDialog(
            context,
            { _, year, monthZero, day ->
                onPicked(LocalDate.of(year, monthZero + 1, day))
            },
            seed.year,
            seed.monthValue - 1,
            seed.dayOfMonth,
        ).show()
    }

    fun openTimePicker(initialRaw: String, onPicked: (String) -> Unit) {
        val seed = DateTimeFormatting.parseLocalTime(initialRaw) ?: LocalTime.of(18, 0)
        TimePickerDialog(
            context,
            { _, hour, minute ->
                onPicked(String.format("%02d:%02d", hour, minute))
            },
            seed.hour,
            seed.minute,
            false,
        ).show()
    }

    fun openCustomReminderPicker() {
        val seedDate = DateTimeFormatting.parseLocalDate(currentDraft.startDate) ?: LocalDate.now()
        DatePickerDialog(
            context,
            { _, year, monthZero, day ->
                TimePickerDialog(
                    context,
                    { _, hour, minute ->
                        val dt = LocalDateTime.of(year, monthZero + 1, day, hour, minute)
                        customReminderMillis = dt.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
                    },
                    9,
                    0,
                    false,
                ).show()
            },
            seedDate.year,
            seedDate.monthValue - 1,
            seedDate.dayOfMonth,
        ).show()
    }

    val clashResult = remember(
        currentDraft.title,
        currentDraft.startDate,
        currentDraft.startTime,
        currentDraft.endDate,
        currentDraft.endTime,
        currentDraft.allDay,
        existingEvents,
        externalBusySlots,
        preferences.tightGapMinutes,
        session.editingEventId,
    ) {
        ClashDetector.evaluateCandidate(
            title = currentDraft.title,
            startDateIso = currentDraft.startDate,
            startTimeRaw = currentDraft.startTime,
            endDateIso = currentDraft.endDate,
            endTimeRaw = currentDraft.endTime,
            allDay = currentDraft.allDay,
            existingEvents = existingEvents,
            excludeEventId = session.editingEventId,
            tightGapMinutes = preferences.tightGapMinutes,
            externalSlots = externalBusySlots,
        )
    }

    val selectedDrafts = drafts.filter { it.selected }
    val canSave = if (drafts.size > 1) {
        selectedDrafts.isNotEmpty() && selectedDrafts.all { it.startDate.isNotBlank() }
    } else {
        currentDraft.startDate.isNotBlank()
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = when {
                            isEditing -> stringResource(R.string.edit_title)
                            session.isManualEntry -> stringResource(R.string.add_type_yourself)
                            else -> stringResource(R.string.check_title)
                        },
                        style = MaterialTheme.typography.titleLarge,
                    )
                },
                navigationIcon = {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.testTag("check_back_button"),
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
                .padding(innerPadding),
            contentPadding = PaddingValues(
                start = DatewiseDimens.ScreenMargin,
                end = DatewiseDimens.ScreenMargin,
                top = 8.dp,
                bottom = 32.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            // Plain-words "Please check" card when confidence is low or specific fields need review
            val showCheckReasons = !session.isManualEntry && !isEditing &&
                (currentDraft.confidence.equals("low", ignoreCase = true) || currentDraft.needsCheck.isNotEmpty())
            if (showCheckReasons) {
                item(key = "needs_check_summary") {
                    DatewiseCard(
                        borderColor = semantic.headsUp.copy(alpha = 0.55f),
                        containerColor = semantic.headsUp.copy(alpha = 0.10f),
                        modifier = Modifier.testTag("check_needs_review_card"),
                    ) {
                        MeaningBadge(
                            label = stringResource(R.string.unsure_label),
                            color = semantic.headsUp,
                            icon = Icons.Outlined.WarningAmber,
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        if (currentDraft.needsCheck.isNotEmpty()) {
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                currentDraft.needsCheck.forEach { reason ->
                                    Text(
                                        text = reason,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurface,
                                    )
                                }
                            }
                        } else {
                            Text(
                                text = "Some details were hard to read. Please check the date and time below.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                        }
                    }
                }
            }

            // Multi-event selector cards
            if (drafts.size > 1) {
                item(key = "multi_event_selector") {
                    DatewiseCard {
                        Text(
                            text = stringResource(R.string.multi_event_header, drafts.size),
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            drafts.forEachIndexed { idx, draft ->
                                val isCurrent = idx == safeIndex
                                DatewiseCard(
                                    borderColor = if (isCurrent) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        semantic.cardBorder
                                    },
                                    onClick = { activeIndex = idx },
                                    contentPadding = PaddingValues(12.dp),
                                    modifier = Modifier.testTag("multi_event_card_$idx"),
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        Checkbox(
                                            checked = draft.selected,
                                            onCheckedChange = { checked ->
                                                drafts[idx] = draft.copy(selected = checked)
                                            },
                                            colors = CheckboxDefaults.colors(
                                                checkedColor = MaterialTheme.colorScheme.primary,
                                            ),
                                        )
                                        Column(modifier = Modifier.weight(1f)) {
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically,
                                            ) {
                                                Text(
                                                    text = draft.title.ifBlank { "Event ${idx + 1}" },
                                                    style = MaterialTheme.typography.titleSmall,
                                                    color = MaterialTheme.colorScheme.onSurface,
                                                    modifier = Modifier.weight(1f),
                                                )
                                                if (isCurrent) {
                                                    Text(
                                                        text = "Editing",
                                                        style = MaterialTheme.typography.labelMedium,
                                                        color = MaterialTheme.colorScheme.primary,
                                                    )
                                                } else if (draft.startDate.isBlank() || draft.needsCheck.isNotEmpty()) {
                                                    Icon(
                                                        imageVector = Icons.Outlined.WarningAmber,
                                                        contentDescription = stringResource(R.string.unsure_label),
                                                        tint = semantic.headsUp,
                                                        modifier = Modifier.size(16.dp),
                                                    )
                                                }
                                            }
                                            val dLabel = DateTimeFormatting.formatDateIso(draft.startDate)
                                                .ifBlank { "Date needed" }
                                            val tLabel = DateTimeFormatting.formatTimeRange(
                                                draft.startTime,
                                                draft.endTime,
                                                draft.allDay,
                                            )
                                            Text(
                                                text = "$dLabel  •  $tLabel",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = if (draft.startDate.isBlank()) semantic.headsUp else semantic.softText,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Flyer thumbnail (tap to zoom) or Message preview
            if (!currentDraft.flyerPath.isNullOrBlank()) {
                item(key = "flyer_preview") {
                    val path = currentDraft.flyerPath
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(190.dp)
                            .clip(RoundedCornerShape(DatewiseDimens.CardCorner))
                            .clickable { zoomFlyerPath = path }
                            .testTag("check_flyer_thumbnail"),
                    ) {
                        AsyncImage(
                            model = File(path),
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
            } else if (!currentDraft.sourceMessage.isNullOrBlank()) {
                item(key = "message_preview") {
                    DatewiseCard {
                        Text(
                            text = "Original message",
                            style = MaterialTheme.typography.labelMedium,
                            color = semantic.softText,
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = currentDraft.sourceMessage,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 4,
                        )
                    }
                }
            }

            // Missing date prompt
            if (currentDraft.startDate.isBlank()) {
                item(key = "missing_date_warning") {
                    DatewiseCard(
                        borderColor = semantic.headsUp.copy(alpha = 0.6f),
                        containerColor = semantic.headsUp.copy(alpha = 0.10f),
                    ) {
                        Text(
                            text = stringResource(R.string.error_no_date),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
            } else {
                // Live offline Clash Banner
                item(key = "clash_banner") {
                    ClashBannerCard(
                        result = clashResult,
                        onSaveAnyway = {
                            val listToSave = if (drafts.size > 1) selectedDrafts else listOf(currentDraft)
                            onSave(
                                listToSave,
                                eventStatus,
                                remDayBefore,
                                remTwoHours,
                                remThirtyMins,
                                remMorningOf,
                                customReminderMillis,
                            )
                        },
                        onChangeDate = {
                            openDatePicker { picked ->
                                updateCurrent { it.copy(startDate = picked.toString()) }
                            }
                        },
                        onMarkNotGoing = {
                            eventStatus = EventStatus.NOT_GOING
                        },
                    )
                }
            }

            // Main editable fields card
            item(key = "editable_fields") {
                val nameReason = currentDraft.needsCheck.firstOrNull {
                    it.contains("name", true) || it.contains("title", true)
                }
                val dateReason = currentDraft.needsCheck.firstOrNull {
                    it.contains("date", ignoreCase = true)
                }
                val timeReason = currentDraft.needsCheck.firstOrNull {
                    it.contains("time", ignoreCase = true)
                }
                val placeReason = currentDraft.needsCheck.firstOrNull {
                    it.contains("place", true) || it.contains("venue", true) || it.contains("address", true)
                }
                val isDateMissing = currentDraft.startDate.isBlank()

                DatewiseCard {
                    FieldHeader(
                        label = "Name",
                        needsCheck = nameReason != null,
                        reason = nameReason,
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    OutlinedTextField(
                        value = currentDraft.title,
                        onValueChange = { v -> updateCurrent { it.copy(title = v) } },
                        placeholder = { Text("Event name") },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("check_field_name"),
                    )

                    Spacer(modifier = Modifier.height(14.dp))

                    FieldHeader(
                        label = "Date",
                        needsCheck = isDateMissing || currentDraft.confidence.equals("low", true) || dateReason != null,
                        reason = dateReason,
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    OutlinedButton(
                        onClick = {
                            openDatePicker { picked ->
                                updateCurrent { it.copy(startDate = picked.toString()) }
                            }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(52.dp)
                            .testTag("check_field_date"),
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(
                            width = if (isDateMissing) 1.5.dp else 1.dp,
                            color = if (isDateMissing) semantic.headsUp else semantic.cardBorder,
                        ),
                        colors = ButtonDefaults.outlinedButtonColors(
                            containerColor = if (isDateMissing) {
                                semantic.headsUp.copy(alpha = 0.08f)
                            } else {
                                MaterialTheme.colorScheme.surface
                            },
                            contentColor = if (isDateMissing) {
                                semantic.headsUp
                            } else {
                                MaterialTheme.colorScheme.onSurface
                            },
                        ),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.CalendarToday,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.size(8.dp))
                        Text(
                            text = DateTimeFormatting.formatDateIso(currentDraft.startDate)
                                .ifBlank { "Choose a date" },
                            style = MaterialTheme.typography.bodyLarge,
                        )
                    }

                    if (currentDraft.endDate.isNotBlank() && currentDraft.endDate != currentDraft.startDate) {
                        Spacer(modifier = Modifier.height(10.dp))
                        FieldHeader(label = "End date", needsCheck = false)
                        Spacer(modifier = Modifier.height(6.dp))
                        OutlinedButton(
                            onClick = {
                                openDatePicker(initialIso = currentDraft.endDate) { picked ->
                                    updateCurrent { it.copy(endDate = picked.toString()) }
                                }
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("check_field_end_date"),
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, semantic.cardBorder),
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.CalendarToday,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                            )
                            Spacer(modifier = Modifier.size(8.dp))
                            Text(
                                text = DateTimeFormatting.formatDateIso(currentDraft.endDate),
                                style = MaterialTheme.typography.bodyMedium,
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "All day",
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Switch(
                            checked = currentDraft.allDay,
                            onCheckedChange = { allDay -> updateCurrent { it.copy(allDay = allDay) } },
                            modifier = Modifier.testTag("check_all_day_switch"),
                        )
                    }

                    if (!currentDraft.allDay) {
                        Spacer(modifier = Modifier.height(10.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                FieldHeader(
                                    label = "Start time",
                                    needsCheck = timeReason != null,
                                    reason = timeReason,
                                )
                                Spacer(modifier = Modifier.height(6.dp))
                                OutlinedButton(
                                    onClick = {
                                        openTimePicker(currentDraft.startTime) { picked ->
                                            updateCurrent { it.copy(startTime = picked) }
                                        }
                                    },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(50.dp)
                                        .testTag("check_field_start_time"),
                                    shape = RoundedCornerShape(12.dp),
                                    border = BorderStroke(1.dp, semantic.cardBorder),
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.AccessTime,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp),
                                    )
                                    Spacer(modifier = Modifier.size(6.dp))
                                    Text(
                                        text = DateTimeFormatting.formatTimeRaw(currentDraft.startTime)
                                            .ifBlank { "Set time" },
                                        style = MaterialTheme.typography.labelLarge,
                                    )
                                }
                            }

                            Column(modifier = Modifier.weight(1f)) {
                                FieldHeader(label = "End time", needsCheck = false)
                                Spacer(modifier = Modifier.height(6.dp))
                                OutlinedButton(
                                    onClick = {
                                        openTimePicker(currentDraft.endTime) { picked ->
                                            updateCurrent { it.copy(endTime = picked) }
                                        }
                                    },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(50.dp)
                                        .testTag("check_field_end_time"),
                                    shape = RoundedCornerShape(12.dp),
                                    border = BorderStroke(1.dp, semantic.cardBorder),
                                ) {
                                    Text(
                                        text = DateTimeFormatting.formatTimeRaw(currentDraft.endTime)
                                            .ifBlank { "Optional" },
                                        style = MaterialTheme.typography.labelLarge,
                                    )
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    FieldHeader(
                        label = "Place",
                        needsCheck = placeReason != null,
                        reason = placeReason,
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    OutlinedTextField(
                        value = currentDraft.venue,
                        onValueChange = { v -> updateCurrent { it.copy(venue = v) } },
                        placeholder = { Text("Venue name") },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("check_field_place"),
                    )

                    Spacer(modifier = Modifier.height(12.dp))

                    FieldHeader(label = "Address", needsCheck = false)
                    Spacer(modifier = Modifier.height(6.dp))
                    OutlinedTextField(
                        value = currentDraft.address,
                        onValueChange = { v -> updateCurrent { it.copy(address = v) } },
                        placeholder = { Text("Street or area (optional)") },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("check_field_address"),
                    )

                    Spacer(modifier = Modifier.height(14.dp))

                    FieldHeader(label = "Notes", needsCheck = false)
                    Spacer(modifier = Modifier.height(6.dp))
                    OutlinedTextField(
                        value = currentDraft.notes,
                        onValueChange = { v -> updateCurrent { it.copy(notes = v) } },
                        placeholder = { Text("Any helpful notes for this event") },
                        minLines = 3,
                        maxLines = 6,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("check_field_notes"),
                    )
                }
            }

            // Status selection card (Going / Maybe / Not going)
            item(key = "status_selector") {
                DatewiseCard {
                    Text(
                        text = "Your plan",
                        style = MaterialTheme.typography.labelMedium,
                        color = semantic.softText,
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        val statusOptions = listOf(
                            EventStatus.GOING to stringResource(R.string.status_going),
                            EventStatus.MAYBE to stringResource(R.string.status_maybe),
                            EventStatus.NOT_GOING to stringResource(R.string.status_not_going),
                        )
                        statusOptions.forEach { (status, label) ->
                            val selected = eventStatus == status
                            FilterChip(
                                selected = selected,
                                onClick = { eventStatus = status },
                                label = { Text(label, style = MaterialTheme.typography.labelMedium) },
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
                                    .testTag("check_status_${status.name.lowercase()}"),
                            )
                        }
                    }
                }
            }

            // Extra optional details card (Organizer, Dress code, Cost, Contact, Link)
            item(key = "extra_details") {
                DatewiseCard {
                    Text(
                        text = "Extra details",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    OutlinedTextField(
                        value = currentDraft.organizer,
                        onValueChange = { v -> updateCurrent { it.copy(organizer = v) } },
                        label = { Text("Host or organizer") },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("check_field_organizer"),
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    OutlinedTextField(
                        value = currentDraft.dressCode,
                        onValueChange = { v -> updateCurrent { it.copy(dressCode = v) } },
                        label = { Text("Dress code") },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    OutlinedTextField(
                        value = currentDraft.cost,
                        onValueChange = { v -> updateCurrent { it.copy(cost = v) } },
                        label = { Text("Cost or ticket") },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    OutlinedTextField(
                        value = currentDraft.contact,
                        onValueChange = { v -> updateCurrent { it.copy(contact = v) } },
                        label = { Text("Contact phone") },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    OutlinedTextField(
                        value = currentDraft.link,
                        onValueChange = { v -> updateCurrent { it.copy(link = v) } },
                        label = { Text("Website or RSVP link") },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }

            // Reminder Chips card
            item(key = "reminder_chips") {
                DatewiseCard {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.NotificationsActive,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp),
                        )
                        Text(
                            text = "Reminders",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        ReminderToggleChip(
                            label = stringResource(R.string.reminder_day_before),
                            selected = remDayBefore,
                            onClick = { remDayBefore = !remDayBefore },
                            tag = "rem_chip_day_before",
                        )
                        ReminderToggleChip(
                            label = stringResource(R.string.reminder_two_hours),
                            selected = remTwoHours,
                            onClick = { remTwoHours = !remTwoHours },
                            tag = "rem_chip_two_hours",
                        )
                        ReminderToggleChip(
                            label = stringResource(R.string.reminder_thirty_mins),
                            selected = remThirtyMins,
                            onClick = { remThirtyMins = !remThirtyMins },
                            tag = "rem_chip_thirty_mins",
                        )
                        ReminderToggleChip(
                            label = stringResource(R.string.reminder_morning_of),
                            selected = remMorningOf,
                            onClick = { remMorningOf = !remMorningOf },
                            tag = "rem_chip_morning_of",
                        )
                        ReminderToggleChip(
                            label = customReminderMillis?.let {
                                "Custom: ${DateTimeFormatting.formatEpochDateTime(it)}"
                            } ?: stringResource(R.string.reminder_custom),
                            selected = customReminderMillis != null,
                            onClick = {
                                if (customReminderMillis != null) {
                                    customReminderMillis = null
                                } else {
                                    openCustomReminderPicker()
                                }
                            },
                            tag = "rem_chip_custom",
                        )
                    }
                }
            }

            // Primary Save Button
            item(key = "save_button") {
                val saveLabel = when {
                    isEditing -> stringResource(R.string.save_changes)
                    drafts.size > 1 -> stringResource(R.string.save_multiple_events, selectedDrafts.size)
                    else -> stringResource(R.string.save_to_schedule)
                }
                DatewisePrimaryButton(
                    text = saveLabel,
                    enabled = canSave,
                    onClick = {
                        val listToSave = if (drafts.size > 1) selectedDrafts else listOf(currentDraft)
                        onSave(
                            listToSave,
                            eventStatus,
                            remDayBefore,
                            remTwoHours,
                            remThirtyMins,
                            remMorningOf,
                            customReminderMillis,
                        )
                    },
                    modifier = Modifier.testTag("save_to_schedule_button"),
                )
            }
        }
    }

    zoomFlyerPath?.let { path ->
        ZoomableFlyerDialog(flyerPath = path, onDismiss = { zoomFlyerPath = null })
    }
}

@Composable
private fun FieldHeader(
    label: String,
    needsCheck: Boolean,
    reason: String? = null,
) {
    val semantic = DatewiseThemeTokens.semantic
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = semantic.softText,
            )
            if (needsCheck) {
                MeaningBadge(
                    label = stringResource(R.string.unsure_label),
                    color = semantic.headsUp,
                    icon = Icons.Outlined.WarningAmber,
                )
            }
        }
        if (needsCheck && !reason.isNullOrBlank()) {
            Text(
                text = reason,
                style = MaterialTheme.typography.labelMedium,
                color = semantic.headsUp,
            )
        }
    }
}

@Composable
private fun ReminderToggleChip(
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
        modifier = Modifier.testTag(tag),
    )
}
