package com.example.ui.screens

import android.app.DatePickerDialog
import android.app.TimePickerDialog
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.AccessTime
import androidx.compose.material.icons.outlined.CalendarToday
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.KeyboardArrowUp
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.ai.ExtractedEventDraft
import com.example.data.local.EventEntity
import com.example.data.local.EventStatus
import com.example.data.prefs.UserPreferences
import com.example.domain.ClashCheckResult
import com.example.domain.ClashDetector
import com.example.domain.ClashSeverity
import com.example.domain.DateTimeFormatting
import com.example.domain.ExternalBusySlot
import com.example.ui.CheckEventSaveItem
import com.example.ui.CheckSession
import com.example.ui.components.DatewisePrimaryButton
import com.example.ui.components.ZoomableFlyerDialog
import com.example.ui.theme.DatewiseDimens
import com.example.ui.theme.DatewiseThemeTokens
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CheckDetailsScreen(
    session: CheckSession,
    existingEvents: List<EventEntity>,
    externalBusySlots: List<ExternalBusySlot>,
    preferences: UserPreferences,
    onBack: () -> Unit,
    onSave: (itemsToSave: List<CheckEventSaveItem>) -> Unit,
) {
    val context = LocalContext.current
    val semantic = DatewiseThemeTokens.semantic
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()

    val isEditing = session.editingEventId != null
    val isManualOrEdit = isEditing || session.isManualEntry
    val editingExisting = remember(session.editingEventId, existingEvents) {
        existingEvents.firstOrNull { it.id == session.editingEventId }
    }

    val editableEvents = remember(session) {
        val initialDrafts = session.drafts.ifEmpty { listOf(ExtractedEventDraft()) }
        mutableStateListOf<EditableCheckEvent>().apply {
            initialDrafts.forEachIndexed { idx, draft ->
                add(
                    EditableCheckEvent(
                        id = idx,
                        draft = draft,
                        status = editingExisting?.eventStatus ?: EventStatus.GOING,
                        reminderDayBefore = editingExisting?.reminderDayBefore ?: preferences.defaultReminderDayBefore,
                        reminderTwoHours = editingExisting?.reminderTwoHours ?: preferences.defaultReminderTwoHours,
                        reminderThirtyMins = editingExisting?.reminderThirtyMins ?: preferences.defaultReminderThirtyMins,
                        reminderMorningOf = editingExisting?.reminderMorningOf ?: preferences.defaultReminderMorningOf,
                        customReminderEpochMillis = editingExisting?.customReminderEpochMillis,
                        ringLikeAlarm = editingExisting?.ringLikeAlarm ?: true,
                    ),
                )
            }
        }
    }

    val isMultiEvent = editableEvents.size > 1
    var expandedEventId by remember(session) {
        mutableStateOf(if (editableEvents.size == 1) editableEvents.firstOrNull()?.id else null)
    }
    var openSection by remember(session) {
        mutableStateOf(
            if (session.isManualEntry && editableEvents.size == 1) {
                AccordionSection.DETAILS
            } else {
                null
            },
        )
    }
    var showWarningsSheet by remember { mutableStateOf(false) }
    var zoomFlyerPath by remember { mutableStateOf<String?>(null) }

    fun updateEvent(eventId: Int, transform: (EditableCheckEvent) -> EditableCheckEvent) {
        val idx = editableEvents.indexOfFirst { it.id == eventId }
        if (idx >= 0) {
            editableEvents[idx] = transform(editableEvents[idx])
        }
    }

    fun openDatePicker(initialIso: String, onPicked: (LocalDate) -> Unit) {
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

    fun openCustomReminderPicker(event: EditableCheckEvent) {
        val seedDate = DateTimeFormatting.parseLocalDate(event.draft.startDate) ?: LocalDate.now()
        DatePickerDialog(
            context,
            { _, year, monthZero, day ->
                TimePickerDialog(
                    context,
                    { _, hour, minute ->
                        val dt = LocalDateTime.of(year, monthZero + 1, day, hour, minute)
                        val millis = dt.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
                        updateEvent(event.id) { it.copy(customReminderEpochMillis = millis) }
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

    // Compute per-event unsure fields and clashes live (offline)
    val unsureByEventId: Map<Int, Map<CheckFieldKey, String>> = editableEvents.associate { ev ->
        ev.id to computeUnsureFields(ev, isManualOrEdit)
    }

    val clashByEventId: Map<Int, ClashCheckResult?> = editableEvents.associate { ev ->
        val clash = if (
            ev.draft.startDate.isBlank() ||
            ev.status == EventStatus.NOT_GOING ||
            ev.clashDismissed
        ) {
            null
        } else {
            val evaluated = ClashDetector.evaluateCandidate(
                title = ev.draft.title,
                startDateIso = ev.draft.startDate,
                startTimeRaw = ev.draft.startTime,
                endDateIso = ev.draft.endDate,
                endTimeRaw = ev.draft.endTime,
                allDay = ev.draft.allDay,
                existingEvents = existingEvents,
                excludeEventId = session.editingEventId,
                tightGapMinutes = preferences.tightGapMinutes,
                externalSlots = externalBusySlots,
            )
            if (evaluated.severity != ClashSeverity.FREE || evaluated.isDuplicate) evaluated else null
        }
        ev.id to clash
    }

    val activeEvents = if (isMultiEvent) {
        editableEvents.filter { it.draft.selected }
    } else {
        editableEvents.toList()
    }

    val warningItems: List<CheckWarningItem> = buildList {
        activeEvents.forEachIndexed { idx, ev ->
            val label = ev.draft.title.ifBlank { "Event ${idx + 1}" }
            clashByEventId[ev.id]?.let { clash ->
                add(
                    CheckWarningItem.Clash(
                        eventId = ev.id,
                        eventTitle = label,
                        clash = clash,
                    ),
                )
            }
        }
        activeEvents.forEachIndexed { idx, ev ->
            val label = ev.draft.title.ifBlank { if (isMultiEvent) "Event ${idx + 1}" else "" }
            unsureByEventId[ev.id].orEmpty().forEach { (field, hint) ->
                add(
                    CheckWarningItem.Unsure(
                        eventId = ev.id,
                        eventTitle = label,
                        field = field,
                        plainLine = formatPlainUnsureSummaryLine(label, hint),
                    ),
                )
            }
        }
    }

    LaunchedEffect(warningItems.isEmpty()) {
        if (warningItems.isEmpty() && showWarningsSheet) {
            showWarningsSheet = false
        }
    }

    val sharedFlyerPath = remember(session) {
        session.drafts.firstNotNullOfOrNull { it.flyerPath?.takeIf { p -> p.isNotBlank() } }
    }
    val sharedSourceMessage = remember(session) {
        session.drafts.firstNotNullOfOrNull { it.sourceMessage?.takeIf { m -> m.isNotBlank() } }
    }

    val hasWarningStrip = warningItems.isNotEmpty()
    val hasSourcePill = sharedFlyerPath != null || sharedSourceMessage != null
    val headerCountBeforeEvents = (if (hasWarningStrip) 1 else 0) +
        (if (hasSourcePill) 1 else 0) +
        (if (isMultiEvent) 1 else 0)

    LaunchedEffect(expandedEventId, headerCountBeforeEvents) {
        if (isMultiEvent && expandedEventId != null) {
            val eventIdx = editableEvents.indexOfFirst { it.id == expandedEventId }
            if (eventIdx >= 0) {
                listState.animateScrollToItem(
                    index = headerCountBeforeEvents + eventIdx,
                    scrollOffset = 0,
                )
            }
        }
    }

    val missingDateEvent = activeEvents.firstOrNull { it.draft.startDate.isBlank() }
    val canSave = activeEvents.isNotEmpty() && missingDateEvent == null
    val allSelected = editableEvents.all { it.draft.selected }

    val density = LocalDensity.current
    val imeBottom = WindowInsets.ime.getBottom(density)
    val navBarBottom = WindowInsets.navigationBars.getBottom(density)
    val useImePadding = imeBottom > navBarBottom

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            CheckScreenTopBar(
                title = when {
                    isEditing -> stringResource(R.string.edit_title)
                    session.isManualEntry -> stringResource(R.string.add_type_yourself)
                    else -> stringResource(R.string.check_title)
                },
                subtitle = if (!isManualOrEdit) {
                    if (editableEvents.size == 1) {
                        stringResource(R.string.check_found_one)
                    } else {
                        stringResource(R.string.check_found_many, editableEvents.size)
                    }
                } else {
                    null
                },
                onBack = onBack,
            )
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .then(
                    if (useImePadding) {
                        Modifier.imePadding()
                    } else {
                        Modifier.navigationBarsPadding()
                    },
                ),
        ) {
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentPadding = PaddingValues(
                    start = DatewiseDimens.ScreenMargin,
                    end = DatewiseDimens.ScreenMargin,
                    top = 8.dp,
                    bottom = 20.dp,
                ),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                // 1. ONE slim amber warning strip (only if anything to check)
                if (hasWarningStrip) {
                    item(key = "warning_strip") {
                        SlimWarningStrip(
                            count = warningItems.size,
                            onClick = { showWarningsSheet = true },
                        )
                    }
                }

                // 2. Original message pill or Flyer pill
                if (sharedFlyerPath != null) {
                    item(key = "source_flyer_pill") {
                        SourceFlyerPill(
                            flyerPath = sharedFlyerPath,
                            onOpenFlyer = { zoomFlyerPath = sharedFlyerPath },
                        )
                    }
                } else if (sharedSourceMessage != null) {
                    item(key = "source_message_pill") {
                        OriginalMessagePill(message = sharedSourceMessage)
                    }
                }

                // 3. Multi-event heading (only when >1 event)
                if (isMultiEvent) {
                    item(key = "multi_event_heading") {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = stringResource(R.string.check_we_found_events, editableEvents.size),
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onBackground,
                                )
                                Text(
                                    text = stringResource(R.string.check_tick_to_save),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = semantic.softText,
                                )
                            }
                            TextButton(
                                onClick = {
                                    for (i in editableEvents.indices) {
                                        val ev = editableEvents[i]
                                        if (!ev.draft.selected) {
                                            editableEvents[i] = ev.copy(draft = ev.draft.copy(selected = true))
                                        }
                                    }
                                },
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .alpha(if (allSelected) 0.55f else 1f)
                                    .testTag("check_select_all_button"),
                            ) {
                                Text(
                                    text = stringResource(R.string.check_select_all),
                                    style = MaterialTheme.typography.labelLarge,
                                    maxLines = 1,
                                    softWrap = false,
                                )
                            }
                        }
                    }
                }

                // 4. Accordion event cards
                itemsIndexed(
                    items = editableEvents,
                    key = { _, ev -> "event_${ev.id}" },
                ) { idx, ev ->
                    val isExpanded = if (isMultiEvent) expandedEventId == ev.id else true
                    val unsureFields = unsureByEventId[ev.id].orEmpty()
                    val hasIssue = unsureFields.isNotEmpty() || clashByEventId[ev.id] != null

                    EventAccordionCard(
                        event = ev,
                        index = idx,
                        isMultiEvent = isMultiEvent,
                        isExpanded = isExpanded,
                        openSection = if (isExpanded) openSection else null,
                        unsureFields = unsureFields,
                        hasIssue = hasIssue,
                        onToggleExpand = {
                            if (isMultiEvent) {
                                if (expandedEventId == ev.id) {
                                    expandedEventId = null
                                } else {
                                    expandedEventId = ev.id
                                    openSection = null
                                }
                            }
                        },
                        onToggleSelected = { checked ->
                            updateEvent(ev.id) {
                                it.copy(draft = it.draft.copy(selected = checked))
                            }
                        },
                        onToggleSection = { section ->
                            openSection = if (openSection == section) null else section
                        },
                        onUpdateEvent = { transform -> updateEvent(ev.id, transform) },
                        onPickStartDate = {
                            openDatePicker(ev.draft.startDate) { picked ->
                                updateEvent(ev.id) {
                                    it.copy(
                                        draft = it.draft.copy(startDate = picked.toString()),
                                        clearedFields = it.clearedFields + CheckFieldKey.DATE,
                                        clashDismissed = false,
                                    )
                                }
                            }
                        },
                        onPickEndDate = {
                            openDatePicker(ev.draft.endDate) { picked ->
                                updateEvent(ev.id) {
                                    it.copy(
                                        draft = it.draft.copy(endDate = picked.toString()),
                                        clashDismissed = false,
                                    )
                                }
                            }
                        },
                        onPickStartTime = {
                            openTimePicker(ev.draft.startTime) { picked ->
                                updateEvent(ev.id) {
                                    it.copy(
                                        draft = it.draft.copy(startTime = picked),
                                        clearedFields = it.clearedFields + CheckFieldKey.START_TIME,
                                        clashDismissed = false,
                                    )
                                }
                            }
                        },
                        onPickEndTime = {
                            openTimePicker(ev.draft.endTime) { picked ->
                                updateEvent(ev.id) {
                                    it.copy(
                                        draft = it.draft.copy(endTime = picked),
                                        clearedFields = it.clearedFields + CheckFieldKey.END_TIME,
                                        clashDismissed = false,
                                    )
                                }
                            }
                        },
                        onPickCustomReminder = { openCustomReminderPicker(ev) },
                    )
                }
            }

            // 5. Fixed bottom save bar (stays visible above keyboard and bottom nav bar)
            Surface(
                color = MaterialTheme.colorScheme.background,
                tonalElevation = 0.dp,
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    HorizontalDivider(color = semantic.cardBorder)
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(
                                horizontal = DatewiseDimens.ScreenMargin,
                                vertical = 12.dp,
                            ),
                    ) {
                        if (missingDateEvent != null) {
                            val missingTitle = missingDateEvent.draft.title.ifBlank { "this event" }
                            Text(
                                text = stringResource(R.string.check_choose_date_for, missingTitle),
                                style = MaterialTheme.typography.bodySmall,
                                color = semantic.headsUp,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(bottom = 8.dp)
                                    .testTag("check_missing_date_hint"),
                            )
                        }
                        val buttonText = when {
                            isEditing -> stringResource(R.string.save_changes)
                            isMultiEvent && activeEvents.size > 1 ->
                                stringResource(R.string.save_multiple_events, activeEvents.size)
                            else -> stringResource(R.string.check_save_event)
                        }
                        DatewisePrimaryButton(
                            text = buttonText,
                            onClick = {
                                val items = activeEvents.map { ev ->
                                    CheckEventSaveItem(
                                        draft = ev.draft,
                                        status = ev.status,
                                        reminderDayBefore = ev.reminderDayBefore,
                                        reminderTwoHours = ev.reminderTwoHours,
                                        reminderThirtyMins = ev.reminderThirtyMins,
                                        reminderMorningOf = ev.reminderMorningOf,
                                        customReminderEpochMillis = ev.customReminderEpochMillis,
                                        ringLikeAlarm = ev.ringLikeAlarm,
                                    )
                                }
                                onSave(items)
                            },
                            enabled = canSave,
                            modifier = Modifier.testTag("check_save_button"),
                        )
                    }
                }
            }
        }
    }

    if (showWarningsSheet && warningItems.isNotEmpty()) {
        CheckWarningsBottomSheet(
            items = warningItems,
            showEventNames = isMultiEvent,
            onDismiss = { showWarningsSheet = false },
            onChangeDate = { eventId ->
                val target = editableEvents.firstOrNull { it.id == eventId } ?: return@CheckWarningsBottomSheet
                openDatePicker(target.draft.startDate) { picked ->
                    updateEvent(eventId) {
                        it.copy(
                            draft = it.draft.copy(startDate = picked.toString()),
                            clearedFields = it.clearedFields + CheckFieldKey.DATE,
                            clashDismissed = false,
                        )
                    }
                }
            },
            onMarkNotGoing = { eventId ->
                updateEvent(eventId) {
                    it.copy(
                        status = EventStatus.NOT_GOING,
                        clashDismissed = true,
                    )
                }
            },
            onSaveAnyway = { eventId ->
                updateEvent(eventId) {
                    it.copy(clashDismissed = true)
                }
            },
            onJumpToEvent = { eventId ->
                showWarningsSheet = false
                if (isMultiEvent) {
                    expandedEventId = eventId
                }
                openSection = AccordionSection.DETAILS
                val eventIdx = editableEvents.indexOfFirst { it.id == eventId }
                if (eventIdx >= 0) {
                    scope.launch {
                        listState.animateScrollToItem(
                            index = headerCountBeforeEvents + eventIdx,
                            scrollOffset = 0,
                        )
                    }
                }
            },
        )
    }

    zoomFlyerPath?.let { path ->
        ZoomableFlyerDialog(
            flyerPath = path,
            onDismiss = { zoomFlyerPath = null },
        )
    }
}

