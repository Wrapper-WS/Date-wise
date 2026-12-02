package com.example.ui

import android.app.Application
import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.R
import com.example.data.ai.DatewiseAiConfig
import com.example.data.ai.ExtractedEventDraft
import com.example.data.ai.ExtractionResult
import com.example.data.ai.FlyerImageStore
import com.example.data.ai.FlyerReaderRepository
import com.example.data.ai.GeminiApiFlyerReaderRepository
import com.example.data.ai.KeyCheckResult
import com.example.data.ai.ReadingDiagnostics
import com.example.data.ai.ReadingFailureReason
import com.example.data.ai.ReadingStep
import com.example.data.local.DatewiseDatabase
import com.example.data.local.EventEntity
import com.example.data.local.EventSourceType
import com.example.data.local.EventStatus
import com.example.data.local.LocalScheduleRepository
import com.example.data.local.PlaceFrequency
import com.example.data.local.PlaceReminderEntity
import com.example.data.local.PlaceStatus
import com.example.data.local.PlaceTrigger
import com.example.data.local.SavedPlaceEntity
import com.example.data.local.WaitingItemEntity
import com.example.data.local.WaitingKind
import com.example.data.local.WaitingStatus
import com.example.data.prefs.PreferencesRepository
import com.example.data.prefs.SecureKeyMasker
import com.example.data.prefs.SecureKeyStore
import com.example.data.prefs.UserPreferences
import com.example.domain.DateTimeFormatting
import com.example.domain.ExternalBusySlot
import com.example.places.GoogleMapsLinkParser
import com.example.places.PlaceGeofenceEngine
import com.example.places.PlaceReadinessState
import com.example.places.PlaceRuleEvaluator
import com.example.places.PlaceSafetyCheckWorker
import com.example.reminders.DeviceCalendarOption
import com.example.reminders.PhoneCalendarBridge
import com.example.reminders.ReminderScheduler
import com.example.ui.screens.PlaceEditorSeed
import com.example.ui.theme.ThemeMode
import com.example.workers.WaitingQueueScheduler
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.util.concurrent.atomic.AtomicBoolean

sealed interface ReadingUiState {
    data object Idle : ReadingUiState
    data class Loading(val label: String, val flyerPath: String? = null) : ReadingUiState
    data class Error(
        val message: String,
        val diagnosticsText: String? = null,
        val retryFlyerPath: String? = null,
        val retryMessageText: String? = null,
        val fromWaitingItemId: Long? = null,
        val isKeyMissing: Boolean = false,
    ) : ReadingUiState
}

sealed interface KeyCheckUiState {
    data object Idle : KeyCheckUiState
    data object Checking : KeyCheckUiState
    data object Success : KeyCheckUiState
    data class Failed(
        val message: String,
        val diagnosticsText: String? = null,
    ) : KeyCheckUiState
    data class Offline(
        val diagnosticsText: String? = null,
    ) : KeyCheckUiState
}

data class CheckSession(
    val drafts: List<ExtractedEventDraft> = emptyList(),
    val editingEventId: Long? = null,
    val fromWaitingItemId: Long? = null,
    val isManualEntry: Boolean = false,
)

class DatewiseViewModel(application: Application) : AndroidViewModel(application) {

    private val appContext = application.applicationContext
    private val db = DatewiseDatabase.getInstance(appContext)
    private val scheduleRepo = LocalScheduleRepository(
        db.eventDao(),
        db.waitingItemDao(),
        db.placeReminderDao(),
        db.savedPlaceDao(),
    )
    private val prefsRepo = PreferencesRepository(appContext)
    private val secureKeyStore = SecureKeyStore(appContext)
    val imageStore = FlyerImageStore(appContext)
    private val flyerReader: FlyerReaderRepository = GeminiApiFlyerReaderRepository(imageStore, secureKeyStore)
    val reminderScheduler = ReminderScheduler(appContext)
    val phoneCalendarBridge = PhoneCalendarBridge(appContext)
    val placeEngine = PlaceGeofenceEngine(appContext)
    val placeRemindersSupported: Boolean = placeEngine.isPlayServicesAvailable()

