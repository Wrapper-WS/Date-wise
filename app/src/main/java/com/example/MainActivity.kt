package com.example

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.core.view.WindowCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.example.places.GoogleMapsLinkParser
import com.example.places.PlaceReminderConstants
import com.example.reminders.ReminderConstants
import com.example.ui.DatewiseViewModel
import com.example.ui.components.DatewiseBottomBar
import com.example.ui.components.MainTab
import com.example.ui.components.PlaceRemindLaterDialog
import com.example.ui.components.ReadingStatusOverlay
import com.example.ui.screens.AboutDatewiseSettingsScreen
import com.example.ui.screens.AddEventSheet
import com.example.ui.screens.AlarmStyleSettingsScreen
import com.example.ui.screens.AppearanceSettingsScreen
import com.example.ui.screens.CalendarScreen
import com.example.ui.screens.CheckDetailsScreen
import com.example.ui.screens.CheckPlaceRemindersScreen
import com.example.ui.screens.CheckRemindersScreen
import com.example.ui.screens.DailySummariesSettingsScreen
import com.example.ui.screens.DefaultRemindersSettingsScreen
import com.example.ui.screens.EventDetailScreen
import com.example.ui.screens.FlyerReadingSettingsScreen
import com.example.ui.screens.FreeDayCheckerScreen
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.KeepRemindersOnTimeScreen
import com.example.ui.screens.PasteMessageScreen
import com.example.ui.screens.PhoneCalendarSettingsScreen
import com.example.ui.screens.PlaceDetailScreen
import com.example.ui.screens.PlaceEditorScreen
import com.example.ui.screens.PlaceRemindersSettingsScreen
import com.example.ui.screens.PlacesScreen
import com.example.ui.screens.PrivacyAndDataSettingsScreen
import com.example.ui.screens.ScheduleWarningsSettingsScreen
import com.example.ui.screens.SearchScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.WelcomeSetupScreen
import com.example.ui.theme.DatewiseMotion
import com.example.ui.theme.DatewiseTheme
import com.example.ui.theme.isDatewiseDark
import kotlinx.coroutines.flow.MutableStateFlow

private object Routes {
    const val HOME = "home"
    const val CALENDAR = "calendar"
    const val PLACES = "places"
    const val SETTINGS = "settings"
    const val CHECK = "check"
    const val PASTE_MESSAGE = "paste_message"
    const val EVENT_DETAIL = "event_detail/{eventId}"
    const val FREE_DAY = "free_day"
    const val SEARCH = "search"
    const val PLACE_EDITOR = "place_editor"
    const val PLACE_DETAIL = "place_detail/{placeId}"
    const val CHECK_PLACE_REMINDERS = "check_place_reminders"
    const val CHECK_REMINDERS = "check_reminders"
    const val SETTINGS_APPEARANCE = "settings/appearance"
    const val SETTINGS_FLYER_READING = "settings/flyer_reading"
    const val SETTINGS_DEFAULT_REMINDERS = "settings/default_reminders"
    const val SETTINGS_ALARM_STYLE = "settings/alarm_style"
    const val SETTINGS_KEEP_ON_TIME = "settings/keep_on_time"
    const val SETTINGS_DAILY_SUMMARIES = "settings/daily_summaries"
    const val SETTINGS_SCHEDULE_WARNINGS = "settings/schedule_warnings"
    const val SETTINGS_PHONE_CALENDAR = "settings/phone_calendar"
    const val SETTINGS_PLACE_REMINDERS = "settings/place_reminders"
    const val SETTINGS_PRIVACY_DATA = "settings/privacy_data"
    const val SETTINGS_ABOUT = "settings/about"

    val SETTINGS_SUB_ROUTES = setOf(
        SETTINGS_APPEARANCE,
        SETTINGS_FLYER_READING,
        SETTINGS_DEFAULT_REMINDERS,
        SETTINGS_ALARM_STYLE,
        SETTINGS_KEEP_ON_TIME,
        SETTINGS_DAILY_SUMMARIES,
        SETTINGS_SCHEDULE_WARNINGS,
        SETTINGS_PHONE_CALENDAR,
        SETTINGS_PLACE_REMINDERS,
        SETTINGS_PRIVACY_DATA,
        SETTINGS_ABOUT,
        CHECK_REMINDERS,
    )