@Composable
private fun CheckScreenTopBar(
    title: String,
    subtitle: String?,
    onBack: () -> Unit,
) {
    val semantic = DatewiseThemeTokens.semantic
    Surface(
        color = MaterialTheme.colorScheme.background,
        tonalElevation = 0.dp,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .heightIn(min = 64.dp)
                .padding(start = 4.dp, end = DatewiseDimens.ScreenMargin, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(
                onClick = onBack,
                modifier = Modifier.testTag("check_back_button"),
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                    contentDescription = stringResource(R.string.cd_back),
                    tint = MaterialTheme.colorScheme.onBackground,
                )
            }
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(start = 4.dp),
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onBackground,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (!subtitle.isNullOrBlank()) {
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = semantic.softText,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun EventAccordionCard(
    event: EditableCheckEvent,
    index: Int,
    isMultiEvent: Boolean,
    isExpanded: Boolean,
    openSection: AccordionSection?,
    unsureFields: Map<CheckFieldKey, String>,
    hasIssue: Boolean,
    onToggleExpand: () -> Unit,
    onToggleSelected: (Boolean) -> Unit,
    onToggleSection: (AccordionSection) -> Unit,
    onUpdateEvent: ((EditableCheckEvent) -> EditableCheckEvent) -> Unit,
    onPickStartDate: () -> Unit,
    onPickEndDate: () -> Unit,
    onPickStartTime: () -> Unit,
    onPickEndTime: () -> Unit,
    onPickCustomReminder: () -> Unit,
) {
    val semantic = DatewiseThemeTokens.semantic
    val draft = event.draft
    val dateTimeSummary = formatCompactDateTimeSummary(draft)
    val isDateMissing = draft.startDate.isBlank()
    val statusLabel = when (event.status) {
        EventStatus.GOING -> stringResource(R.string.status_going)
        EventStatus.MAYBE -> stringResource(R.string.status_maybe)
        EventStatus.NOT_GOING -> stringResource(R.string.status_not_going)
    }
    val extraCount = listOf(
        draft.organizer,
        draft.dressCode,
        draft.cost,
        draft.contact,
        draft.link,
    ).count { it.isNotBlank() }
    val extraSummary = if (extraCount == 0) "None" else "$extraCount added"

    val reminderCount = listOf(
        event.reminderDayBefore,
        event.reminderTwoHours,
        event.reminderThirtyMins,
        event.reminderMorningOf,
        event.customReminderEpochMillis != null,
    ).count { it }
    val remindersSummary = if (reminderCount == 0) "Off" else "$reminderCount set"

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("check_event_card_$index"),
        shape = RoundedCornerShape(DatewiseDimens.CardCorner),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(
            width = 1.dp,
            color = if (isMultiEvent && isExpanded) {
                MaterialTheme.colorScheme.primary.copy(alpha = 0.55f)
            } else {
                semantic.cardBorder
            },
        ),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            // Event header row
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .then(
                        if (isMultiEvent) {
                            Modifier.clickable(onClick = onToggleExpand)
                        } else {
                            Modifier
                        },
                    )
                    .padding(
                        start = if (isMultiEvent) 4.dp else 16.dp,
                        end = 14.dp,
                        top = 12.dp,
                        bottom = 12.dp,
                    ),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                if (isMultiEvent) {
                    Checkbox(
                        checked = draft.selected,
                        onCheckedChange = onToggleSelected,
                        colors = CheckboxDefaults.colors(
                            checkedColor = MaterialTheme.colorScheme.primary,
                        ),
                        modifier = Modifier.testTag("check_event_checkbox_$index"),
                    )
                }

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = draft.title.ifBlank { "Event ${index + 1}" },
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = dateTimeSummary,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (isDateMissing) semantic.headsUp else semantic.softText,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                if (hasIssue) {
                    AmberDot(modifier = Modifier.padding(end = 4.dp))
                }

                if (isMultiEvent) {
                    Icon(
                        imageVector = if (isExpanded) {
                            Icons.Outlined.KeyboardArrowUp
                        } else {
                            Icons.Outlined.KeyboardArrowDown
                        },
                        contentDescription = null,
                        tint = semantic.softText,
                        modifier = Modifier.size(22.dp),
                    )
                }
            }

            // Expanded accordion body with four long pill-shaped rows
            if (isExpanded) {
                HorizontalDivider(color = semantic.cardBorder)
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    // Pill 1: Event details
                    AccordionPillSection(
                        title = stringResource(R.string.check_section_details),
                        summary = dateTimeSummary,
                        expanded = openSection == AccordionSection.DETAILS,
                        onToggle = { onToggleSection(AccordionSection.DETAILS) },
                        showAmberDot = unsureFields.isNotEmpty(),
                        summaryColor = if (isDateMissing) semantic.headsUp else semantic.softText,
                        modifier = Modifier.testTag("check_pill_details_$index"),
                    ) {
                        EventDetailsForm(
                            draft = draft,
                            unsureFields = unsureFields,
                            onUpdateDraft = { fieldKey, resetClash, draftTransform ->
                                onUpdateEvent { current ->
                                    current.copy(
                                        draft = draftTransform(current.draft),
                                        clearedFields = if (fieldKey != null) {
                                            current.clearedFields + fieldKey
                                        } else {
                                            current.clearedFields
                                        },
                                        clashDismissed = if (resetClash) false else current.clashDismissed,
                                    )
                                }
                            },
                            onPickStartDate = onPickStartDate,
                            onPickEndDate = onPickEndDate,
                            onPickStartTime = onPickStartTime,
                            onPickEndTime = onPickEndTime,
                        )
                    }

                    // Pill 2: Your plan
                    AccordionPillSection(
                        title = stringResource(R.string.check_section_plan),
                        summary = statusLabel,
                        expanded = openSection == AccordionSection.PLAN,
                        onToggle = { onToggleSection(AccordionSection.PLAN) },
                        modifier = Modifier.testTag("check_pill_plan_$index"),
                    ) {
                        PlanChoiceRow(
                            selectedStatus = event.status,
                            onSelect = { newStatus ->
                                onUpdateEvent { current ->
                                    current.copy(
                                        status = newStatus,
                                        clashDismissed = if (newStatus == EventStatus.NOT_GOING) {
                                            true
                                        } else {
                                            current.clashDismissed
                                        },
                                    )
                                }
                            },
                        )
                    }

                    // Pill 3: Extra details
                    AccordionPillSection(
                        title = stringResource(R.string.check_section_extra),
                        summary = extraSummary,
                        expanded = openSection == AccordionSection.EXTRA,
                        onToggle = { onToggleSection(AccordionSection.EXTRA) },
                        modifier = Modifier.testTag("check_pill_extra_$index"),
                    ) {
                        ExtraDetailsForm(
                            draft = draft,
                            onUpdateDraft = { transform ->
                                onUpdateEvent { it.copy(draft = transform(it.draft)) }
                            },
                        )
                    }

                    // Pill 4: Reminders
                    AccordionPillSection(
                        title = stringResource(R.string.check_section_reminders),
                        summary = remindersSummary,
                        expanded = openSection == AccordionSection.REMINDERS,
                        onToggle = { onToggleSection(AccordionSection.REMINDERS) },
                        modifier = Modifier.testTag("check_pill_reminders_$index"),
                    ) {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            CheckReminderChip(
                                label = stringResource(R.string.reminder_day_before),
                                selected = event.reminderDayBefore,
                                onClick = {
                                    onUpdateEvent { it.copy(reminderDayBefore = !it.reminderDayBefore) }
                                },
                                tag = "rem_chip_day_before",
                            )
                            CheckReminderChip(
                                label = stringResource(R.string.reminder_two_hours),
                                selected = event.reminderTwoHours,
                                onClick = {
                                    onUpdateEvent { it.copy(reminderTwoHours = !it.reminderTwoHours) }
                                },
                                tag = "rem_chip_two_hours",
                            )
                            CheckReminderChip(
                                label = stringResource(R.string.reminder_thirty_mins),
                                selected = event.reminderThirtyMins,
                                onClick = {
                                    onUpdateEvent { it.copy(reminderThirtyMins = !it.reminderThirtyMins) }
                                },
                                tag = "rem_chip_thirty_mins",
                            )
                            CheckReminderChip(
                                label = stringResource(R.string.reminder_morning_of),
                                selected = event.reminderMorningOf,
                                onClick = {
                                    onUpdateEvent { it.copy(reminderMorningOf = !it.reminderMorningOf) }
                                },
                                tag = "rem_chip_morning_of",
                            )
                            val customLabel = event.customReminderEpochMillis?.let {
                                DateTimeFormatting.formatEpochDateTime(it)
                            } ?: stringResource(R.string.reminder_custom)
                            CheckReminderChip(
                                label = customLabel,
                                selected = event.customReminderEpochMillis != null,
                                onClick = onPickCustomReminder,
                                tag = "rem_chip_custom",
                            )
                        }
                        if (event.customReminderEpochMillis != null) {
                            Spacer(modifier = Modifier.height(6.dp))
                            TextButton(
                                onClick = {
                                    onUpdateEvent { it.copy(customReminderEpochMillis = null) }
                                },
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                                modifier = Modifier.heightIn(min = 44.dp),
                            ) {
                                Text(
                                    text = "Remove custom reminder",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = semantic.softText,
                                )
                            }
                        }
                        Spacer(modifier = Modifier.height(10.dp))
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
                                    style = MaterialTheme.typography.bodyMedium,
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
                                    onUpdateEvent { it.copy(ringLikeAlarm = enabled) }
                                },
                                modifier = Modifier.testTag("check_ring_like_alarm_switch_$index"),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun EventDetailsForm(
    draft: ExtractedEventDraft,
    unsureFields: Map<CheckFieldKey, String>,
    onUpdateDraft: (
        clearedField: CheckFieldKey?,
        resetClash: Boolean,
        transform: (ExtractedEventDraft) -> ExtractedEventDraft,
    ) -> Unit,
    onPickStartDate: () -> Unit,
    onPickEndDate: () -> Unit,
    onPickStartTime: () -> Unit,
    onPickEndTime: () -> Unit,
) {
    val semantic = DatewiseThemeTokens.semantic
    val isDateMissing = draft.startDate.isBlank()

    // Name (2 lines allowed, never scrolls sideways)
    FocusableFieldGroup { focusModifier ->
        CompactFieldLabel(
            label = "Name",
            showAmberDot = CheckFieldKey.NAME in unsureFields,
        )
        Spacer(modifier = Modifier.height(6.dp))
        OutlinedTextField(
            value = draft.title,
            onValueChange = { v ->
                onUpdateDraft(CheckFieldKey.NAME, false) { it.copy(title = v) }
            },
            placeholder = { Text("Event name") },
            singleLine = false,
            minLines = 1,
            maxLines = 2,
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .then(focusModifier)
                .testTag("check_field_name"),
        )
        UnsureFieldHint(unsureFields[CheckFieldKey.NAME])
    }

    Spacer(modifier = Modifier.height(14.dp))

    // Date (full width)
    CompactFieldLabel(
        label = "Date",
        showAmberDot = CheckFieldKey.DATE in unsureFields,
    )
    Spacer(modifier = Modifier.height(6.dp))
    OutlinedButton(
        onClick = onPickStartDate,
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 50.dp)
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
            text = DateTimeFormatting.formatDateIso(draft.startDate).ifBlank { "Choose a date" },
            style = MaterialTheme.typography.bodyLarge,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
    UnsureFieldHint(unsureFields[CheckFieldKey.DATE])

    if (draft.endDate.isNotBlank() && draft.endDate != draft.startDate) {
        Spacer(modifier = Modifier.height(10.dp))
        CompactFieldLabel(label = "End date", showAmberDot = false)
        Spacer(modifier = Modifier.height(6.dp))
        OutlinedButton(
            onClick = onPickEndDate,
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .testTag("check_field_end_date"),
            shape = RoundedCornerShape(12.dp),
            border = BorderStroke(1.dp, semantic.cardBorder),
            colors = ButtonDefaults.outlinedButtonColors(
                containerColor = MaterialTheme.colorScheme.surface,
                contentColor = MaterialTheme.colorScheme.onSurface,
            ),
        ) {
            Icon(
                imageVector = Icons.Outlined.CalendarToday,
                contentDescription = null,
                modifier = Modifier.size(16.dp),
            )
            Spacer(modifier = Modifier.size(8.dp))
            Text(
                text = DateTimeFormatting.formatDateIso(draft.endDate),
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }

    Spacer(modifier = Modifier.height(12.dp))

    // All day switch
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = stringResource(R.string.all_day),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Switch(
            checked = draft.allDay,
            onCheckedChange = { allDay ->
                onUpdateDraft(
                    if (allDay) CheckFieldKey.START_TIME else null,
                    true,
                ) { it.copy(allDay = allDay) }
            },
            modifier = Modifier.testTag("check_all_day_switch"),
        )
    }

    // Start time & End time as TWO EQUAL BOXES side by side, each with its label above its box
    if (!draft.allDay) {
        Spacer(modifier = Modifier.height(8.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.Top,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                CompactFieldLabel(
                    label = "Start time",
                    showAmberDot = CheckFieldKey.START_TIME in unsureFields,
                )
                Spacer(modifier = Modifier.height(6.dp))
                OutlinedButton(
                    onClick = onPickStartTime,
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 50.dp)
                        .testTag("check_field_start_time"),
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, semantic.cardBorder),
                    colors = ButtonDefaults.outlinedButtonColors(
                        containerColor = MaterialTheme.colorScheme.surface,
                        contentColor = MaterialTheme.colorScheme.onSurface,
                    ),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.AccessTime,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(modifier = Modifier.size(6.dp))
                    FittedSingleLineText(
                        text = DateTimeFormatting.formatTimeRaw(draft.startTime).ifBlank { "Set time" },
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
                UnsureFieldHint(unsureFields[CheckFieldKey.START_TIME])
            }

            Column(modifier = Modifier.weight(1f)) {
                CompactFieldLabel(
                    label = "End time",
                    showAmberDot = CheckFieldKey.END_TIME in unsureFields,
                )
                Spacer(modifier = Modifier.height(6.dp))
                OutlinedButton(
                    onClick = onPickEndTime,
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 50.dp)
                        .testTag("check_field_end_time"),
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, semantic.cardBorder),
                    colors = ButtonDefaults.outlinedButtonColors(
                        containerColor = MaterialTheme.colorScheme.surface,
                        contentColor = MaterialTheme.colorScheme.onSurface,
                    ),
                ) {
                    FittedSingleLineText(
                        text = DateTimeFormatting.formatTimeRaw(draft.endTime).ifBlank { "Optional" },
                        style = MaterialTheme.typography.labelLarge,
                        color = if (draft.endTime.isBlank()) {
                            semantic.softText
                        } else {
                            MaterialTheme.colorScheme.onSurface
                        },
                    )
                }
                UnsureFieldHint(unsureFields[CheckFieldKey.END_TIME])
            }
        }
    }

    Spacer(modifier = Modifier.height(14.dp))

    // Place
    FocusableFieldGroup { focusModifier ->
        CompactFieldLabel(
            label = "Place",
            showAmberDot = CheckFieldKey.PLACE in unsureFields,
        )
        Spacer(modifier = Modifier.height(6.dp))
        OutlinedTextField(
            value = draft.venue,
            onValueChange = { v ->
                onUpdateDraft(CheckFieldKey.PLACE, false) { it.copy(venue = v) }
            },
            placeholder = { Text("Venue name") },
            singleLine = false,
            maxLines = 2,
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .then(focusModifier)
                .testTag("check_field_place"),
        )
        UnsureFieldHint(unsureFields[CheckFieldKey.PLACE])
    }

    Spacer(modifier = Modifier.height(12.dp))

    // Address
    FocusableFieldGroup { focusModifier ->
        CompactFieldLabel(
            label = "Address",
            showAmberDot = CheckFieldKey.ADDRESS in unsureFields,
        )
        Spacer(modifier = Modifier.height(6.dp))
        OutlinedTextField(
            value = draft.address,
            onValueChange = { v ->
                onUpdateDraft(CheckFieldKey.ADDRESS, false) { it.copy(address = v) }
            },
            placeholder = { Text("Street or area (optional)") },
            singleLine = false,
            maxLines = 2,
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .then(focusModifier)
                .testTag("check_field_address"),
        )
        UnsureFieldHint(unsureFields[CheckFieldKey.ADDRESS])
    }

    Spacer(modifier = Modifier.height(12.dp))

    // Notes
    FocusableFieldGroup { focusModifier ->
        CompactFieldLabel(label = "Notes", showAmberDot = false)
        Spacer(modifier = Modifier.height(6.dp))
        OutlinedTextField(
            value = draft.notes,
            onValueChange = { v ->
                onUpdateDraft(null, false) { it.copy(notes = v) }
            },
            placeholder = { Text("Any helpful notes for this event") },
            minLines = 2,
            maxLines = 5,
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .then(focusModifier)
                .testTag("check_field_notes"),
        )
    }
}

@Composable
private fun ExtraDetailsForm(
    draft: ExtractedEventDraft,
    onUpdateDraft: ((ExtractedEventDraft) -> ExtractedEventDraft) -> Unit,
) {
    FocusableFieldGroup { focusModifier ->
        OutlinedTextField(
            value = draft.organizer,
            onValueChange = { v -> onUpdateDraft { it.copy(organizer = v) } },
            label = { Text("Host or organizer") },
            singleLine = false,
            maxLines = 2,
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .then(focusModifier)
                .testTag("check_field_organizer"),
        )
    }
    Spacer(modifier = Modifier.height(10.dp))
    FocusableFieldGroup { focusModifier ->
        OutlinedTextField(
            value = draft.dressCode,
            onValueChange = { v -> onUpdateDraft { it.copy(dressCode = v) } },
            label = { Text("Dress code") },
            singleLine = false,
            maxLines = 2,
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .then(focusModifier)
                .testTag("check_field_dress_code"),
        )
    }
    Spacer(modifier = Modifier.height(10.dp))
    FocusableFieldGroup { focusModifier ->
        OutlinedTextField(
            value = draft.cost,
            onValueChange = { v -> onUpdateDraft { it.copy(cost = v) } },
            label = { Text("Cost or ticket") },
            singleLine = false,
            maxLines = 2,
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .then(focusModifier)
                .testTag("check_field_cost"),
        )
    }
    Spacer(modifier = Modifier.height(10.dp))
    FocusableFieldGroup { focusModifier ->
        OutlinedTextField(
            value = draft.contact,
            onValueChange = { v -> onUpdateDraft { it.copy(contact = v) } },
            label = { Text("Contact phone") },
            singleLine = false,
            maxLines = 2,
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .then(focusModifier)
                .testTag("check_field_contact"),
        )
    }
    Spacer(modifier = Modifier.height(10.dp))
    FocusableFieldGroup { focusModifier ->
        OutlinedTextField(
            value = draft.link,
            onValueChange = { v -> onUpdateDraft { it.copy(link = v) } },
            label = { Text("Website or RSVP link") },
            singleLine = false,
            maxLines = 2,
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .then(focusModifier)
                .testTag("check_field_link"),
        )
    }
}
