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
import com.example.data.ai.GeminiRequestCoordinator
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
import com.example.data.prefs.ReminderStyle
import com.example.data.prefs.SecureKeyMasker
import com.example.data.prefs.SecureKeyStore
import com.example.data.prefs.UserPreferences
import com.example.domain.ClashDetector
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
import com.example.workers.WaitingQueueProcessor
import com.example.workers.WaitingQueueScheduler
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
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
        val isRateLimited: Boolean = false,
        val isZeroAllowance: Boolean = false,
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

data class CheckEventSaveItem(
    val draft: ExtractedEventDraft,
    val status: EventStatus,
    val reminderDayBefore: Boolean,
    val reminderTwoHours: Boolean,
    val reminderThirtyMins: Boolean,
    val reminderMorningOf: Boolean,
    val customReminderEpochMillis: Long?,
    val ringLikeAlarm: Boolean = true,
)

data class WaitingItemFailure(
    val shortReason: String,
    val isRateLimited: Boolean = false,
    val isZeroAllowance: Boolean = false,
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

    private val _rawExternalBusySlots = MutableStateFlow<List<ExternalBusySlot>>(emptyList())
    val externalBusySlots: StateFlow<List<ExternalBusySlot>> = combine(
        _rawExternalBusySlots,
        events,
    ) { rawSlots, currentEvents ->
        ClashDetector.filterOutDatewiseCopies(rawSlots, currentEvents)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val _writableCalendars = MutableStateFlow<List<DeviceCalendarOption>>(emptyList())
    val writableCalendars: StateFlow<List<DeviceCalendarOption>> = _writableCalendars.asStateFlow()

    private val _navigateToCheckTrigger = MutableStateFlow(0)
    val navigateToCheckTrigger: StateFlow<Int> = _navigateToCheckTrigger.asStateFlow()

    private val _isReadingBusy = MutableStateFlow(false)
    val isReadingBusy: StateFlow<Boolean> = _isReadingBusy.asStateFlow()

    private val _isReadingAllWaiting = MutableStateFlow(false)
    val isReadingAllWaiting: StateFlow<Boolean> = _isReadingAllWaiting.asStateFlow()

    private val _activeReadingWaitingId = MutableStateFlow<Long?>(null)
    val activeReadingWaitingId: StateFlow<Long?> = _activeReadingWaitingId.asStateFlow()

    private val _waitingItemFailures = MutableStateFlow<Map<Long, WaitingItemFailure>>(emptyMap())
    val waitingItemFailures: StateFlow<Map<Long, WaitingItemFailure>> = _waitingItemFailures.asStateFlow()

    private val _rateLimitCooldownSeconds = MutableStateFlow(0)
    val rateLimitCooldownSeconds: StateFlow<Int> = _rateLimitCooldownSeconds.asStateFlow()

    private val isForegroundReading = AtomicBoolean(false)
    private val isCheckingKey = AtomicBoolean(false)
    private val calendarSyncMutex = Mutex()

    private val connectivityManager =
        appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager

    private val wasOffline = AtomicBoolean(!isNetworkConnected())

    private val networkCallback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            if (wasOffline.compareAndSet(true, false)) {
                viewModelScope.launch {
                    WaitingQueueProcessor.processOnceWhenOnline(appContext)
                }
            }
        }

        override fun onLost(network: Network) {
            if (!isNetworkConnected()) {
                wasOffline.set(true)
            }
        }

        override fun onUnavailable() {
            wasOffline.set(true)
        }
    }

    init {
        GeminiRequestCoordinator.initFromStore(secureKeyStore)
        _rateLimitCooldownSeconds.value = GeminiRequestCoordinator.remainingCooldownSeconds()
        viewModelScope.launch {
            GeminiRequestCoordinator.cooldownUntilEpochMs.collectLatest { untilMs ->
                while (true) {
                    val remaining = GeminiRequestCoordinator.remainingCooldownSeconds()
                    _rateLimitCooldownSeconds.value = remaining
                    if (remaining <= 0 || untilMs <= System.currentTimeMillis()) {
                        _rateLimitCooldownSeconds.value = 0
                        break
                    }
                    delay(500L)
                }
            }
        }

        reminderScheduler.ensureNotificationChannels()
        placeEngine.ensurePlaceNotificationChannel()
        if (placeRemindersSupported) {
            PlaceSafetyCheckWorker.schedulePeriodicSafetyCheck(appContext)
        }
        runCatching { connectivityManager.registerDefaultNetworkCallback(networkCallback) }
        refreshPhoneCalendarSyncOnResume()
        refreshWritableCalendarsIfAllowed()
        refreshPlaceReadiness()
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
        val previous = secureKeyStore.getSavedKey()
        secureKeyStore.saveKey(cleaned)
        if (cleaned != previous) {
            GeminiRequestCoordinator.clearCooldown(secureKeyStore)
        }
        _maskedSavedReadingKey.value = secureKeyStore.getMaskedSavedKey()
        _keyCheckState.value = KeyCheckUiState.Idle
    }

    fun checkReadingKey(inputKey: String) {
        if (!isCheckingKey.compareAndSet(false, true)) return
        _keyCheckState.value = KeyCheckUiState.Checking
        viewModelScope.launch {
            try {
                val cleanedInput = SecureKeyMasker.cleanKey(inputKey)
                if (cleanedInput.isNotEmpty()) {
                    val previous = secureKeyStore.getSavedKey()
                    secureKeyStore.saveKey(cleanedInput)
                    if (cleanedInput != previous) {
                        GeminiRequestCoordinator.clearCooldown(secureKeyStore)
                    }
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

                val outcome = flyerReader.testApiKey(keyToCheck)
                _keyCheckState.value = when (outcome) {
                    KeyCheckResult.Valid -> KeyCheckUiState.Success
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
            } finally {
                isCheckingKey.set(false)
            }
        }
    }

    fun removeReadingKey() {
        secureKeyStore.clearKey()
        GeminiRequestCoordinator.clearCooldown(secureKeyStore)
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
            syncPhoneCalendarLinksAndRefresh()
        }
    }

    fun setAddEventsToPhoneCalendar(enabled: Boolean) {
        viewModelScope.launch {
            prefsRepo.setAddEventsToPhoneCalendar(enabled)
            if (enabled) {
                refreshWritableCalendars()
                syncPhoneCalendarLinksAndRefresh(forceTidyUp = true)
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
            syncPhoneCalendarLinksAndRefresh()
        }
    }

    fun refreshPhoneCalendarSyncOnResume() {
        viewModelScope.launch {
            syncPhoneCalendarLinksAndRefresh()
        }
    }

    private suspend fun syncPhoneCalendarLinksAndRefresh(forceTidyUp: Boolean = false) {
        calendarSyncMutex.withLock {
            val prefs = prefsRepo.getCurrentPreferences()
            val hasRead = phoneCalendarBridge.hasReadPermission()

            // Clear stale links when the user deleted a copy directly in the phone calendar app.
            // Never automatically recreate a copy that the user deleted.
            if (hasRead) {
                val allEvents = scheduleRepo.getAllEventsOnce()
                for (ev in allEvents) {
                    val calId = ev.linkedCalendarEventId ?: continue
                    if (!phoneCalendarBridge.eventExists(calId)) {
                        scheduleRepo.updateCalendarLink(ev.id, null, null)
                    }
                }
            }

            // One-time tidy up (on next start after update, and whenever "Add my events" is turned on).
            // Only links existing Datewise events to matching phone calendar copies; never creates or deletes.
            if (hasRead && (!prefs.calendarLinkTidyDone || forceTidyUp)) {
                val allEvents = scheduleRepo.getAllEventsOnce()
                val unlinked = allEvents.filter { it.linkedCalendarEventId == null }
                if (unlinked.isNotEmpty()) {
                    val dates = unlinked.mapNotNull { DateTimeFormatting.parseLocalDate(it.startDate) }
                    val minDate = dates.minOrNull()?.minusDays(7) ?: LocalDate.now().minusMonths(1)
                    val maxDate = dates.maxOrNull()?.plusDays(7) ?: LocalDate.now().plusMonths(6)
                    val rawSlots = phoneCalendarBridge.loadBusySlotsForRange(minDate, maxDate)

                    val claimedCalendarIds = allEvents.mapNotNull { it.linkedCalendarEventId }.toMutableSet()
                    for (ev in unlinked) {
                        val availableSlots = rawSlots.filter {
                            it.calendarEventId != null && it.calendarEventId !in claimedCalendarIds
                        }
                        val matched = ClashDetector.findMatchingPhoneCalendarCopy(ev, availableSlots)
                        val matchedId = matched?.calendarEventId
                        if (matchedId != null) {
                            claimedCalendarIds.add(matchedId)
                            scheduleRepo.updateCalendarLink(
                                id = ev.id,
                                calendarEventId = matchedId,
                                phoneCalendarId = matched.calendarId,
                            )
                        }
                    }
                }
                if (!prefs.calendarLinkTidyDone) {
                    prefsRepo.setCalendarLinkTidyDone(true)
                }
            }

            if (prefs.checkPhoneCalendarForClashes && hasRead) {
                val today = LocalDate.now()
                _rawExternalBusySlots.value = phoneCalendarBridge.loadBusySlotsForRange(
                    startDate = today.minusMonths(1),
                    endDate = today.plusMonths(6),
                )
            } else {
                _rawExternalBusySlots.value = emptyList()
            }
        }
    }

    fun setReminderStyle(style: ReminderStyle) {
        viewModelScope.launch { prefsRepo.setReminderStyle(style) }
    }

    fun setAlarmSound(uri: String, name: String) {
        viewModelScope.launch { prefsRepo.setAlarmSound(uri, name) }
    }

    fun setAlarmGradualVolume(enabled: Boolean) {
        viewModelScope.launch { prefsRepo.setAlarmGradualVolume(enabled) }
    }

    fun setAlarmVibrate(enabled: Boolean) {
        viewModelScope.launch { prefsRepo.setAlarmVibrate(enabled) }
    }

    fun setAlarmSnoozeMinutes(minutes: Int) {
        viewModelScope.launch { prefsRepo.setAlarmSnoozeMinutes(minutes) }
    }

    fun setAlarmRingAgainIfMissed(enabled: Boolean) {
        viewModelScope.launch { prefsRepo.setAlarmRingAgainIfMissed(enabled) }
    }

    fun triggerTestAlarm() {
        reminderScheduler.scheduleTestAlarmInTenSeconds()
        showNotice(appContext.getString(R.string.alarm_test_scheduled))
    }

    fun triggerTestReminder() {
        triggerTestAlarm()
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
        if (!isForegroundReading.compareAndSet(false, true)) return
        _isReadingBusy.value = true
        viewModelScope.launch {
            try {
                val savedPath = imageStore.saveOriginalFromUri(uri)
                if (savedPath == null) {
                    val diag = ReadingDiagnostics(
                        step = ReadingStep.READING_FLYER.label,
                        responseCode = "image_error",
                        modelName = DatewiseAiConfig.MODEL_NAME,
                    )
                    _readingState.value = ReadingUiState.Error(
                        message = appContext.getString(R.string.error_bad_reply),
                        diagnosticsText = diag.toPlainText(),
                    )
                    return@launch
                }
                readFlyerInternal(savedPath, fromWaitingItemId = null)
            } finally {
                _isReadingBusy.value = false
                isForegroundReading.set(false)
            }
        }
    }

    fun readFlyerFromPath(flyerPath: String, fromWaitingItemId: Long? = null) {
        if (!isForegroundReading.compareAndSet(false, true)) return
        _isReadingBusy.value = true
        viewModelScope.launch {
            try {
                readFlyerInternal(flyerPath, fromWaitingItemId = fromWaitingItemId)
            } finally {
                _isReadingBusy.value = false
                isForegroundReading.set(false)
            }
        }
    }

    private suspend fun readFlyerInternal(flyerPath: String, fromWaitingItemId: Long?) {
        if (!flyerReader.hasEffectiveKey()) {
            _readingState.value = ReadingUiState.Error(
                message = appContext.getString(R.string.error_not_set_up),
                retryFlyerPath = null,
                retryMessageText = null,
                fromWaitingItemId = fromWaitingItemId,
                isKeyMissing = true,
            )
            return
        }

        if (!isNetworkConnected()) {
            wasOffline.set(true)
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
            return
        }

        val cooldown = GeminiRequestCoordinator.remainingCooldownSeconds()
        if (cooldown > 0) {
            val prevError = _readingState.value as? ReadingUiState.Error
            _readingState.value = ReadingUiState.Error(
                message = formatCountdownMessage(cooldown),
                diagnosticsText = prevError?.diagnosticsText,
                retryFlyerPath = flyerPath,
                retryMessageText = null,
                fromWaitingItemId = fromWaitingItemId,
                isRateLimited = true,
                isZeroAllowance = prevError?.isZeroAllowance == true,
            )
            return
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

    fun readMessageText(text: String, fromWaitingItemId: Long? = null) {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return
        if (!isForegroundReading.compareAndSet(false, true)) return
        _isReadingBusy.value = true

        viewModelScope.launch {
            try {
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
                    wasOffline.set(true)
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

                val cooldown = GeminiRequestCoordinator.remainingCooldownSeconds()
                if (cooldown > 0) {
                    val prevError = _readingState.value as? ReadingUiState.Error
                    _readingState.value = ReadingUiState.Error(
                        message = formatCountdownMessage(cooldown),
                        diagnosticsText = prevError?.diagnosticsText,
                        retryFlyerPath = null,
                        retryMessageText = trimmed,
                        fromWaitingItemId = fromWaitingItemId,
                        isRateLimited = true,
                        isZeroAllowance = prevError?.isZeroAllowance == true,
                    )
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
            } finally {
                _isReadingBusy.value = false
                isForegroundReading.set(false)
            }
        }
    }

    fun keepFailedInputForLater(
        flyerPath: String?,
        messageText: String?,
        existingWaitingItemId: Long? = null,
    ) {
        val currentError = _readingState.value as? ReadingUiState.Error
        viewModelScope.launch {
            var targetId = existingWaitingItemId
            if (targetId == null) {
                if (flyerPath != null) {
                    targetId = scheduleRepo.enqueueWaiting(
                        WaitingItemEntity(
                            kind = WaitingKind.FLYER.name,
                            flyerPath = flyerPath,
                            status = WaitingStatus.WAITING.name,
                        ),
                    )
                } else if (!messageText.isNullOrBlank()) {
                    targetId = scheduleRepo.enqueueWaiting(
                        WaitingItemEntity(
                            kind = WaitingKind.MESSAGE.name,
                            rawText = messageText,
                            status = WaitingStatus.WAITING.name,
                        ),
                    )
                }
                if (!isNetworkConnected()) {
                    wasOffline.set(true)
                    WaitingQueueScheduler.enqueueWhenOnline(appContext)
                }
            }
            if (targetId != null && currentError != null && !_waitingItemFailures.value.containsKey(targetId)) {
                val failure = WaitingItemFailure(
                    shortReason = when {
                        currentError.isZeroAllowance -> appContext.getString(R.string.waiting_error_no_allowance)
                        currentError.isRateLimited -> appContext.getString(R.string.waiting_error_rate_limit)
                        currentError.isKeyMissing -> appContext.getString(R.string.waiting_error_not_set_up)
                        else -> currentError.message
                    },
                    isRateLimited = currentError.isRateLimited,
                    isZeroAllowance = currentError.isZeroAllowance,
                )
                setWaitingItemFailure(targetId, failure)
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
                return
            }
        }

        val cooldown = GeminiRequestCoordinator.remainingCooldownSeconds()
        if (cooldown > 0) {
            showNotice(formatCountdownMessage(cooldown))
            return
        }

        if (!isNetworkConnected()) {
            showNotice(appContext.getString(R.string.error_no_internet))
            return
        }

        if (item.waitingKind == WaitingKind.FLYER && item.flyerPath != null) {
            readFlyerFromPath(item.flyerPath, fromWaitingItemId = item.id)
        } else if (!item.rawText.isNullOrBlank()) {
            readMessageText(item.rawText, fromWaitingItemId = item.id)
        }
    }

    fun deleteWaitingItem(id: Long) {
        clearWaitingItemFailure(id)
        viewModelScope.launch { scheduleRepo.deleteWaiting(id) }
    }

    /**
     * Reads all pending waiting items one at a time, with at least 6 seconds between items,
     * stopping immediately at the first 429 ("too many requests") or fatal error.
     */
    fun readAllWaitingItems() {
        val cooldown = GeminiRequestCoordinator.remainingCooldownSeconds()
        if (cooldown > 0) {
            showNotice(formatCountdownMessage(cooldown))
            return
        }
        if (!isNetworkConnected()) {
            showNotice(appContext.getString(R.string.error_no_internet))
            return
        }
        if (!flyerReader.hasEffectiveKey()) {
            _readingState.value = ReadingUiState.Error(
                message = appContext.getString(R.string.error_not_set_up),
                isKeyMissing = true,
            )
            return
        }
        if (!isForegroundReading.compareAndSet(false, true)) return
        _isReadingBusy.value = true
        _isReadingAllWaiting.value = true

        viewModelScope.launch {
            try {
                val pending = scheduleRepo.getPendingWaiting()
                if (pending.isEmpty()) return@launch

                for ((index, item) in pending.withIndex()) {
                    if (GeminiRequestCoordinator.remainingCooldownSeconds() > 0) {
                        break
                    }
                    if (index > 0) {
                        delay(DatewiseAiConfig.WAITING_ITEM_GAP_MS)
                        if (GeminiRequestCoordinator.remainingCooldownSeconds() > 0) {
                            break
                        }
                    }

                    _activeReadingWaitingId.value = item.id
                    clearWaitingItemFailure(item.id)

                    val outcome = when (item.waitingKind) {
                        WaitingKind.FLYER -> {
                            val path = item.flyerPath
                            if (path.isNullOrBlank()) {
                                ExtractionResult.NothingFound()
                            } else {
                                flyerReader.readFlyer(path)
                            }
                        }
                        WaitingKind.MESSAGE -> {
                            val raw = item.rawText
                            if (raw.isNullOrBlank()) {
                                ExtractionResult.NothingFound()
                            } else {
                                flyerReader.readMessage(raw)
                            }
                        }
                    }

                    when (outcome) {
                        is ExtractionResult.Success -> {
                            if (outcome.events.isNotEmpty()) {
                                scheduleRepo.updateWaiting(
                                    item.copy(
                                        status = WaitingStatus.READY.name,
                                        extractedPayload = ExtractedEventDraft.serializeList(outcome.events),
                                    ),
                                )
                                clearWaitingItemFailure(item.id)
                            } else {
                                setWaitingItemFailure(
                                    item.id,
                                    WaitingItemFailure(appContext.getString(R.string.waiting_error_nothing_found)),
                                )
                            }
                        }
                        is ExtractionResult.NothingFound -> {
                            setWaitingItemFailure(
                                item.id,
                                WaitingItemFailure(appContext.getString(R.string.waiting_error_nothing_found)),
                            )
                        }
                        ExtractionResult.NotConfigured -> {
                            setWaitingItemFailure(
                                item.id,
                                WaitingItemFailure(appContext.getString(R.string.waiting_error_not_set_up)),
                            )
                            break
                        }
                        is ExtractionResult.Failure -> {
                            setWaitingItemFailure(item.id, waitingFailureForReason(outcome.reason))
                            when (outcome.reason) {
                                ReadingFailureReason.TOO_MANY_REQUESTS,
                                ReadingFailureReason.NO_FREE_ALLOWANCE,
                                ReadingFailureReason.KEY_REJECTED,
                                ReadingFailureReason.MODEL_PROBLEM,
                                ReadingFailureReason.NO_INTERNET,
                                -> break
                                ReadingFailureReason.GOOGLE_BUSY,
                                ReadingFailureReason.UNREADABLE_REPLY,
                                ReadingFailureReason.NOTHING_FOUND,
                                -> Unit
                            }
                        }
                    }
                }
            } finally {
                _activeReadingWaitingId.value = null
                _isReadingAllWaiting.value = false
                _isReadingBusy.value = false
                isForegroundReading.set(false)
            }
        }
    }

    private fun setWaitingItemFailure(id: Long, failure: WaitingItemFailure) {
        _waitingItemFailures.value = _waitingItemFailures.value + (id to failure)
    }

    private fun clearWaitingItemFailure(id: Long) {
        if (_waitingItemFailures.value.containsKey(id)) {
            _waitingItemFailures.value = _waitingItemFailures.value - id
        }
    }

    private fun waitingFailureForReason(reason: ReadingFailureReason): WaitingItemFailure = when (reason) {
        ReadingFailureReason.TOO_MANY_REQUESTS -> WaitingItemFailure(
            shortReason = appContext.getString(R.string.waiting_error_rate_limit),
            isRateLimited = true,
        )
        ReadingFailureReason.NO_FREE_ALLOWANCE -> WaitingItemFailure(
            shortReason = appContext.getString(R.string.waiting_error_no_allowance),
            isRateLimited = true,
            isZeroAllowance = true,
        )
        ReadingFailureReason.KEY_REJECTED -> WaitingItemFailure(
            shortReason = appContext.getString(R.string.waiting_error_key_rejected),
        )
        ReadingFailureReason.MODEL_PROBLEM -> WaitingItemFailure(
            shortReason = appContext.getString(R.string.waiting_error_model_changed),
        )
        ReadingFailureReason.GOOGLE_BUSY -> WaitingItemFailure(
            shortReason = appContext.getString(R.string.waiting_error_google_busy),
        )
        ReadingFailureReason.NO_INTERNET -> WaitingItemFailure(
            shortReason = appContext.getString(R.string.waiting_error_no_internet),
        )
        ReadingFailureReason.UNREADABLE_REPLY -> WaitingItemFailure(
            shortReason = appContext.getString(R.string.waiting_error_bad_reply),
        )
        ReadingFailureReason.NOTHING_FOUND -> WaitingItemFailure(
            shortReason = appContext.getString(R.string.waiting_error_nothing_found),
        )
    }

    fun saveEventsFromCheck(
        itemsToSave: List<CheckEventSaveItem>,
        editingEventId: Long?,
        fromWaitingItemId: Long?,
        onSaved: (Long?) -> Unit,
    ) {
        viewModelScope.launch {
            val prefs = prefsRepo.getCurrentPreferences()
            var lastSavedId: Long? = null
            var savedCount = 0

            for (item in itemsToSave) {
                val draft = item.draft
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
                    status = item.status.name,
                    flyerPath = draft.flyerPath ?: existing?.flyerPath,
                    sourceType = resolvedSource,
                    reminderDayBefore = item.reminderDayBefore,
                    reminderTwoHours = item.reminderTwoHours,
                    reminderThirtyMins = item.reminderThirtyMins,
                    reminderMorningOf = item.reminderMorningOf,
                    customReminderEpochMillis = item.customReminderEpochMillis,
                    ringLikeAlarm = item.ringLikeAlarm,
                    deviceCalendarEventId = existing?.linkedCalendarEventId,
                    calendarEventId = existing?.calendarEventId ?: existing?.deviceCalendarEventId,
                    phoneCalendarId = existing?.phoneCalendarId,
                    createdAt = existing?.createdAt ?: System.currentTimeMillis(),
                )
                val savedId = scheduleRepo.saveEvent(entity)
                val persisted = entity.copy(id = savedId)
                reminderScheduler.scheduleForEvent(persisted)

                val existingCalId = existing?.linkedCalendarEventId
                if (editingEventId == null) {
                    if (prefs.addEventsToPhoneCalendar &&
                        phoneCalendarBridge.hasWritePermission() &&
                        persisted.eventStatus != EventStatus.NOT_GOING
                    ) {
                        val inserted = phoneCalendarBridge.insertEvent(persisted, prefs.selectedPhoneCalendarId)
                        if (inserted != null) {
                            scheduleRepo.updateCalendarLink(savedId, inserted.calendarEventId, inserted.calendarId)
                        }
                    }
                } else if (existingCalId != null) {
                    if (persisted.eventStatus == EventStatus.NOT_GOING) {
                        phoneCalendarBridge.deleteEvent(existingCalId)
                        scheduleRepo.updateCalendarLink(savedId, null, null)
                    } else {
                        val updated = phoneCalendarBridge.updateEvent(existingCalId, persisted)
                        if (!updated) {
                            // Never create a second copy if the copy could not be found or updated
                            scheduleRepo.updateCalendarLink(savedId, null, null)
                        }
                    }
                }
                lastSavedId = savedId
                savedCount++
            }

            if (fromWaitingItemId != null) {
                scheduleRepo.deleteWaiting(fromWaitingItemId)
            }
            _checkSession.value = null
            if (savedCount > 0) {
                syncPhoneCalendarLinksAndRefresh()
                val message = if (savedCount == 1) {
                    "1 event saved. Reminders are set."
                } else {
                    "$savedCount events saved. Reminders are set."
                }
                showNotice(message)
            }
            onSaved(lastSavedId)
        }
    }

    fun updateEventStatus(event: EventEntity, newStatus: EventStatus) {
        viewModelScope.launch {
            scheduleRepo.updateStatus(event.id, newStatus)
            val updated = event.copy(status = newStatus.name)
            reminderScheduler.scheduleForEvent(updated)
            if (newStatus == EventStatus.NOT_GOING) {
                val calId = event.linkedCalendarEventId
                if (calId != null) {
                    phoneCalendarBridge.deleteEvent(calId)
                    scheduleRepo.updateCalendarLink(event.id, null, null)
                    syncPhoneCalendarLinksAndRefresh()
                }
            }
        }
    }

    fun addEventToPhoneCalendar(event: EventEntity) {
        viewModelScope.launch {
            val fresh = scheduleRepo.getEventById(event.id) ?: return@launch
            if (fresh.linkedCalendarEventId != null) return@launch
            if (!phoneCalendarBridge.hasWritePermission()) return@launch

            if (phoneCalendarBridge.hasReadPermission()) {
                val startDate = DateTimeFormatting.parseLocalDate(fresh.startDate)
                if (startDate != null) {
                    val endDate = DateTimeFormatting.parseLocalDate(fresh.endDate) ?: startDate
                    val candidates = phoneCalendarBridge.loadBusySlotsForRange(
                        startDate = startDate.minusDays(1),
                        endDate = endDate.plusDays(1),
                    )
                    val existingCopy = ClashDetector.findMatchingPhoneCalendarCopy(fresh, candidates)
                    val existingCopyId = existingCopy?.calendarEventId
                    if (existingCopyId != null) {
                        scheduleRepo.updateCalendarLink(fresh.id, existingCopyId, existingCopy.calendarId)
                        syncPhoneCalendarLinksAndRefresh()
                        return@launch
                    }
                }
            }

            val prefs = prefsRepo.getCurrentPreferences()
            val inserted = phoneCalendarBridge.insertEvent(fresh, prefs.selectedPhoneCalendarId)
            if (inserted != null) {
                scheduleRepo.updateCalendarLink(fresh.id, inserted.calendarEventId, inserted.calendarId)
                syncPhoneCalendarLinksAndRefresh()
            } else {
                showNotice("Could not add to phone calendar.")
            }
        }
    }

    fun updateEventReminders(
        event: EventEntity,
        dayBefore: Boolean = event.reminderDayBefore,
        twoHours: Boolean = event.reminderTwoHours,
        thirtyMins: Boolean = event.reminderThirtyMins,
        morningOf: Boolean = event.reminderMorningOf,
        customEpochMillis: Long? = event.customReminderEpochMillis,
        ringLikeAlarm: Boolean = event.ringLikeAlarm,
    ) {
        viewModelScope.launch {
            val updated = event.copy(
                reminderDayBefore = dayBefore,
                reminderTwoHours = twoHours,
                reminderThirtyMins = thirtyMins,
                reminderMorningOf = morningOf,
                customReminderEpochMillis = customEpochMillis,
                ringLikeAlarm = ringLikeAlarm,
            )
            scheduleRepo.saveEvent(updated)
            reminderScheduler.scheduleForEvent(updated)
        }
    }

    fun deleteEvent(event: EventEntity) {
        viewModelScope.launch {
            reminderScheduler.cancelForEvent(event.id)
            event.linkedCalendarEventId?.let { phoneCalendarBridge.deleteEvent(it) }
            scheduleRepo.deleteEvent(event.id)
            syncPhoneCalendarLinksAndRefresh()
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

    private fun formatCountdownMessage(seconds: Int): String = if (seconds == 1) {
        appContext.getString(R.string.error_too_many_requests_countdown_one)
    } else {
        appContext.getString(R.string.error_too_many_requests_countdown, seconds)
    }

    private fun messageForFailureReason(reason: ReadingFailureReason): String = when (reason) {
        ReadingFailureReason.KEY_REJECTED -> appContext.getString(R.string.error_key_rejected)
        ReadingFailureReason.MODEL_PROBLEM -> appContext.getString(R.string.error_model_changed)
        ReadingFailureReason.TOO_MANY_REQUESTS -> appContext.getString(R.string.error_too_many_requests)
        ReadingFailureReason.NO_FREE_ALLOWANCE -> appContext.getString(R.string.error_no_free_allowance)
        ReadingFailureReason.GOOGLE_BUSY -> appContext.getString(R.string.error_google_busy)
        ReadingFailureReason.NO_INTERNET -> appContext.getString(R.string.error_no_internet)
        ReadingFailureReason.UNREADABLE_REPLY -> appContext.getString(R.string.error_bad_reply)
        ReadingFailureReason.NOTHING_FOUND -> appContext.getString(R.string.error_nothing_found)
    }

    private fun handleExtractionResult(
        result: ExtractionResult,
        flyerPath: String?,
        messageText: String?,
        fromWaitingItemId: Long? = null,
    ) {
        when (result) {
            is ExtractionResult.Success -> {
                if (fromWaitingItemId != null) {
                    clearWaitingItemFailure(fromWaitingItemId)
                }
                _readingState.value = ReadingUiState.Idle
                _checkSession.value = CheckSession(
                    drafts = result.events,
                    fromWaitingItemId = fromWaitingItemId,
                )
                _navigateToCheckTrigger.value += 1
            }
            is ExtractionResult.NothingFound -> {
                if (fromWaitingItemId != null) {
                    setWaitingItemFailure(
                        fromWaitingItemId,
                        WaitingItemFailure(appContext.getString(R.string.waiting_error_nothing_found)),
                    )
                }
                _readingState.value = ReadingUiState.Error(
                    message = appContext.getString(R.string.error_nothing_found),
                    diagnosticsText = result.diagnostics?.toPlainText(),
                    retryFlyerPath = flyerPath,
                    retryMessageText = messageText,
                    fromWaitingItemId = fromWaitingItemId,
                )
            }
            ExtractionResult.NotConfigured -> {
                if (fromWaitingItemId != null) {
                    setWaitingItemFailure(
                        fromWaitingItemId,
                        WaitingItemFailure(appContext.getString(R.string.waiting_error_not_set_up)),
                    )
                }
                _readingState.value = ReadingUiState.Error(
                    message = appContext.getString(R.string.error_not_set_up),
                    retryFlyerPath = null,
                    retryMessageText = null,
                    fromWaitingItemId = fromWaitingItemId,
                    isKeyMissing = true,
                )
            }
            is ExtractionResult.Failure -> {
                if (fromWaitingItemId != null) {
                    setWaitingItemFailure(fromWaitingItemId, waitingFailureForReason(result.reason))
                }
                val isZeroAllowance = result.reason == ReadingFailureReason.NO_FREE_ALLOWANCE
                val isRateLimited = result.reason == ReadingFailureReason.TOO_MANY_REQUESTS || isZeroAllowance
                val message = if (result.reason == ReadingFailureReason.TOO_MANY_REQUESTS) {
                    val waitSecs = result.retryAfterSeconds ?: GeminiRequestCoordinator.remainingCooldownSeconds()
                    if (waitSecs > 0) formatCountdownMessage(waitSecs) else appContext.getString(R.string.error_too_many_requests)
                } else {
                    messageForFailureReason(result.reason)
                }
                _readingState.value = ReadingUiState.Error(
                    message = message,
                    diagnosticsText = result.diagnostics.toPlainText(),
                    retryFlyerPath = flyerPath,
                    retryMessageText = messageText,
                    fromWaitingItemId = fromWaitingItemId,
                    isRateLimited = isRateLimited,
                    isZeroAllowance = isZeroAllowance,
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