    val events: StateFlow<List<EventEntity>> = scheduleRepo.allEvents
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val waitingItems: StateFlow<List<WaitingItemEntity>> = scheduleRepo.waitingItems
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val placeReminders: StateFlow<List<PlaceReminderEntity>> = (scheduleRepo.placeReminders ?: emptyFlow())
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val savedPlaces: StateFlow<List<SavedPlaceEntity>> = (scheduleRepo.savedPlaces ?: emptyFlow())
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val preferences: StateFlow<UserPreferences> = prefsRepo.preferences
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), UserPreferences())

    private val _readingState = MutableStateFlow<ReadingUiState>(ReadingUiState.Idle)
    val readingState: StateFlow<ReadingUiState> = _readingState.asStateFlow()

    private val _maskedSavedReadingKey = MutableStateFlow(secureKeyStore.getMaskedSavedKey())
    val maskedSavedReadingKey: StateFlow<String> = _maskedSavedReadingKey.asStateFlow()

    private val _keyCheckState = MutableStateFlow<KeyCheckUiState>(KeyCheckUiState.Idle)
    val keyCheckState: StateFlow<KeyCheckUiState> = _keyCheckState.asStateFlow()

    private val _checkSession = MutableStateFlow<CheckSession?>(null)
    val checkSession: StateFlow<CheckSession?> = _checkSession.asStateFlow()

    private val _placeEditorSeed = MutableStateFlow<PlaceEditorSeed?>(null)
    val placeEditorSeed: StateFlow<PlaceEditorSeed?> = _placeEditorSeed.asStateFlow()

    private val _navigateToPlaceEditorTrigger = MutableStateFlow(0)
    val navigateToPlaceEditorTrigger: StateFlow<Int> = _navigateToPlaceEditorTrigger.asStateFlow()

    private val _placeReadiness = MutableStateFlow(
        PlaceReadinessState(
            playServicesAvailable = placeRemindersSupported,
            locationEnabled = placeEngine.isLocationEnabled(),
            foregroundLocationGranted = placeEngine.hasForegroundLocationPermission(),
            backgroundLocationGranted = placeEngine.hasBackgroundLocationPermission(),
            notificationsGranted = placeEngine.hasNotificationPermission(),
            batteryUnrestricted = reminderScheduler.isIgnoringBatteryOptimizations(),
            waitingCount = 0,
        ),
    )
    val placeReadiness: StateFlow<PlaceReadinessState> = _placeReadiness.asStateFlow()

    private val _snackbarMessage = MutableStateFlow<String?>(null)
    val snackbarMessage: StateFlow<String?> = _snackbarMessage.asStateFlow()

    private val _externalBusySlots = MutableStateFlow<List<ExternalBusySlot>>(emptyList())
    val externalBusySlots: StateFlow<List<ExternalBusySlot>> = _externalBusySlots.asStateFlow()

    private val _writableCalendars = MutableStateFlow<List<DeviceCalendarOption>>(emptyList())
    val writableCalendars: StateFlow<List<DeviceCalendarOption>> = _writableCalendars.asStateFlow()

    private val _navigateToCheckTrigger = MutableStateFlow(0)
    val navigateToCheckTrigger: StateFlow<Int> = _navigateToCheckTrigger.asStateFlow()

    private val isProcessingQueue = AtomicBoolean(false)

    private val connectivityManager =
        appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager

    private val networkCallback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            processPendingWaitingQueue()
        }
    }

    init {
        reminderScheduler.ensureNotificationChannels()
        placeEngine.ensurePlaceNotificationChannel()
        if (placeRemindersSupported) {
            PlaceSafetyCheckWorker.schedulePeriodicSafetyCheck(appContext)
        }
        runCatching { connectivityManager.registerDefaultNetworkCallback(networkCallback) }
        refreshExternalCalendarIfEnabled()
        refreshWritableCalendarsIfAllowed()
        refreshPlaceReadiness()
        processPendingWaitingQueue()
    }

    override fun onCleared() {
        super.onCleared()
        runCatching { connectivityManager.unregisterNetworkCallback(networkCallback) }
    }

    fun clearSnackbar() {
        _snackbarMessage.value = null
    }

    fun showNotice(message: String) {
        _snackbarMessage.value = message
    }

    fun dismissReadingError() {
        _readingState.value = ReadingUiState.Idle
    }

    fun saveReadingKey(rawKey: String) {
        val cleaned = SecureKeyMasker.cleanKey(rawKey)
        if (cleaned.isEmpty()) return
        secureKeyStore.saveKey(cleaned)
        _maskedSavedReadingKey.value = secureKeyStore.getMaskedSavedKey()
        _keyCheckState.value = KeyCheckUiState.Idle
        processPendingWaitingQueue()
    }

    fun checkReadingKey(inputKey: String) {
        viewModelScope.launch {
            val cleanedInput = SecureKeyMasker.cleanKey(inputKey)
            if (cleanedInput.isNotEmpty()) {
                secureKeyStore.saveKey(cleanedInput)
                _maskedSavedReadingKey.value = secureKeyStore.getMaskedSavedKey()
            }

            if (!isNetworkConnected()) {
                val diag = ReadingDiagnostics(
                    step = ReadingStep.CHECKING_KEY.label,
                    responseCode = "offline",
                )
                _keyCheckState.value = KeyCheckUiState.Offline(diag.toPlainText())
                return@launch
            }

            val keyToCheck = DatewiseAiConfig.resolvedApiKey(secureKeyStore.getSavedKey())
            if (keyToCheck.isEmpty()) {
                val diag = ReadingDiagnostics(
                    step = ReadingStep.CHECKING_KEY.label,
                    responseCode = "empty_key",
                )
                _keyCheckState.value = KeyCheckUiState.Failed(
                    message = appContext.getString(R.string.settings_key_failed),
                    diagnosticsText = diag.toPlainText(),
                )
                return@launch
            }

            _keyCheckState.value = KeyCheckUiState.Checking
            val outcome = flyerReader.testApiKey(keyToCheck)
            _keyCheckState.value = when (outcome) {
                KeyCheckResult.Valid -> {
                    processPendingWaitingQueue()
                    KeyCheckUiState.Success
                }
                is KeyCheckResult.Rejected -> KeyCheckUiState.Failed(
                    message = appContext.getString(R.string.settings_key_failed),
                    diagnosticsText = outcome.diagnostics.toPlainText(),
                )
                is KeyCheckResult.Offline -> KeyCheckUiState.Offline(
                    diagnosticsText = outcome.diagnostics.toPlainText(),
                )
                is KeyCheckResult.TemporaryError -> KeyCheckUiState.Failed(
                    message = messageForFailureReason(outcome.reason),
                    diagnosticsText = outcome.diagnostics.toPlainText(),
                )
            }
        }
    }

    fun removeReadingKey() {
        secureKeyStore.clearKey()
        _maskedSavedReadingKey.value = ""
        _keyCheckState.value = KeyCheckUiState.Idle
        showNotice(appContext.getString(R.string.settings_key_removed))
    }

    fun completeOnboarding() {
        viewModelScope.launch {
            prefsRepo.setOnboardingCompleted(true)
        }
    }

    fun setThemeMode(mode: ThemeMode) {
        viewModelScope.launch { prefsRepo.setThemeMode(mode) }
    }

    fun setDefaultReminders(
        dayBefore: Boolean,
        twoHours: Boolean,
        thirtyMins: Boolean,
        morningOf: Boolean,
    ) {
        viewModelScope.launch {
            prefsRepo.setDefaultReminders(dayBefore, twoHours, thirtyMins, morningOf)
        }
    }

    fun setMorningSummaryEnabled(enabled: Boolean) {
        viewModelScope.launch {
            prefsRepo.setMorningSummaryEnabled(enabled)
            reminderScheduler.syncSummaryAlarms(prefsRepo.getCurrentPreferences())
        }
    }

    fun setSundayLookAheadEnabled(enabled: Boolean) {
        viewModelScope.launch {
            prefsRepo.setSundayLookAheadEnabled(enabled)
            reminderScheduler.syncSummaryAlarms(prefsRepo.getCurrentPreferences())
        }
    }

    fun setTightGapMinutes(minutes: Int) {
        viewModelScope.launch { prefsRepo.setTightGapMinutes(minutes) }
    }

    fun setCheckPhoneCalendarForClashes(enabled: Boolean) {
        viewModelScope.launch {
            prefsRepo.setCheckPhoneCalendarForClashes(enabled)
            if (enabled) {
                refreshExternalCalendarSlots()
            } else {
                _externalBusySlots.value = emptyList()
            }
        }
    }

    fun setAddEventsToPhoneCalendar(enabled: Boolean) {
        viewModelScope.launch {
            prefsRepo.setAddEventsToPhoneCalendar(enabled)
            if (enabled) {
                refreshWritableCalendars()
            }
        }
    }

    fun setSelectedPhoneCalendar(id: Long, name: String) {
        viewModelScope.launch {
            prefsRepo.setSelectedPhoneCalendar(id, name)
        }
    }

    fun refreshWritableCalendarsIfAllowed() {
        viewModelScope.launch {
            if (phoneCalendarBridge.hasWritePermission()) {
                refreshWritableCalendars()
            }
        }
    }

    private suspend fun refreshWritableCalendars() {
        val options = phoneCalendarBridge.getWritableCalendars()
        _writableCalendars.value = options
        val prefs = prefsRepo.getCurrentPreferences()
        if (options.isNotEmpty() && (prefs.selectedPhoneCalendarId == null || options.none { it.id == prefs.selectedPhoneCalendarId })) {
            val defaultCalendar = options.first()
            prefsRepo.setSelectedPhoneCalendar(defaultCalendar.id, defaultCalendar.displayName)
        }
    }

    fun refreshExternalCalendarIfEnabled() {
        viewModelScope.launch {
            val prefs = prefsRepo.getCurrentPreferences()
            if (prefs.checkPhoneCalendarForClashes && phoneCalendarBridge.hasReadPermission()) {
                refreshExternalCalendarSlots()
            }
        }
    }

    private suspend fun refreshExternalCalendarSlots() {
        val today = LocalDate.now()
        _externalBusySlots.value = phoneCalendarBridge.loadBusySlotsForRange(
            startDate = today.minusMonths(1),
            endDate = today.plusMonths(6),
        )
    }

    fun triggerTestReminder() {
        reminderScheduler.scheduleOneMinuteTestReminder()
        showNotice(appContext.getString(R.string.test_reminder_scheduled))
    }

    fun startManualEntry(prefillDate: LocalDate? = null) {
        val draft = ExtractedEventDraft(
            startDate = prefillDate?.toString().orEmpty(),
            startTime = "18:00",
        )
        _checkSession.value = CheckSession(
            drafts = listOf(draft),
            isManualEntry = true,
        )
        _navigateToCheckTrigger.value += 1
    }

    fun startEditEvent(event: EventEntity) {
        val draft = ExtractedEventDraft(
            title = event.title,
            organizer = event.organizer,
            startDate = event.startDate,
            startTime = event.startTime,
            endDate = event.endDate,
            endTime = event.endTime,
            allDay = event.allDay,
            venue = event.venue,
            address = event.address,
            dressCode = event.dressCode,
            cost = event.cost,
            contact = event.contact,
            link = event.link,
            notes = event.notes,
            summary = event.summary,
            flyerPath = event.flyerPath,
        )
        _checkSession.value = CheckSession(
            drafts = listOf(draft),
            editingEventId = event.id,
        )
        _navigateToCheckTrigger.value += 1
    }

    fun handleIncomingFlyerUri(uri: Uri) {
        viewModelScope.launch {
            val savedPath = imageStore.saveOriginalFromUri(uri)
            if (savedPath == null) {
                val diag = ReadingDiagnostics(
                    step = ReadingStep.READING_FLYER.label,
                    responseCode = "image_error",
                    modelName = secureKeyStore.getSavedModelName(DatewiseAiConfig.MODEL_NAME),
                )
                _readingState.value = ReadingUiState.Error(
                    message = appContext.getString(R.string.error_bad_reply),
                    diagnosticsText = diag.toPlainText(),
                )
                return@launch
            }
            readFlyerFromPath(savedPath)
        }
    }

    fun readFlyerFromPath(flyerPath: String, fromWaitingItemId: Long? = null) {
        viewModelScope.launch {
            if (!flyerReader.hasEffectiveKey()) {
                _readingState.value = ReadingUiState.Error(
                    message = appContext.getString(R.string.error_not_set_up),
                    retryFlyerPath = null,
                    retryMessageText = null,
                    fromWaitingItemId = fromWaitingItemId,
                    isKeyMissing = true,
                )
                return@launch
            }

            if (!isNetworkConnected()) {
                if (fromWaitingItemId == null) {
                    scheduleRepo.enqueueWaiting(
                        WaitingItemEntity(
                            kind = WaitingKind.FLYER.name,
                            flyerPath = flyerPath,
                            status = WaitingStatus.WAITING.name,
                        ),
                    )
                }
                WaitingQueueScheduler.enqueueWhenOnline(appContext)
                _readingState.value = ReadingUiState.Idle
                showNotice(appContext.getString(R.string.offline_notice))
                return@launch
            }

            _readingState.value = ReadingUiState.Loading(
                label = appContext.getString(R.string.reading_flyer),
                flyerPath = flyerPath,
            )
            val result = flyerReader.readFlyer(flyerPath)
            handleExtractionResult(
                result = result,
                flyerPath = flyerPath,
                messageText = null,
                fromWaitingItemId = fromWaitingItemId,
            )
        }
    }

    fun readMessageText(text: String, fromWaitingItemId: Long? = null) {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return

        viewModelScope.launch {
            if (!flyerReader.hasEffectiveKey()) {
                _readingState.value = ReadingUiState.Error(
                    message = appContext.getString(R.string.error_not_set_up),
                    retryFlyerPath = null,
                    retryMessageText = null,
                    fromWaitingItemId = fromWaitingItemId,
                    isKeyMissing = true,
                )
                return@launch
            }

            if (!isNetworkConnected()) {
                if (fromWaitingItemId == null) {
                    scheduleRepo.enqueueWaiting(
                        WaitingItemEntity(
                            kind = WaitingKind.MESSAGE.name,
                            rawText = trimmed,
                            status = WaitingStatus.WAITING.name,
                        ),
                    )
                }
                WaitingQueueScheduler.enqueueWhenOnline(appContext)
                _readingState.value = ReadingUiState.Idle
                showNotice(appContext.getString(R.string.offline_notice))
                return@launch
            }

            _readingState.value = ReadingUiState.Loading(appContext.getString(R.string.reading_message))
            val result = flyerReader.readMessage(trimmed)
            handleExtractionResult(
                result = result,
                flyerPath = null,
                messageText = trimmed,
                fromWaitingItemId = fromWaitingItemId,
            )
        }
    }

    fun keepFailedInputForLater(
        flyerPath: String?,
        messageText: String?,
        existingWaitingItemId: Long? = null,
    ) {
        viewModelScope.launch {
            if (existingWaitingItemId == null) {
                if (flyerPath != null) {
                    scheduleRepo.enqueueWaiting(
                        WaitingItemEntity(
                            kind = WaitingKind.FLYER.name,
                            flyerPath = flyerPath,
                            status = WaitingStatus.WAITING.name,
                        ),
                    )
                    WaitingQueueScheduler.enqueueWhenOnline(appContext)
                } else if (!messageText.isNullOrBlank()) {
                    scheduleRepo.enqueueWaiting(
                        WaitingItemEntity(
                            kind = WaitingKind.MESSAGE.name,
                            rawText = messageText,
                            status = WaitingStatus.WAITING.name,
                        ),
                    )
                    WaitingQueueScheduler.enqueueWhenOnline(appContext)
                }
            }
            _readingState.value = ReadingUiState.Idle
            showNotice(appContext.getString(R.string.saved_for_later_notice))
        }
    }

    fun openNextReadyWaitingItem() {
        viewModelScope.launch {
            val readyItem = scheduleRepo.getReadyWaiting()
                .firstOrNull { !it.extractedPayload.isNullOrBlank() }
            if (readyItem != null) {
                openWaitingItem(readyItem)
            }
        }
    }

    fun startManualEntryFromWaitingItem(item: WaitingItemEntity) {
        val draft = ExtractedEventDraft(
            startTime = "18:00",
            flyerPath = item.flyerPath,
            sourceMessage = item.rawText,
        )
        _checkSession.value = CheckSession(
            drafts = listOf(draft),
            fromWaitingItemId = item.id,
            isManualEntry = true,
        )
        _navigateToCheckTrigger.value += 1
    }

    fun openWaitingItem(item: WaitingItemEntity) {
        viewModelScope.launch {
            if (item.waitingStatus == WaitingStatus.READY && !item.extractedPayload.isNullOrBlank()) {
                val drafts = ExtractedEventDraft.deserializeList(
                    payload = item.extractedPayload,
                    fallbackFlyerPath = item.flyerPath,
                    fallbackSourceMessage = item.rawText,
                )
                if (drafts.isNotEmpty()) {
                    _checkSession.value = CheckSession(
                        drafts = drafts,
                        fromWaitingItemId = item.id,
                    )
                    _navigateToCheckTrigger.value += 1
                    return@launch
                }
            }
            // Retry reading while keeping the waiting item intact until saved
            if (isNetworkConnected()) {
                if (item.waitingKind == WaitingKind.FLYER && item.flyerPath != null) {
                    readFlyerFromPath(item.flyerPath, fromWaitingItemId = item.id)
                } else if (!item.rawText.isNullOrBlank()) {
                    readMessageText(item.rawText, fromWaitingItemId = item.id)
                }
            } else {
                showNotice(appContext.getString(R.string.error_no_internet))
            }
        }
    }

    fun deleteWaitingItem(id: Long) {
        viewModelScope.launch { scheduleRepo.deleteWaiting(id) }
    }

    fun processPendingWaitingQueue() {
        viewModelScope.launch {
            val pending = scheduleRepo.getPendingWaiting()
            if (pending.isEmpty()) return@launch
            if (!isNetworkConnected()) {
                WaitingQueueScheduler.enqueueWhenOnline(appContext)
                return@launch
            }
            if (!isProcessingQueue.compareAndSet(false, true)) return@launch

            try {
                var newlyReady = 0
                for (item in pending) {
                    val result = when (item.waitingKind) {
                        WaitingKind.FLYER -> item.flyerPath?.let { path ->
                            flyerReader.readFlyer(path)
                        }
                        WaitingKind.MESSAGE -> item.rawText?.let { raw ->
                            flyerReader.readMessage(raw)
                        }
                    }
                    if (result is ExtractionResult.Success && result.events.isNotEmpty()) {
                        scheduleRepo.updateWaiting(
                            item.copy(
                                status = WaitingStatus.READY.name,
                                extractedPayload = ExtractedEventDraft.serializeList(result.events),
                            ),
                        )
                        newlyReady += 1
                    } else if (result is ExtractionResult.NotConfigured ||
                        (result is ExtractionResult.Failure &&
                            (result.reason == ReadingFailureReason.KEY_REJECTED ||
                                result.reason == ReadingFailureReason.MODEL_PROBLEM))
                    ) {
                        break
                    }
                }

                if (newlyReady > 0) {
                    reminderScheduler.postReadyWaitingNotification(newlyReady)
                }
            } finally {
                isProcessingQueue.set(false)
            }
        }
    }

    fun saveEventsFromCheck(
        draftsToSave: List<ExtractedEventDraft>,
        status: EventStatus,
        reminderDayBefore: Boolean,
        reminderTwoHours: Boolean,
        reminderThirtyMins: Boolean,
        reminderMorningOf: Boolean,
        customReminderEpochMillis: Long?,
        editingEventId: Long?,
        fromWaitingItemId: Long?,
        onSaved: (Long?) -> Unit,
    ) {
        viewModelScope.launch {
            val prefs = prefsRepo.getCurrentPreferences()
            var lastSavedId: Long? = null

            for (draft in draftsToSave) {
                if (draft.startDate.isBlank()) continue
                val existing = editingEventId?.let { scheduleRepo.getEventById(it) }
                val resolvedSource = existing?.sourceType ?: when {
                    !draft.flyerPath.isNullOrBlank() -> EventSourceType.FLYER.name
                    !draft.sourceMessage.isNullOrBlank() -> EventSourceType.MESSAGE.name
                    else -> EventSourceType.MANUAL.name
                }
                val entity = EventEntity(
                    id = editingEventId ?: 0L,
                    title = draft.title.trim().ifBlank { "Untitled event" },
                    organizer = draft.organizer.trim(),
                    startDate = draft.startDate.trim(),
                    startTime = if (draft.allDay) "" else draft.startTime.trim(),
                    endDate = draft.endDate.trim(),
                    endTime = if (draft.allDay) "" else draft.endTime.trim(),
                    allDay = draft.allDay,
                    venue = draft.venue.trim(),
                    address = draft.address.trim(),
                    dressCode = draft.dressCode.trim(),
                    cost = draft.cost.trim(),
                    contact = draft.contact.trim(),
                    link = draft.link.trim(),
                    notes = draft.notes.trim(),
                    summary = draft.summary.trim(),
                    status = status.name,
                    flyerPath = draft.flyerPath ?: existing?.flyerPath,
                    sourceType = resolvedSource,
                    reminderDayBefore = reminderDayBefore,
                    reminderTwoHours = reminderTwoHours,
                    reminderThirtyMins = reminderThirtyMins,
                    reminderMorningOf = reminderMorningOf,
                    customReminderEpochMillis = customReminderEpochMillis,
                    deviceCalendarEventId = existing?.deviceCalendarEventId,
                    createdAt = existing?.createdAt ?: System.currentTimeMillis(),
                )
                val savedId = scheduleRepo.saveEvent(entity)
                val persisted = entity.copy(id = savedId)
                reminderScheduler.scheduleForEvent(persisted)

                if (prefs.addEventsToPhoneCalendar && phoneCalendarBridge.hasWritePermission() && existing?.deviceCalendarEventId == null) {
                    val calId = phoneCalendarBridge.insertEvent(persisted, prefs.selectedPhoneCalendarId)
                    if (calId != null) {
                        scheduleRepo.updateDeviceCalendarEventId(savedId, calId)
                    }
                }
                lastSavedId = savedId
            }

            if (fromWaitingItemId != null) {
                scheduleRepo.deleteWaiting(fromWaitingItemId)
            }
            _checkSession.value = null
            onSaved(lastSavedId)
        }
    }

    fun updateEventStatus(event: EventEntity, newStatus: EventStatus) {
        viewModelScope.launch {
            scheduleRepo.updateStatus(event.id, newStatus)
            val updated = event.copy(status = newStatus.name)
            reminderScheduler.scheduleForEvent(updated)
        }
    }

    fun updateEventReminders(
        event: EventEntity,
        dayBefore: Boolean = event.reminderDayBefore,
        twoHours: Boolean = event.reminderTwoHours,
        thirtyMins: Boolean = event.reminderThirtyMins,
        morningOf: Boolean = event.reminderMorningOf,
        customEpochMillis: Long? = event.customReminderEpochMillis,
    ) {
        viewModelScope.launch {
            val updated = event.copy(
                reminderDayBefore = dayBefore,
                reminderTwoHours = twoHours,
                reminderThirtyMins = thirtyMins,
                reminderMorningOf = morningOf,
                customReminderEpochMillis = customEpochMillis,
            )
            scheduleRepo.saveEvent(updated)
            reminderScheduler.scheduleForEvent(updated)
        }
    }

    fun deleteEvent(event: EventEntity) {
        viewModelScope.launch {
            reminderScheduler.cancelForEvent(event.id)
            event.deviceCalendarEventId?.let { phoneCalendarBridge.deleteEvent(it) }
            scheduleRepo.deleteEvent(event.id)
        }
    }

    fun clearAllData() {
        viewModelScope.launch {
            val all = scheduleRepo.getAllEventsOnce()
            all.forEach { ev ->
                reminderScheduler.cancelForEvent(ev.id)
            }
            placeEngine.removeAllGeofences()
            scheduleRepo.clearAllData()
            imageStore.deleteAllFlyers()
            refreshPlaceReadiness()
            showNotice("All events and place reminders have been removed from this phone.")
        }
    }

    // ---- Place Reminders (Add-on) ----

    fun setPlaceRemindersEnabled(enabled: Boolean) {
        viewModelScope.launch {
            prefsRepo.setPlaceRemindersEnabled(enabled)
            placeEngine.syncAllActiveGeofences()
            refreshPlaceReadiness()
        }
    }

    fun setPlaceDefaultRadius(meters: Int) {
        viewModelScope.launch { prefsRepo.setPlaceDefaultRadius(meters) }
    }

    fun setPlaceCooldownHours(hours: Int) {
        viewModelScope.launch { prefsRepo.setPlaceCooldownHours(hours) }
    }

    fun setPlaceQuietHours(enabled: Boolean, startHour: Int, endHour: Int) {
        viewModelScope.launch { prefsRepo.setPlaceQuietHours(enabled, startHour, endHour) }
    }

    fun refreshPlaceReadiness() {
        viewModelScope.launch {
            val waitingCount = scheduleRepo.getActivePlaceCount()
            _placeReadiness.value = PlaceReadinessState(
                playServicesAvailable = placeEngine.isPlayServicesAvailable(),
                locationEnabled = placeEngine.isLocationEnabled(),
                foregroundLocationGranted = placeEngine.hasForegroundLocationPermission(),
                backgroundLocationGranted = placeEngine.hasBackgroundLocationPermission(),
                notificationsGranted = placeEngine.hasNotificationPermission(),
                batteryUnrestricted = reminderScheduler.isIgnoringBatteryOptimizations(),
                waitingCount = waitingCount,
            )
        }
    }

    fun startNewPlaceReminder() {
        if (!placeRemindersSupported) {
            showNotice(appContext.getString(R.string.place_no_google_services))
            return
        }
        viewModelScope.launch {
            val prefs = prefsRepo.getCurrentPreferences()
            _placeEditorSeed.value = PlaceEditorSeed(
                prefillRadiusMeters = prefs.placeDefaultRadiusMeters,
            )
            _navigateToPlaceEditorTrigger.value += 1
        }
    }

    fun startEditPlaceReminder(reminder: PlaceReminderEntity) {
        _placeEditorSeed.value = PlaceEditorSeed(editingReminder = reminder)
        _navigateToPlaceEditorTrigger.value += 1
    }

    fun startPlaceReminderFromEvent(event: EventEntity) {
        if (!placeRemindersSupported) {
            showNotice(appContext.getString(R.string.place_no_google_services))
            return
        }
        val timeText = DateTimeFormatting.formatTimeRange(event.startTime, event.endTime, event.allDay)
        val prefillNote = if (event.allDay || event.startTime.isBlank()) {
            "${event.title} today"
        } else {
            "${event.title} today at $timeText"
        }
        _placeEditorSeed.value = PlaceEditorSeed(
            prefillName = event.venue.ifBlank { event.address },
            prefillNote = prefillNote,
            prefillSearchQuery = event.placeSummary,
            prefillRadiusMeters = 300,
            linkedEventId = event.id,
            linkedFlyerPath = event.flyerPath,
        )
        _navigateToPlaceEditorTrigger.value += 1
    }

    fun handleSharedGoogleMapsText(sharedText: String) {
        if (!placeRemindersSupported) {
            showNotice(appContext.getString(R.string.place_no_google_services))
            return
        }
        viewModelScope.launch {
            val prefs = prefsRepo.getCurrentPreferences()
            val resolved = GoogleMapsLinkParser.resolveSharedText(sharedText)
            if (resolved == null || (resolved.latitude == null && resolved.name.isBlank())) {
                showNotice(appContext.getString(R.string.place_google_maps_failed))
                _placeEditorSeed.value = PlaceEditorSeed(prefillRadiusMeters = prefs.placeDefaultRadiusMeters)
            } else {
                _placeEditorSeed.value = PlaceEditorSeed(
                    prefillName = resolved.name,
                    prefillLatitude = resolved.latitude,
                    prefillLongitude = resolved.longitude,
                    prefillSearchQuery = if (resolved.latitude == null) resolved.searchQueryFallback else "",
                    prefillRadiusMeters = prefs.placeDefaultRadiusMeters,
                )
            }
            _navigateToPlaceEditorTrigger.value += 1
        }
    }

    fun savePlaceReminder(reminder: PlaceReminderEntity, onSaved: () -> Unit) {
        viewModelScope.launch {
            val existing = if (reminder.id > 0L) scheduleRepo.getPlaceReminderById(reminder.id) else null
            val wasWaiting = existing?.placeStatus == PlaceStatus.WAITING
            val wantsWaiting = reminder.placeStatus == PlaceStatus.WAITING
            if (wantsWaiting && !wasWaiting) {
                val activeCount = scheduleRepo.getActivePlaceCount()
                if (!PlaceRuleEvaluator.canAddAnotherActive(activeCount)) {
                    showNotice(appContext.getString(R.string.place_limit_reached))
                    return@launch
                }
            }
            scheduleRepo.savePlaceReminder(reminder)
            placeEngine.syncAllActiveGeofences()
            refreshPlaceReadiness()
            _placeEditorSeed.value = null
            onSaved()
        }
    }

    fun togglePlaceReminderPause(reminder: PlaceReminderEntity) {
        viewModelScope.launch {
            val nextStatus = if (reminder.placeStatus == PlaceStatus.WAITING) {
                PlaceStatus.PAUSED
            } else {
                val activeCount = scheduleRepo.getActivePlaceCount()
                if (!PlaceRuleEvaluator.canAddAnotherActive(activeCount)) {
                    showNotice(appContext.getString(R.string.place_limit_reached))
                    return@launch
                }
                PlaceStatus.WAITING
            }
            scheduleRepo.updatePlaceReminderStatus(reminder.id, nextStatus)
            placeEngine.syncAllActiveGeofences()
            refreshPlaceReadiness()
        }
    }

    fun markPlaceReminderDone(reminder: PlaceReminderEntity) {
        viewModelScope.launch {
            scheduleRepo.updatePlaceReminderStatus(reminder.id, PlaceStatus.DONE)
            placeEngine.syncAllActiveGeofences()
            refreshPlaceReadiness()
        }
    }

    fun deletePlaceReminder(id: Long) {
        viewModelScope.launch {
            scheduleRepo.deletePlaceReminder(id)
            placeEngine.syncAllActiveGeofences()
            refreshPlaceReadiness()
        }
    }

    fun saveMyPlace(name: String, latitude: Double, longitude: Double) {
        viewModelScope.launch {
            if (name.isBlank()) return@launch
            scheduleRepo.saveMyPlace(name, latitude, longitude)
            showNotice("Saved $name to My places.")
        }
    }

    fun createTestPlaceReminder() {
        viewModelScope.launch {
            val spot = placeEngine.getCurrentLocation()
            if (spot == null) {
                showNotice("Turn on location first so we can set a test place here.")
                return@launch
            }
            val activeCount = scheduleRepo.getActivePlaceCount()
            if (!PlaceRuleEvaluator.canAddAnotherActive(activeCount)) {
                showNotice(appContext.getString(R.string.place_limit_reached))
                return@launch
            }
            val testEntity = PlaceReminderEntity(
                name = "Test place",
                note = "Datewise place reminders are working.",
                latitude = spot.first,
                longitude = spot.second,
                radiusMeters = 300,
                trigger = PlaceTrigger.ARRIVE.name,
                frequency = PlaceFrequency.JUST_ONCE.name,
                status = PlaceStatus.WAITING.name,
                isTestReminder = true,
            )
            scheduleRepo.savePlaceReminder(testEntity)
            placeEngine.syncAllActiveGeofences()
            refreshPlaceReadiness()
            showNotice(appContext.getString(R.string.place_try_it_help))
        }
    }

    fun remindPlaceLater(placeId: Long, delayMinutes: Int?) {
        viewModelScope.launch {
            if (delayMinutes != null) {
                placeEngine.scheduleDelayedPlaceReminder(placeId, delayMinutes)
                val label = if (delayMinutes == 30) "30 minutes" else "1 hour"
                showNotice("We will remind you again in $label.")
            } else {
                scheduleRepo.updatePlaceReminderStatus(placeId, PlaceStatus.WAITING)
                placeEngine.syncAllActiveGeofences()
                showNotice("We will remind you when you next pass here.")
            }
        }
    }

    private fun messageForFailureReason(reason: ReadingFailureReason): String = when (reason) {
        ReadingFailureReason.KEY_REJECTED -> appContext.getString(R.string.error_key_rejected)
        ReadingFailureReason.MODEL_PROBLEM -> appContext.getString(R.string.error_model_changed)
        ReadingFailureReason.TOO_MANY_REQUESTS -> appContext.getString(R.string.error_too_many_requests)
        ReadingFailureReason.GOOGLE_BUSY -> appContext.getString(R.string.error_google_busy)
        ReadingFailureReason.NO_INTERNET -> appContext.getString(R.string.error_no_internet)
        ReadingFailureReason.UNREADABLE_REPLY -> appContext.getString(R.string.error_bad_reply)
        ReadingFailureReason.NOTHING_FOUND -> appContext.getString(R.string.error_nothing_found)
    }

    private suspend fun handleExtractionResult(
        result: ExtractionResult,
        flyerPath: String?,
        messageText: String?,
        fromWaitingItemId: Long? = null,
    ) {
        when (result) {
            is ExtractionResult.Success -> {
                _readingState.value = ReadingUiState.Idle
                _checkSession.value = CheckSession(
                    drafts = result.events,
                    fromWaitingItemId = fromWaitingItemId,
                )
                _navigateToCheckTrigger.value += 1
            }
            is ExtractionResult.NothingFound -> {
                _readingState.value = ReadingUiState.Error(
                    message = appContext.getString(R.string.error_nothing_found),
                    diagnosticsText = result.diagnostics?.toPlainText(),
                    retryFlyerPath = flyerPath,
                    retryMessageText = messageText,
                    fromWaitingItemId = fromWaitingItemId,
                )
            }
            ExtractionResult.NotConfigured -> {
                _readingState.value = ReadingUiState.Error(
                    message = appContext.getString(R.string.error_not_set_up),
                    retryFlyerPath = null,
                    retryMessageText = null,
                    fromWaitingItemId = fromWaitingItemId,
                    isKeyMissing = true,
                )
            }
            is ExtractionResult.Failure -> {
                _readingState.value = ReadingUiState.Error(
                    message = messageForFailureReason(result.reason),
                    diagnosticsText = result.diagnostics.toPlainText(),
                    retryFlyerPath = flyerPath,
                    retryMessageText = messageText,
                    fromWaitingItemId = fromWaitingItemId,
                )
            }
        }
    }

    private fun isNetworkConnected(): Boolean {
        val active = connectivityManager.activeNetwork ?: return false
        val caps = connectivityManager.getNetworkCapabilities(active) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }
}