    fun eventDetail(id: Long) = "event_detail/$id"
    fun placeDetail(id: Long) = "place_detail/$id"
}

class MainActivity : ComponentActivity() {

    private val viewModel: DatewiseViewModel by viewModels()
    private val pendingDeepLinkEventId = MutableStateFlow<Long?>(null)
    private val pendingDeepLinkPlaceId = MutableStateFlow<Long?>(null)
    private val pendingPlaceRemindLaterId = MutableStateFlow<Long?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        WindowCompat.setDecorFitsSystemWindows(window, false)
        if (savedInstanceState == null) {
            handleIncomingIntent(intent)
        }

        setContent {
            val prefs by viewModel.preferences.collectAsStateWithLifecycle()
            val isDark = isDatewiseDark(prefs.themeMode)

            SideEffect {
                enableEdgeToEdge(
                    statusBarStyle = if (isDark) {
                        SystemBarStyle.dark(Color.TRANSPARENT)
                    } else {
                        SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
                    },
                    navigationBarStyle = if (isDark) {
                        SystemBarStyle.dark(Color.TRANSPARENT)
                    } else {
                        SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
                    },
                )
            }

            DatewiseTheme(themeMode = prefs.themeMode) {
                if (!prefs.hasCompletedOnboarding) {
                    WelcomeSetupScreen(
                        reminderScheduler = viewModel.reminderScheduler,
                        onFinishSetup = { viewModel.completeOnboarding() },
                    )
                } else {
                    DatewiseMainApp(
                        viewModel = viewModel,
                        pendingDeepLinkEventId = pendingDeepLinkEventId,
                        pendingDeepLinkPlaceId = pendingDeepLinkPlaceId,
                        pendingPlaceRemindLaterId = pendingPlaceRemindLaterId,
                    )
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingIntent(intent)
    }

    private fun handleIncomingIntent(intent: Intent?) {
        if (intent == null) return

        // Deep-link from notification tap (event reminder)
        val openEventId = intent.getLongExtra(ReminderConstants.EXTRA_OPEN_EVENT_ID, -1L)
        if (openEventId > 0L) {
            pendingDeepLinkEventId.value = openEventId
            return
        }

        // Deep-link from "flyers are ready to check" notification -> opens Check the details
        if (intent.getBooleanExtra(ReminderConstants.EXTRA_OPEN_WAITING, false)) {
            viewModel.completeOnboarding()
            viewModel.openNextReadyWaitingItem()
            return
        }

        // Deep-link from Place notification: Remind me later
        val laterPlaceId = intent.getLongExtra(PlaceReminderConstants.EXTRA_PLACE_REMIND_LATER_ID, -1L)
        if (laterPlaceId > 0L) {
            val notifId = intent.getIntExtra(
                PlaceReminderConstants.EXTRA_PLACE_NOTIF_ID,
                PlaceReminderConstants.notificationIdFor(laterPlaceId),
            )
            NotificationManagerCompat.from(this).cancel(notifId)
            viewModel.completeOnboarding()
            pendingPlaceRemindLaterId.value = laterPlaceId
            return
        }

        // Deep-link from Place notification: Open place details
        val openPlaceId = intent.getLongExtra(PlaceReminderConstants.EXTRA_OPEN_PLACE_ID, -1L)
        if (openPlaceId > 0L) {
            viewModel.completeOnboarding()
            pendingDeepLinkPlaceId.value = openPlaceId
            return
        }

        // Android Share Target: incoming image or plain text from WhatsApp / Gallery / Google Maps
        if (intent.action == Intent.ACTION_SEND) {
            val mimeType = intent.type.orEmpty()
            if (mimeType.startsWith("image/")) {
                val extraStreamUri: Uri? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    intent.getParcelableExtra(Intent.EXTRA_STREAM)
                }
                val clipUri: Uri? = intent.clipData
                    ?.takeIf { it.itemCount > 0 }
                    ?.getItemAt(0)
                    ?.uri
                val streamUri = extraStreamUri ?: clipUri
                if (streamUri != null) {
                    viewModel.completeOnboarding()
                    viewModel.handleIncomingFlyerUri(streamUri)
                }
            } else if (mimeType == "text/plain") {
                val sharedText = intent.getStringExtra(Intent.EXTRA_TEXT).orEmpty()
                if (sharedText.isNotBlank()) {
                    viewModel.completeOnboarding()
                    if (GoogleMapsLinkParser.looksLikeGoogleMapsShare(sharedText)) {
                        viewModel.handleSharedGoogleMapsText(sharedText)
                    } else {
                        viewModel.readMessageText(sharedText)
                    }
                }
            }
        }
    }
}

@Composable
private fun DatewiseMainApp(
    viewModel: DatewiseViewModel,
    pendingDeepLinkEventId: MutableStateFlow<Long?>,
    pendingDeepLinkPlaceId: MutableStateFlow<Long?>,
    pendingPlaceRemindLaterId: MutableStateFlow<Long?>,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val navController = rememberNavController()
    val snackbarHostState = remember { SnackbarHostState() }

    val events by viewModel.events.collectAsStateWithLifecycle()
    val waitingItems by viewModel.waitingItems.collectAsStateWithLifecycle()
    val placeReminders by viewModel.placeReminders.collectAsStateWithLifecycle()
    val savedPlaces by viewModel.savedPlaces.collectAsStateWithLifecycle()
    val placeReadiness by viewModel.placeReadiness.collectAsStateWithLifecycle()
    val placeEditorSeed by viewModel.placeEditorSeed.collectAsStateWithLifecycle()
    val navigateToPlaceEditorTrigger by viewModel.navigateToPlaceEditorTrigger.collectAsStateWithLifecycle()
    val preferences by viewModel.preferences.collectAsStateWithLifecycle()
    val readingState by viewModel.readingState.collectAsStateWithLifecycle()
    val cooldownSeconds by viewModel.rateLimitCooldownSeconds.collectAsStateWithLifecycle()
    val isReadingBusy by viewModel.isReadingBusy.collectAsStateWithLifecycle()
    val isReadingAllWaiting by viewModel.isReadingAllWaiting.collectAsStateWithLifecycle()
    val activeReadingWaitingId by viewModel.activeReadingWaitingId.collectAsStateWithLifecycle()
    val waitingItemFailures by viewModel.waitingItemFailures.collectAsStateWithLifecycle()
    val maskedSavedReadingKey by viewModel.maskedSavedReadingKey.collectAsStateWithLifecycle()
    val keyCheckState by viewModel.keyCheckState.collectAsStateWithLifecycle()
    val checkSession by viewModel.checkSession.collectAsStateWithLifecycle()
    val snackbarMessage by viewModel.snackbarMessage.collectAsStateWithLifecycle()
    val externalSlots by viewModel.externalBusySlots.collectAsStateWithLifecycle()
    val writableCalendars by viewModel.writableCalendars.collectAsStateWithLifecycle()
    val navigateToCheckTrigger by viewModel.navigateToCheckTrigger.collectAsStateWithLifecycle()
    val deepLinkEventId by pendingDeepLinkEventId.collectAsStateWithLifecycle()
    val deepLinkPlaceId by pendingDeepLinkPlaceId.collectAsStateWithLifecycle()
    val remindLaterPlaceId by pendingPlaceRemindLaterId.collectAsStateWithLifecycle()

    val isDark = isDatewiseDark(preferences.themeMode)
    val showLocationPausedBanner = viewModel.placeRemindersSupported &&
        preferences.placeRemindersEnabled &&
        placeReminders.any { it.placeStatus == com.example.data.local.PlaceStatus.WAITING } &&
        !placeReadiness.allLocationReady

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                viewModel.refreshPlaceReadiness()
                viewModel.refreshPhoneCalendarSyncOnResume()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    var showAddSheet by remember { mutableStateOf(false) }
    var pendingCameraUri by remember { mutableStateOf<Uri?>(null) }

    // Zero-permission Android Photo Picker
    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
    ) { uri ->
        if (uri != null) {
            viewModel.handleIncomingFlyerUri(uri)
        }
    }

    // Camera capture via FileProvider
    val cameraCaptureLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicture(),
    ) { success ->
        val captured = pendingCameraUri
        pendingCameraUri = null
        if (success && captured != null) {
            viewModel.handleIncomingFlyerUri(captured)
        }
    }

    fun launchCameraCapture() {
        val file = viewModel.imageStore.createCameraCaptureFile()
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file,
        )
        pendingCameraUri = uri
        cameraCaptureLauncher.launch(uri)
    }

    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) {
            launchCameraCapture()
        } else {
            viewModel.showNotice("Camera permission is needed to take a photo of a flyer.")
        }
    }

    LaunchedEffect(snackbarMessage) {
        val msg = snackbarMessage
        if (!msg.isNullOrBlank()) {
            snackbarHostState.showSnackbar(msg)
            viewModel.clearSnackbar()
        }
    }

    LaunchedEffect(navigateToCheckTrigger) {
        if (navigateToCheckTrigger > 0 && checkSession != null) {
            val currentRoute = navController.currentDestination?.route
            if (currentRoute != Routes.CHECK) {
                navController.navigate(Routes.CHECK)
            }
        }
    }

    LaunchedEffect(navigateToPlaceEditorTrigger) {
        if (navigateToPlaceEditorTrigger > 0 && placeEditorSeed != null) {
            val currentRoute = navController.currentDestination?.route
            if (currentRoute != Routes.PLACE_EDITOR) {
                navController.navigate(Routes.PLACE_EDITOR)
            }
        }
    }

    LaunchedEffect(deepLinkEventId) {
        val targetId = deepLinkEventId
        if (targetId != null && targetId > 0L) {
            pendingDeepLinkEventId.value = null
            navController.navigate(Routes.eventDetail(targetId))
        }
    }

    LaunchedEffect(deepLinkPlaceId) {
        val targetId = deepLinkPlaceId
        if (targetId != null && targetId > 0L) {
            pendingDeepLinkPlaceId.value = null
            navController.navigate(Routes.placeDetail(targetId))
        }
    }

    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route ?: Routes.HOME
    val isSettingsSubScreen = currentRoute in Routes.SETTINGS_SUB_ROUTES
    val showBottomBar = currentRoute in setOf(
        Routes.HOME,
        Routes.CALENDAR,
        Routes.PLACES,
        Routes.SETTINGS,
    ) || isSettingsSubScreen
    val density = LocalDensity.current
    val isImeVisible = WindowInsets.ime.getBottom(density) > 0
    val bottomBarVisible = showBottomBar && !isImeVisible

    val currentTab = when {
        currentRoute == Routes.CALENDAR -> MainTab.CALENDAR
        currentRoute == Routes.PLACES -> MainTab.PLACES
        currentRoute == Routes.SETTINGS || isSettingsSubScreen -> MainTab.SETTINGS
        else -> MainTab.HOME
    }

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        snackbarHost = {
            SnackbarHost(
                hostState = snackbarHostState,
                modifier = if (!bottomBarVisible && !isImeVisible) {
                    Modifier.navigationBarsPadding()
                } else {
                    Modifier
                },
            )
        },
        bottomBar = {
            if (bottomBarVisible) {
                DatewiseBottomBar(
                    currentTab = currentTab,
                    onSelectTab = { tab ->
                        val target = when (tab) {
                            MainTab.HOME -> Routes.HOME
                            MainTab.CALENDAR -> Routes.CALENDAR
                            MainTab.PLACES -> Routes.PLACES
                            MainTab.SETTINGS -> Routes.SETTINGS
                        }
                        if (tab == MainTab.SETTINGS && isSettingsSubScreen) {
                            val popped = navController.popBackStack(Routes.SETTINGS, inclusive = false)
                            if (!popped) {
                                navController.navigate(Routes.SETTINGS) {
                                    popUpTo(Routes.HOME) { saveState = true }
                                    launchSingleTop = true
                                    restoreState = true
                                }
                            }
                        } else if (currentRoute != target) {
                            navController.navigate(target) {
                                popUpTo(Routes.HOME) { saveState = true }
                                launchSingleTop = true
                                restoreState = true
                            }
                        }
                    },
                    onAddClick = { showAddSheet = true },
                    showPlacesTab = viewModel.placeRemindersSupported,
                )
            }
        },
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(bottom = innerPadding.calculateBottomPadding()),
        ) {
            NavHost(
                navController = navController,
                startDestination = Routes.HOME,
                enterTransition = { fadeIn(tween(DatewiseMotion.StandardMs)) },
                exitTransition = { fadeOut(tween(DatewiseMotion.FastMs)) },
                popEnterTransition = { fadeIn(tween(DatewiseMotion.StandardMs)) },
                popExitTransition = { fadeOut(tween(DatewiseMotion.FastMs)) },
            ) {
                composable(Routes.HOME) {
                    HomeScreen(
                        events = events,
                        waitingItems = waitingItems,
                        externalBusySlots = externalSlots,
                        tightGapMinutes = preferences.tightGapMinutes,
                        onEventClick = { id -> navController.navigate(Routes.eventDetail(id)) },
                        onWaitingItemClick = { item -> viewModel.openWaitingItem(item) },
                        onReadAllWaiting = { viewModel.readAllWaitingItems() },
                        onManualEnterWaitingItem = { item -> viewModel.startManualEntryFromWaitingItem(item) },
                        onDeleteWaitingItem = { id -> viewModel.deleteWaitingItem(id) },
                        onOpenSearch = { navController.navigate(Routes.SEARCH) },
                        onOpenFreeDayChecker = { navController.navigate(Routes.FREE_DAY) },
                        showLocationPausedBanner = showLocationPausedBanner,
                        onOpenCheckPlaceReminders = { navController.navigate(Routes.CHECK_PLACE_REMINDERS) },
                        cooldownSeconds = cooldownSeconds,
                        isReadingBusy = isReadingBusy,
                        isReadingAllWaiting = isReadingAllWaiting,
                        activeReadingWaitingId = activeReadingWaitingId,
                        waitingItemFailures = waitingItemFailures,
                    )
                }

                composable(Routes.PASTE_MESSAGE) {
                    PasteMessageScreen(
                        onBack = { navController.popBackStack() },
                        onReadMessage = { text ->
                            navController.popBackStack()
                            viewModel.readMessageText(text)
                        },
                        cooldownSeconds = cooldownSeconds,
                        isReadingBusy = isReadingBusy,
                    )
                }

                composable(Routes.CALENDAR) {
                    CalendarScreen(
                        events = events,
                        externalBusySlots = externalSlots,
                        onEventClick = { id -> navController.navigate(Routes.eventDetail(id)) },
                        onAddEventForDate = { date -> viewModel.startManualEntry(prefillDate = date) },
                    )
                }

                composable(Routes.PLACES) {
                    PlacesScreen(
                        reminders = placeReminders,
                        showLocationPausedBanner = showLocationPausedBanner,
                        isDarkTheme = isDark,
                        onGetLastKnownLocation = { viewModel.placeEngine.getLastKnownLocation() },
                        onRequestCurrentLocation = { viewModel.placeEngine.getCurrentLocation() },
                        onReminderClick = { id -> navController.navigate(Routes.placeDetail(id)) },
                        onAddPlaceReminder = { viewModel.startNewPlaceReminder() },
                        onOpenCheckPlaceReminders = { navController.navigate(Routes.CHECK_PLACE_REMINDERS) },
                    )
                }

                composable(Routes.SETTINGS) {
                    SettingsScreen(
                        preferences = preferences,
                        events = events,
                        reminderScheduler = viewModel.reminderScheduler,
                        placeReadiness = placeReadiness,
                        placeRemindersSupported = viewModel.placeRemindersSupported,
                        maskedSavedReadingKey = maskedSavedReadingKey,
                        onOpenAppearance = { navController.navigate(Routes.SETTINGS_APPEARANCE) },
                        onOpenFlyerReading = { navController.navigate(Routes.SETTINGS_FLYER_READING) },
                        onOpenDefaultReminders = { navController.navigate(Routes.SETTINGS_DEFAULT_REMINDERS) },
                        onOpenAlarmStyle = { navController.navigate(Routes.SETTINGS_ALARM_STYLE) },
                        onOpenKeepOnTime = { navController.navigate(Routes.SETTINGS_KEEP_ON_TIME) },
                        onOpenDailySummaries = { navController.navigate(Routes.SETTINGS_DAILY_SUMMARIES) },
                        onOpenScheduleWarnings = { navController.navigate(Routes.SETTINGS_SCHEDULE_WARNINGS) },
                        onOpenPhoneCalendar = { navController.navigate(Routes.SETTINGS_PHONE_CALENDAR) },
                        onOpenPlaceReminders = { navController.navigate(Routes.SETTINGS_PLACE_REMINDERS) },
                        onOpenPrivacyAndData = { navController.navigate(Routes.SETTINGS_PRIVACY_DATA) },
                        onOpenAbout = { navController.navigate(Routes.SETTINGS_ABOUT) },
                    )
                }

                composable(Routes.SETTINGS_APPEARANCE) {
                    AppearanceSettingsScreen(
                        preferences = preferences,
                        onSetThemeMode = viewModel::setThemeMode,
                        onBack = { navController.popBackStack() },
                    )
                }

                composable(Routes.SETTINGS_FLYER_READING) {
                    FlyerReadingSettingsScreen(
                        maskedSavedReadingKey = maskedSavedReadingKey,
                        keyCheckState = keyCheckState,
                        onSaveReadingKey = viewModel::saveReadingKey,
                        onCheckReadingKey = viewModel::checkReadingKey,
                        onRemoveReadingKey = viewModel::removeReadingKey,
                        onBack = { navController.popBackStack() },
                    )
                }

                composable(Routes.SETTINGS_DEFAULT_REMINDERS) {
                    DefaultRemindersSettingsScreen(
                        preferences = preferences,
                        onSetDefaultReminders = viewModel::setDefaultReminders,
                        onBack = { navController.popBackStack() },
                    )
                }

                composable(Routes.SETTINGS_ALARM_STYLE) {
                    AlarmStyleSettingsScreen(
                        preferences = preferences,
                        onSetReminderStyle = viewModel::setReminderStyle,
                        onSetAlarmSound = viewModel::setAlarmSound,
                        onSetAlarmGradualVolume = viewModel::setAlarmGradualVolume,
                        onSetAlarmVibrate = viewModel::setAlarmVibrate,
                        onSetAlarmSnoozeMinutes = viewModel::setAlarmSnoozeMinutes,
                        onSetAlarmRingAgainIfMissed = viewModel::setAlarmRingAgainIfMissed,
                        onTestAlarm = viewModel::triggerTestAlarm,
                        onBack = { navController.popBackStack() },
                    )
                }

                composable(Routes.SETTINGS_KEEP_ON_TIME) {
                    KeepRemindersOnTimeScreen(
                        reminderScheduler = viewModel.reminderScheduler,
                        onOpenCheckReminders = { navController.navigate(Routes.CHECK_REMINDERS) },
                        onBack = { navController.popBackStack() },
                    )
                }

                composable(Routes.SETTINGS_DAILY_SUMMARIES) {
                    DailySummariesSettingsScreen(
                        preferences = preferences,
                        onSetMorningSummary = viewModel::setMorningSummaryEnabled,
                        onSetSundayLookAhead = viewModel::setSundayLookAheadEnabled,
                        onBack = { navController.popBackStack() },
                    )
                }

                composable(Routes.SETTINGS_SCHEDULE_WARNINGS) {
                    ScheduleWarningsSettingsScreen(
                        preferences = preferences,
                        onSetTightGapMinutes = viewModel::setTightGapMinutes,
                        onBack = { navController.popBackStack() },
                    )
                }

                composable(Routes.SETTINGS_PHONE_CALENDAR) {
                    PhoneCalendarSettingsScreen(
                        preferences = preferences,
                        phoneCalendarBridge = viewModel.phoneCalendarBridge,
                        writableCalendars = writableCalendars,
                        onSetCheckPhoneCalendar = viewModel::setCheckPhoneCalendarForClashes,
                        onSetAddPhoneCalendar = viewModel::setAddEventsToPhoneCalendar,
                        onSelectPhoneCalendar = viewModel::setSelectedPhoneCalendar,
                        onBack = { navController.popBackStack() },
                    )
                }

                composable(Routes.SETTINGS_PLACE_REMINDERS) {
                    PlaceRemindersSettingsScreen(
                        preferences = preferences,
                        placeRemindersSupported = viewModel.placeRemindersSupported,
                        onSetPlaceRemindersEnabled = viewModel::setPlaceRemindersEnabled,
                        onSetPlaceDefaultRadius = viewModel::setPlaceDefaultRadius,
                        onSetPlaceCooldownHours = viewModel::setPlaceCooldownHours,
                        onSetPlaceQuietHours = viewModel::setPlaceQuietHours,
                        onOpenCheckPlaceReminders = { navController.navigate(Routes.CHECK_PLACE_REMINDERS) },
                        onBack = { navController.popBackStack() },
                    )
                }

                composable(Routes.SETTINGS_PRIVACY_DATA) {
                    PrivacyAndDataSettingsScreen(
                        onClearAllData = viewModel::clearAllData,
                        onBack = { navController.popBackStack() },
                    )
                }

                composable(Routes.SETTINGS_ABOUT) {
                    AboutDatewiseSettingsScreen(
                        onBack = { navController.popBackStack() },
                    )
                }

                composable(Routes.PLACE_EDITOR) {
                    val activeSeed = placeEditorSeed
                    if (activeSeed != null) {
                        PlaceEditorScreen(
                            seed = activeSeed,
                            savedPlaces = savedPlaces,
                            placeEngine = viewModel.placeEngine,
                            reminderScheduler = viewModel.reminderScheduler,
                            isDarkTheme = isDark,
                            onRequestCurrentLocation = { viewModel.placeEngine.getCurrentLocation() },
                            onSaveMyPlace = viewModel::saveMyPlace,
                            onSaveReminder = { entity ->
                                viewModel.savePlaceReminder(entity) {
                                    navController.popBackStack()
                                }
                            },
                            onDeleteReminder = { id -> viewModel.deletePlaceReminder(id) },
                            onBack = { navController.popBackStack() },
                        )
                    } else {
                        LaunchedEffect(Unit) { navController.popBackStack() }
                    }
                }

                composable(
                    route = Routes.PLACE_DETAIL,
                    arguments = listOf(navArgument("placeId") { type = NavType.LongType }),
                ) { entry ->
                    val placeId = entry.arguments?.getLong("placeId") ?: -1L
                    val reminder = placeReminders.firstOrNull { it.id == placeId }
                    PlaceDetailScreen(
                        reminder = reminder,
                        onBack = { navController.popBackStack() },
                        onEdit = { rem -> viewModel.startEditPlaceReminder(rem) },
                        onTogglePause = { rem -> viewModel.togglePlaceReminderPause(rem) },
                        onMarkDone = { rem -> viewModel.markPlaceReminderDone(rem) },
                        onOpenLinkedEvent = { eventId -> navController.navigate(Routes.eventDetail(eventId)) },
                        onDelete = { id -> viewModel.deletePlaceReminder(id) },
                    )
                }

                composable(Routes.CHECK_PLACE_REMINDERS) {
                    CheckPlaceRemindersScreen(
                        readiness = placeReadiness,
                        placeEngine = viewModel.placeEngine,
                        reminderScheduler = viewModel.reminderScheduler,
                        onRefreshReadiness = viewModel::refreshPlaceReadiness,
                        onCreateTestPlaceReminder = viewModel::createTestPlaceReminder,
                        onBack = { navController.popBackStack() },
                    )
                }

                composable(Routes.CHECK_REMINDERS) {
                    CheckRemindersScreen(
                        reminderScheduler = viewModel.reminderScheduler,
                        onTestAlarm = viewModel::triggerTestAlarm,
                        onBack = { navController.popBackStack() },
                    )
                }

                composable(Routes.CHECK) {
                    val activeSession = checkSession
                    if (activeSession != null) {
                        CheckDetailsScreen(
                            session = activeSession,
                            existingEvents = events,
                            externalBusySlots = externalSlots,
                            preferences = preferences,
                            onBack = { navController.popBackStack() },
                            onSave = { itemsToSave ->
                                viewModel.saveEventsFromCheck(
                                    itemsToSave = itemsToSave,
                                    editingEventId = activeSession.editingEventId,
                                    fromWaitingItemId = activeSession.fromWaitingItemId,
                                    onSaved = {
                                        navController.navigate(Routes.HOME) {
                                            popUpTo(Routes.HOME) { inclusive = false }
                                            launchSingleTop = true
                                        }
                                    },
                                )
                            },
                        )
                    } else {
                        LaunchedEffect(Unit) { navController.popBackStack() }
                    }
                }

                composable(
                    route = Routes.EVENT_DETAIL,
                    arguments = listOf(navArgument("eventId") { type = NavType.LongType }),
                ) { entry ->
                    val eventId = entry.arguments?.getLong("eventId") ?: -1L
                    val event = events.firstOrNull { it.id == eventId }
                    EventDetailScreen(
                        event = event,
                        allEvents = events,
                        externalBusySlots = externalSlots,
                        tightGapMinutes = preferences.tightGapMinutes,
                        onBack = { navController.popBackStack() },
                        onEdit = { ev -> viewModel.startEditEvent(ev) },
                        onStatusChange = { ev, st -> viewModel.updateEventStatus(ev, st) },
                        onUpdateReminders = { ev, dayBefore, twoHours, thirtyMins, morningOf, customMillis, ringLikeAlarm ->
                            viewModel.updateEventReminders(
                                event = ev,
                                dayBefore = dayBefore,
                                twoHours = twoHours,
                                thirtyMins = thirtyMins,
                                morningOf = morningOf,
                                customEpochMillis = customMillis,
                                ringLikeAlarm = ringLikeAlarm,
                            )
                        },
                        onDelete = { ev -> viewModel.deleteEvent(ev) },
                        showRemindNearPlace = viewModel.placeRemindersSupported,
                        onRemindNearPlace = { ev -> viewModel.startPlaceReminderFromEvent(ev) },
                        addEventsToPhoneCalendar = preferences.addEventsToPhoneCalendar,
                        onAddToPhoneCalendar = viewModel::addEventToPhoneCalendar,
                    )
                }

                composable(Routes.FREE_DAY) {
                    FreeDayCheckerScreen(
                        events = events,
                        externalBusySlots = externalSlots,
                        onBack = { navController.popBackStack() },
                        onEventClick = { id -> navController.navigate(Routes.eventDetail(id)) },
                        onAddEventForDate = { date -> viewModel.startManualEntry(prefillDate = date) },
                    )
                }

                composable(Routes.SEARCH) {
                    SearchScreen(
                        events = events,
                        onBack = { navController.popBackStack() },
                        onEventClick = { id -> navController.navigate(Routes.eventDetail(id)) },
                    )
                }
            }
        }
    }

    if (showAddSheet) {
        AddEventSheet(
            onDismiss = { showAddSheet = false },
            onTakeFlyerPhoto = {
                val hasCam = ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.CAMERA,
                ) == PackageManager.PERMISSION_GRANTED
                if (hasCam) {
                    launchCameraCapture()
                } else {
                    cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
                }
            },
            onPickFlyerGallery = {
                photoPickerLauncher.launch(
                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                )
            },
            onOpenPasteMessage = { navController.navigate(Routes.PASTE_MESSAGE) },
            onTypeYourself = { viewModel.startManualEntry() },
            showPlaceReminderOption = viewModel.placeRemindersSupported,
            onAddPlaceReminder = { viewModel.startNewPlaceReminder() },
        )
    }

    val activeLaterPlaceId = remindLaterPlaceId
    if (activeLaterPlaceId != null && activeLaterPlaceId > 0L) {
        val targetPlace = placeReminders.firstOrNull { it.id == activeLaterPlaceId }
        PlaceRemindLaterDialog(
            placeName = targetPlace?.name ?: "Saved place",
            onInThirtyMinutes = {
                pendingPlaceRemindLaterId.value = null
                viewModel.remindPlaceLater(activeLaterPlaceId, 30)
            },
            onInOneHour = {
                pendingPlaceRemindLaterId.value = null
                viewModel.remindPlaceLater(activeLaterPlaceId, 60)
            },
            onWhenNextPass = {
                pendingPlaceRemindLaterId.value = null
                viewModel.remindPlaceLater(activeLaterPlaceId, null)
            },
            onDismiss = { pendingPlaceRemindLaterId.value = null },
        )
    }

    ReadingStatusOverlay(
        state = readingState,
        cooldownSeconds = cooldownSeconds,
        isReadingBusy = isReadingBusy,
        onRetry = { flyerPath, messageText, waitingItemId ->
            if (flyerPath != null) {
                viewModel.readFlyerFromPath(flyerPath, fromWaitingItemId = waitingItemId)
            } else if (!messageText.isNullOrBlank()) {
                viewModel.readMessageText(messageText, fromWaitingItemId = waitingItemId)
            }
        },
        onSetItUp = {
            navController.navigate(Routes.SETTINGS_FLYER_READING) {
                launchSingleTop = true
            }
        },
        onTypeYourself = { viewModel.startManualEntry() },
        onKeepForLater = { flyerPath, messageText, waitingItemId ->
            viewModel.keepFailedInputForLater(flyerPath, messageText, waitingItemId)
            if (currentRoute != Routes.HOME) {
                navController.navigate(Routes.HOME) {
                    popUpTo(Routes.HOME) { saveState = true }
                    launchSingleTop = true
                    restoreState = true
                }
            }
        },
        onDetailsCopied = {
            viewModel.showNotice(context.getString(R.string.details_copied))
        },
        onDismiss = { viewModel.dismissReadingError() },
    )
}
