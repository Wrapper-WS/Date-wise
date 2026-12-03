package com.example.ui.screens

import android.app.TimePickerDialog
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.BookmarkAdd
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.KeyboardArrowUp
import androidx.compose.material.icons.outlined.LocationOn
import androidx.compose.material.icons.outlined.MyLocation
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.focus.onFocusEvent
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.local.PlaceFrequency
import com.example.data.local.PlaceReminderEntity
import com.example.data.local.PlaceStatus
import com.example.data.local.PlaceTrigger
import com.example.data.local.SavedPlaceEntity
import com.example.places.NominatimSearchService
import com.example.places.PlaceGeofenceEngine
import com.example.places.PlaceRuleEvaluator
import com.example.places.PlaceSearchResult
import com.example.reminders.ReminderScheduler
import com.example.ui.components.DEFAULT_MAP_LAT
import com.example.ui.components.DEFAULT_MAP_LNG
import com.example.ui.components.DatewisePrimaryButton
import com.example.ui.components.FOCUSED_MAP_ZOOM
import com.example.ui.components.MapCenterHolder
import com.example.ui.components.OsmSinglePinMap
import com.example.ui.components.PlacePermissionFlowDialog
import com.example.ui.theme.DatewiseDimens
import com.example.ui.theme.DatewiseMotion
import com.example.ui.theme.DatewiseThemeTokens
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

data class PlaceEditorSeed(
    val editingReminder: PlaceReminderEntity? = null,
    val prefillName: String = "",
    val prefillNote: String = "",
    val prefillLatitude: Double? = null,
    val prefillLongitude: Double? = null,
    val prefillSearchQuery: String = "",
    val prefillRadiusMeters: Int = 300,
    val linkedEventId: Long? = null,
    val linkedFlyerPath: String? = null,
)

private enum class PlaceSheetState {
    HIDDEN,
    HALF,
    FULL,
}

private val DEFAULT_MY_PLACE_PRESETS = listOf("Home", "Work", "Church", "Campus", "Market")

@OptIn(ExperimentalLayoutApi::class, ExperimentalFoundationApi::class)
@Composable
fun PlaceEditorScreen(
    seed: PlaceEditorSeed,
    savedPlaces: List<SavedPlaceEntity>,
    placeEngine: PlaceGeofenceEngine,
    reminderScheduler: ReminderScheduler,
    isDarkTheme: Boolean,
    onRequestCurrentLocation: suspend () -> Pair<Double, Double>?,
    onSaveMyPlace: (name: String, lat: Double, lng: Double) -> Unit,
    onSaveReminder: (PlaceReminderEntity) -> Unit,
    onDeleteReminder: ((Long) -> Unit)? = null,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val focusManager = LocalFocusManager.current
    val semantic = DatewiseThemeTokens.semantic
    val scope = rememberCoroutineScope()
    val nameBringIntoView = remember { BringIntoViewRequester() }
    val noteBringIntoView = remember { BringIntoViewRequester() }
    val formScrollState = rememberScrollState()

    val editing = seed.editingReminder
    var name by remember(seed) { mutableStateOf(editing?.name ?: seed.prefillName) }
    var note by remember(seed) { mutableStateOf(editing?.note ?: seed.prefillNote) }
    var pinLat by remember(seed) { mutableStateOf(editing?.latitude ?: seed.prefillLatitude) }
    var pinLng by remember(seed) { mutableStateOf(editing?.longitude ?: seed.prefillLongitude) }
    var radiusMeters by remember(seed) { mutableIntStateOf(editing?.radiusMeters ?: seed.prefillRadiusMeters) }
    var trigger by remember(seed) { mutableStateOf(editing?.placeTrigger ?: PlaceTrigger.ARRIVE) }
    var frequency by remember(seed) { mutableStateOf(editing?.placeFrequency ?: PlaceFrequency.JUST_ONCE) }
    var restrictHours by remember(seed) { mutableStateOf(editing?.restrictHours ?: false) }
    var startHour by remember(seed) { mutableIntStateOf(editing?.startHour ?: 8) }
    var startMinute by remember(seed) { mutableIntStateOf(editing?.startMinute ?: 0) }
    var endHour by remember(seed) { mutableIntStateOf(editing?.endHour ?: 20) }
    var endMinute by remember(seed) { mutableIntStateOf(editing?.endMinute ?: 0) }
    var allowedDays by remember(seed) { mutableStateOf(editing?.allowedDayNumbers ?: setOf(1, 2, 3, 4, 5, 6, 7)) }
    var ringLikeAlarm by remember(seed) { mutableStateOf(editing?.ringLikeAlarm ?: true) }

    // Starts on Hidden so the full map is free to use; opens to Half when editing an existing reminder
    var sheetState by remember(seed) {
        mutableStateOf(if (editing != null) PlaceSheetState.HALF else PlaceSheetState.HIDDEN)
    }

    var searchQuery by remember(seed) { mutableStateOf(seed.prefillSearchQuery) }
    var isSearching by remember { mutableStateOf(false) }
    var searchResults by remember { mutableStateOf<List<PlaceSearchResult>>(emptyList()) }
    var showNotFound by remember { mutableStateOf(false) }

    val mapCenterHolder = remember {
        MapCenterHolder(
            lat = editing?.latitude ?: seed.prefillLatitude ?: DEFAULT_MAP_LAT,
            lng = editing?.longitude ?: seed.prefillLongitude ?: DEFAULT_MAP_LNG,
        )
    }
    var cameraTarget by remember(seed) {
        mutableStateOf(
            if (pinLat != null && pinLng != null) pinLat!! to pinLng!! else null,
        )
    }
    var cameraZoom by remember(seed) { mutableDoubleStateOf(FOCUSED_MAP_ZOOM) }
    var cameraMoveNonce by remember(seed) { mutableIntStateOf(0) }

    var showPermissionDialog by remember { mutableStateOf(false) }
    var showDeleteConfirm by remember { mutableStateOf(false) }
    var showSaveMyPlaceDialog by remember { mutableStateOf(false) }
    var customMyPlaceName by remember { mutableStateOf("") }
    var locationHelperMessage by remember { mutableStateOf<String?>(null) }

    var isSearchFocused by remember { mutableStateOf(false) }
    var isCardFieldFocused by remember { mutableStateOf(false) }
    var preImeSheetState by remember { mutableStateOf<PlaceSheetState?>(null) }
    var wasImeVisible by remember { mutableStateOf(false) }

    fun openHalfIfHidden() {
        if (sheetState == PlaceSheetState.HIDDEN) {
            sheetState = PlaceSheetState.HALF
        }
    }

    fun moveCameraTo(lat: Double, lng: Double, zoom: Double = FOCUSED_MAP_ZOOM) {
        cameraTarget = lat to lng
        cameraZoom = zoom
        cameraMoveNonce += 1
    }

    // Start centred on user's last known location at zoom 16 if allowed; otherwise Abuja at zoom 12
    LaunchedEffect(seed) {
        if (pinLat == null && seed.prefillSearchQuery.isBlank()) {
            val lastKnown = placeEngine.getLastKnownLocation()
            if (lastKnown != null && pinLat == null && cameraMoveNonce == 0) {
                moveCameraTo(lastKnown.first, lastKnown.second, FOCUSED_MAP_ZOOM)
            }
        }
    }

    // Auto-search when launched from EventDetailScreen ("Remind me near this place")
    LaunchedEffect(seed.prefillSearchQuery) {
        val autoQuery = seed.prefillSearchQuery.trim()
        if (autoQuery.isNotEmpty() && pinLat == null) {
            isSearching = true
            val found = NominatimSearchService.searchPlaces(autoQuery, mapCenterHolder.lat, mapCenterHolder.lng)
            isSearching = false
            val first = found.firstOrNull()
            if (first != null) {
                pinLat = first.latitude
                pinLng = first.longitude
                if (name.isBlank()) name = first.name
                moveCameraTo(first.latitude, first.longitude, FOCUSED_MAP_ZOOM)
                openHalfIfHidden()
            } else {
                showNotFound = true
            }
        }
    }

    // Debounced Nominatim search (1 second pause while typing)
    LaunchedEffect(searchQuery) {
        val trimmed = searchQuery.trim()
        if (trimmed.length < 2) {
            searchResults = emptyList()
            showNotFound = false
            return@LaunchedEffect
        }
        delay(950L)
        isSearching = true
        showNotFound = false
        val results = NominatimSearchService.searchPlaces(trimmed, mapCenterHolder.lat, mapCenterHolder.lng)
        isSearching = false
        searchResults = results
        showNotFound = results.isEmpty()
    }

    fun buildReminderEntity(statusOverride: PlaceStatus): PlaceReminderEntity {
        val lat = pinLat ?: mapCenterHolder.lat
        val lng = pinLng ?: mapCenterHolder.lng
        return PlaceReminderEntity(
            id = editing?.id ?: 0L,
            name = name.trim().ifBlank { "Saved place" },
            note = note.trim(),
            latitude = lat,
            longitude = lng,
            radiusMeters = radiusMeters,
            trigger = trigger.name,
            frequency = frequency.name,
            restrictHours = restrictHours,
            startHour = startHour,
            startMinute = startMinute,
            endHour = endHour,
            endMinute = endMinute,
            allowedDaysCsv = allowedDays.sorted().joinToString(","),
            status = statusOverride.name,
            createdAt = editing?.createdAt ?: System.currentTimeMillis(),
            lastRangAt = editing?.lastRangAt,
            linkedEventId = editing?.linkedEventId ?: seed.linkedEventId,
            linkedFlyerPath = editing?.linkedFlyerPath ?: seed.linkedFlyerPath,
            ringLikeAlarm = ringLikeAlarm,
        )
    }

    fun attemptSave() {
        if (pinLat == null || pinLng == null) {
            locationHelperMessage = "Tap and hold on the map to drop a pin, or search for a place first."
            return
        }
        if (placeEngine.hasBackgroundLocationPermission()) {
            onSaveReminder(buildReminderEntity(PlaceStatus.WAITING))
        } else {
            showPermissionDialog = true
        }
    }

    val imeBottom = WindowInsets.ime.getBottom(density)
    val navBarBottom = WindowInsets.navigationBars.getBottom(density)
    val imeVisible = imeBottom > 0
    val useImePadding = imeBottom > navBarBottom
    val statusBarTopDp = with(density) { WindowInsets.statusBars.getTop(density).toDp() }

    // Automatically expand the Place reminder card when the keyboard opens for card fields,
    // and restore its previous height when the keyboard closes.
    LaunchedEffect(imeVisible, isSearchFocused, isCardFieldFocused) {
        if (imeVisible && !wasImeVisible) {
            if (!isSearchFocused && sheetState != PlaceSheetState.HIDDEN) {
                preImeSheetState = sheetState
                sheetState = PlaceSheetState.FULL
            }
        } else if (imeVisible && isCardFieldFocused && !isSearchFocused &&
            sheetState != PlaceSheetState.FULL && preImeSheetState == null
        ) {
            preImeSheetState = sheetState
            sheetState = PlaceSheetState.FULL
        } else if (!imeVisible && wasImeVisible) {
            val savedState = preImeSheetState
            if (savedState != null) {
                sheetState = savedState
                preImeSheetState = null
            }
            isCardFieldFocused = false
        }
        wasImeVisible = imeVisible
    }

    // Root Box fills the whole window with NO keyboard padding so the map behind NEVER resizes or moves.
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
    ) {
        // Layer 1: Full-screen fixed OpenStreetMap behind the search bar and sliding card
        OsmSinglePinMap(
            latitude = pinLat,
            longitude = pinLng,
            radiusMeters = radiusMeters,
            cameraTarget = cameraTarget,
            cameraZoom = cameraZoom,
            cameraMoveNonce = cameraMoveNonce,
            isDarkTheme = isDarkTheme,
            centerHolder = mapCenterHolder,
            onPinMoved = { lat, lng ->
                pinLat = lat
                pinLng = lng
                locationHelperMessage = null
                openHalfIfHidden()
                scope.launch {
                    val reverse = NominatimSearchService.reverseLookupName(lat, lng)
                    if (!reverse.isNullOrBlank() && name.isBlank()) {
                        name = reverse
                    }
                }
            },
            offlineBannerTopPadding = statusBarTopDp + 114.dp,
            modifier = Modifier.fillMaxSize(),
        )

        // Layer 2: Floating Search Bar (8 dp under status bar) + Chips Row directly under Search Bar
        Column(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(top = 8.dp, start = 16.dp, end = 16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            // Search Bar first, directly below status bar with 8 dp spacing
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, semantic.cardBorder),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .padding(horizontal = 4.dp, vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        IconButton(
                            onClick = onBack,
                            modifier = Modifier.testTag("place_editor_back"),
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                                contentDescription = stringResource(R.string.cd_back),
                            )
                        }
                        BasicTextField(
                            value = searchQuery,
                            onValueChange = { searchQuery = it },
                            singleLine = true,
                            cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                            textStyle = MaterialTheme.typography.bodyLarge.copy(
                                color = MaterialTheme.colorScheme.onSurface,
                            ),
                            decorationBox = { inner ->
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 12.dp),
                                ) {
                                    if (searchQuery.isEmpty()) {
                                        Text(
                                            text = stringResource(R.string.place_search_hint),
                                            style = MaterialTheme.typography.bodyLarge,
                                            color = semantic.softText,
                                        )
                                    }
                                    inner()
                                }
                            },
                            modifier = Modifier
                                .weight(1f)
                                .onFocusChanged { focusState ->
                                    isSearchFocused = focusState.isFocused
                                }
                                .testTag("place_search_input"),
                        )
                        if (isSearching) {
                            CircularProgressIndicator(
                                modifier = Modifier
                                    .padding(horizontal = 12.dp)
                                    .size(18.dp),
                                strokeWidth = 2.dp,
                                color = semantic.place,
                            )
                        } else if (searchQuery.isNotEmpty()) {
                            IconButton(
                                onClick = {
                                    searchQuery = ""
                                    searchResults = emptyList()
                                    showNotFound = false
                                },
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Close,
                                    contentDescription = stringResource(R.string.cd_close),
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        } else {
                            Icon(
                                imageVector = Icons.Outlined.Search,
                                contentDescription = null,
                                tint = semantic.softText,
                                modifier = Modifier.padding(end = 12.dp),
                            )
                        }
                    }

                    AnimatedVisibility(visible = searchResults.isNotEmpty() || showNotFound) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 220.dp)
                                .verticalScroll(rememberScrollState()),
                        ) {
                            HorizontalDivider(color = semantic.cardBorder)
                            if (showNotFound) {
                                Text(
                                    text = stringResource(R.string.place_not_found),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = semantic.softText,
                                    modifier = Modifier.padding(12.dp),
                                )
                            } else {
                                searchResults.forEach { result ->
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .heightIn(min = 48.dp)
                                            .clickable {
                                                pinLat = result.latitude
                                                pinLng = result.longitude
                                                name = result.name
                                                moveCameraTo(result.latitude, result.longitude, FOCUSED_MAP_ZOOM)
                                                searchResults = emptyList()
                                                showNotFound = false
                                                locationHelperMessage = null
                                                focusManager.clearFocus()
                                                openHalfIfHidden()
                                            }
                                            .padding(horizontal = 12.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Outlined.LocationOn,
                                            contentDescription = null,
                                            tint = semantic.place,
                                            modifier = Modifier.size(18.dp),
                                        )
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = result.name,
                                                style = MaterialTheme.typography.bodyMedium,
                                                color = MaterialTheme.colorScheme.onSurface,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                            if (result.area.isNotBlank()) {
                                                Text(
                                                    text = result.area,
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
                        }
                    }
                }
            }

            // Chips row directly under the search bar, scrolling sideways
            val savedByLower = remember(savedPlaces) {
                savedPlaces.associateBy { it.name.trim().lowercase() }
            }
            val allChipNames = remember(savedPlaces) {
                (DEFAULT_MY_PLACE_PRESETS + savedPlaces.map { it.name }).distinctBy { it.lowercase() }
            }
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                items(allChipNames, key = { it.lowercase() }) { chipName ->
                    val existing = savedByLower[chipName.lowercase()]
                    Surface(
                        onClick = {
                            if (existing != null) {
                                pinLat = existing.latitude
                                pinLng = existing.longitude
                                name = existing.name
                                moveCameraTo(existing.latitude, existing.longitude, FOCUSED_MAP_ZOOM)
                                locationHelperMessage = null
                                openHalfIfHidden()
                            } else if (pinLat != null && pinLng != null) {
                                onSaveMyPlace(chipName, pinLat!!, pinLng!!)
                                if (name.isBlank()) name = chipName
                                locationHelperMessage = null
                                openHalfIfHidden()
                            } else {
                                name = chipName
                                locationHelperMessage = "Tap and hold on the map to pick $chipName."
                                openHalfIfHidden()
                            }
                        },
                        shape = RoundedCornerShape(12.dp),
                        color = if (existing != null) {
                            MaterialTheme.colorScheme.surface
                        } else {
                            MaterialTheme.colorScheme.surface.copy(alpha = 0.92f)
                        },
                        border = BorderStroke(
                            1.dp,
                            if (existing != null) semantic.place.copy(alpha = 0.7f) else semantic.cardBorder,
                        ),
                        modifier = Modifier.testTag("my_place_chip_${chipName.lowercase()}"),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.LocationOn,
                                contentDescription = null,
                                tint = if (existing != null) semantic.place else semantic.softText,
                                modifier = Modifier.size(14.dp),
                            )
                            Text(
                                text = chipName,
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                        }
                    }
                }
            }
        }

        // Layer 3 & 4 overlay: applies status bar + keyboard/nav-bar padding ONCE
        // without ever resizing or moving the map behind it.
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .then(
                    if (useImePadding) {
                        Modifier.imePadding()
                    } else {
                        Modifier.navigationBarsPadding()
                    },
                ),
        ) {
            val visibleHeight = maxHeight
            val hiddenHeight = 84.dp
            val halfHeight = if (imeVisible) {
                (visibleHeight * 0.56f).coerceIn(180.dp, (visibleHeight - 8.dp).coerceAtLeast(180.dp))
            } else {
                (visibleHeight * 0.48f).coerceIn(240.dp, (visibleHeight - 160.dp).coerceAtLeast(240.dp))
            }
            val fullHeight = if (imeVisible) {
                (visibleHeight - 8.dp).coerceAtLeast(180.dp)
            } else {
                (visibleHeight * 0.88f).coerceAtLeast(halfHeight)
            }

            var isDraggingSheet by remember { mutableStateOf(false) }
            var dragHeightDp by remember { mutableStateOf(hiddenHeight) }

            val targetSheetHeight: Dp = when (sheetState) {
                PlaceSheetState.HIDDEN -> hiddenHeight
                PlaceSheetState.HALF -> halfHeight
                PlaceSheetState.FULL -> fullHeight
            }

            val animatedSheetHeight by animateDpAsState(
                targetValue = targetSheetHeight,
                animationSpec = tween(durationMillis = DatewiseMotion.StandardMs),
                label = "place_sheet_height",
            )

            val currentCardHeight: Dp = if (isDraggingSheet) {
                dragHeightDp.coerceIn(hiddenHeight, fullHeight)
            } else {
                animatedSheetHeight.coerceAtMost(fullHeight)
            }

            // Layer 3: Floating "Use where I am now" + locate button riding directly above the sliding card
            val showFloatingControls = !imeVisible && currentCardHeight < (visibleHeight - 170.dp)
            if (showFloatingControls) {
                Row(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(end = 16.dp, bottom = currentCardHeight + 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Surface(
                        onClick = {
                            scope.launch {
                                val loc = onRequestCurrentLocation()
                                if (loc != null) {
                                    pinLat = loc.first
                                    pinLng = loc.second
                                    moveCameraTo(loc.first, loc.second, FOCUSED_MAP_ZOOM)
                                    locationHelperMessage = null
                                    openHalfIfHidden()
                                    val reverse = NominatimSearchService.reverseLookupName(loc.first, loc.second)
                                    if (!reverse.isNullOrBlank() && name.isBlank()) {
                                        name = reverse
                                    }
                                } else {
                                    showPermissionDialog = true
                                }
                            }
                        },
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, semantic.place.copy(alpha = 0.55f)),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("place_use_my_spot_button"),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.LocationOn,
                                contentDescription = null,
                                tint = semantic.place,
                                modifier = Modifier.size(18.dp),
                            )
                            Text(
                                text = stringResource(R.string.place_use_my_spot),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                        }
                    }

                    Surface(
                        onClick = {
                            scope.launch {
                                val loc = onRequestCurrentLocation()
                                if (loc != null) {
                                    moveCameraTo(loc.first, loc.second, FOCUSED_MAP_ZOOM)
                                } else {
                                    showPermissionDialog = true
                                }
                            }
                        },
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, semantic.cardBorder),
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("place_locate_me_button"),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Outlined.MyLocation,
                                contentDescription = stringResource(R.string.cd_my_location),
                                tint = semantic.place,
                                modifier = Modifier.size(22.dp),
                            )
                        }
                    }
                }
            }

            // Layer 4: Draggable 3-height sliding "Place reminder" card (Hidden / Half / Full)
            // Hide temporarily only while typing in the top map search bar so search results stay clear.
            val hideCardForTopSearch = isSearchFocused && imeVisible
            if (!hideCardForTopSearch) {
                val cardSizeModifier = if (sheetState == PlaceSheetState.HIDDEN && !isDraggingSheet) {
                    Modifier
                        .fillMaxWidth()
                        .wrapContentHeight()
                        .heightIn(min = hiddenHeight)
                } else {
                    Modifier
                        .fillMaxWidth()
                        .height(currentCardHeight)
                }

                Surface(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .then(cardSizeModifier)
                        .testTag("place_sliding_card"),
                    shape = RoundedCornerShape(
                        topStart = DatewiseDimens.SheetTopCorner,
                        topEnd = DatewiseDimens.SheetTopCorner,
                    ),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, semantic.cardBorder),
                ) {
                    Column(
                        modifier = if (sheetState == PlaceSheetState.HIDDEN && !isDraggingSheet) {
                            Modifier.fillMaxWidth()
                        } else {
                            Modifier.fillMaxSize()
                        },
                    ) {
                        // Draggable header with handle + title + chosen place summary + open/minimise arrow
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .pointerInput(hiddenHeight, halfHeight, fullHeight) {
                                    detectVerticalDragGestures(
                                        onDragStart = {
                                            isDraggingSheet = true
                                            dragHeightDp = currentCardHeight
                                        },
                                        onVerticalDrag = { change, dragAmount ->
                                            change.consume()
                                            val deltaDp = with(density) { (-dragAmount).toDp() }
                                            dragHeightDp = (dragHeightDp + deltaDp).coerceIn(hiddenHeight, fullHeight)
                                        },
                                        onDragEnd = {
                                            isDraggingSheet = false
                                            val dHidden = kotlin.math.abs((dragHeightDp - hiddenHeight).value)
                                            val dHalf = kotlin.math.abs((dragHeightDp - halfHeight).value)
                                            val dFull = kotlin.math.abs((dragHeightDp - fullHeight).value)
                                            val nextState = when {
                                                dHidden <= dHalf && dHidden <= dFull -> PlaceSheetState.HIDDEN
                                                dFull <= dHalf -> PlaceSheetState.FULL
                                                else -> PlaceSheetState.HALF
                                            }
                                            sheetState = nextState
                                            if (nextState == PlaceSheetState.HIDDEN) {
                                                preImeSheetState = null
                                                focusManager.clearFocus()
                                            }
                                        },
                                        onDragCancel = {
                                            isDraggingSheet = false
                                        },
                                    )
                                }
                                .clickable(enabled = sheetState == PlaceSheetState.HIDDEN) {
                                    sheetState = PlaceSheetState.HALF
                                }
                                .padding(top = 8.dp, bottom = 6.dp, start = DatewiseDimens.ScreenMargin, end = 8.dp),
                        ) {
                    // Visible drag handle
                    Box(
                        modifier = Modifier
                            .align(Alignment.CenterHorizontally)
                            .width(40.dp)
                            .height(4.dp)
                            .clip(CircleShape)
                            .background(semantic.softText.copy(alpha = 0.45f)),
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (editing != null) {
                                    "Edit place reminder"
                                } else {
                                    stringResource(R.string.add_place_reminder)
                                },
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            val subtitleText = when {
                                name.isNotBlank() -> name
                                pinLat != null -> "Pin placed"
                                else -> stringResource(R.string.place_pick_a_place)
                            }
                            Text(
                                text = subtitleText,
                                style = MaterialTheme.typography.bodySmall,
                                color = if (pinLat != null || name.isNotBlank()) semantic.place else semantic.softText,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }

                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (editing != null && onDeleteReminder != null && sheetState != PlaceSheetState.HIDDEN) {
                                IconButton(
                                    onClick = { showDeleteConfirm = true },
                                    modifier = Modifier.testTag("place_editor_delete"),
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.DeleteOutline,
                                        contentDescription = stringResource(R.string.cd_delete_event),
                                        tint = semantic.clash,
                                    )
                                }
                            }
                            if (sheetState == PlaceSheetState.HIDDEN) {
                                IconButton(
                                    onClick = { sheetState = PlaceSheetState.HALF },
                                    modifier = Modifier.testTag("place_sheet_open_button"),
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.KeyboardArrowUp,
                                        contentDescription = stringResource(R.string.cd_open_sheet),
                                        tint = MaterialTheme.colorScheme.onSurface,
                                    )
                                }
                            } else {
                                IconButton(
                                    onClick = {
                                        preImeSheetState = null
                                        sheetState = PlaceSheetState.HIDDEN
                                        focusManager.clearFocus()
                                    },
                                    modifier = Modifier.testTag("place_sheet_minimise_button"),
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.KeyboardArrowDown,
                                        contentDescription = stringResource(R.string.cd_minimise_sheet),
                                        tint = semantic.softText,
                                    )
                                }
                            }
                        }
                    }
                }

                // Scrollable form body shown when card is open (Half, Full, or being dragged open)
                if (sheetState != PlaceSheetState.HIDDEN || (isDraggingSheet && dragHeightDp > hiddenHeight + 16.dp)) {
                    HorizontalDivider(color = semantic.cardBorder)
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .verticalScroll(formScrollState)
                            .padding(horizontal = DatewiseDimens.ScreenMargin, vertical = 14.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        Text(
                            text = if (pinLat != null) {
                                "Drag the purple pin on the map to adjust."
                            } else {
                                "Search above, tap and hold on the map, or use where you are."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = semantic.softText,
                        )

                        locationHelperMessage?.let { msg ->
                            Text(
                                text = msg,
                                style = MaterialTheme.typography.bodySmall,
                                color = semantic.headsUp,
                            )
                        }

                        // Place name + Save to My places button
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .bringIntoViewRequester(nameBringIntoView),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            OutlinedTextField(
                                value = name,
                                onValueChange = { name = it },
                                label = { Text("Place name") },
                                placeholder = { Text(stringResource(R.string.place_name_hint)) },
                                singleLine = true,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .onFocusEvent { state ->
                                        if (state.isFocused) {
                                            isCardFieldFocused = true
                                            scope.launch {
                                                nameBringIntoView.bringIntoView()
                                                delay(220L)
                                                nameBringIntoView.bringIntoView()
                                            }
                                        }
                                    }
                                    .testTag("place_name_input"),
                            )
                            if (pinLat != null && pinLng != null) {
                                IconButton(
                                    onClick = {
                                        customMyPlaceName = name
                                        showSaveMyPlaceDialog = true
                                    },
                                    modifier = Modifier
                                        .size(48.dp)
                                        .testTag("place_save_my_place_button"),
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.BookmarkAdd,
                                        contentDescription = stringResource(R.string.cd_save_my_place),
                                        tint = semantic.place,
                                    )
                                }
                            }
                        }

                        // Note box
                        OutlinedTextField(
                            value = note,
                            onValueChange = { note = it },
                            label = { Text(stringResource(R.string.place_note_label)) },
                            placeholder = { Text(stringResource(R.string.place_note_hint)) },
                            minLines = 2,
                            maxLines = 4,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .bringIntoViewRequester(noteBringIntoView)
                                .onFocusEvent { state ->
                                    if (state.isFocused) {
                                        isCardFieldFocused = true
                                        scope.launch {
                                            noteBringIntoView.bringIntoView()
                                            delay(220L)
                                            noteBringIntoView.bringIntoView()
                                        }
                                    }
                                }
                                .testTag("place_note_input"),
                        )

                        // Trigger ("When I arrive" / "When I leave")
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                text = "When?",
                                style = MaterialTheme.typography.labelMedium,
                                color = semantic.softText,
                            )
                            FlowRow(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                val triggerOptions = listOf(
                                    PlaceTrigger.ARRIVE to stringResource(R.string.place_trigger_arrive),
                                    PlaceTrigger.LEAVE to stringResource(R.string.place_trigger_leave),
                                )
                                triggerOptions.forEach { (option, label) ->
                                    FilterChip(
                                        selected = trigger == option,
                                        onClick = { trigger = option },
                                        label = {
                                            Text(
                                                text = label,
                                                style = MaterialTheme.typography.labelMedium,
                                                modifier = Modifier.padding(vertical = 4.dp),
                                            )
                                        },
                                        colors = FilterChipDefaults.filterChipColors(
                                            selectedContainerColor = semantic.place.copy(alpha = 0.18f),
                                            selectedLabelColor = semantic.place,
                                        ),
                                        modifier = Modifier
                                            .heightIn(min = 48.dp)
                                            .testTag("place_trigger_${option.name.lowercase()}"),
                                    )
                                }
                            }
                        }

                        // Distance (Close 150 m / Around 300 m / Wide 600 m) — updates map circle immediately
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                text = "How close?",
                                style = MaterialTheme.typography.labelMedium,
                                color = semantic.softText,
                            )
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                val distances = listOf(
                                    150 to stringResource(R.string.place_distance_close),
                                    300 to stringResource(R.string.place_distance_around),
                                    600 to stringResource(R.string.place_distance_wide),
                                )
                                distances.forEach { (meters, label) ->
                                    FilterChip(
                                        selected = radiusMeters == meters,
                                        onClick = { radiusMeters = meters },
                                        label = { Text(label, style = MaterialTheme.typography.labelMedium) },
                                        colors = FilterChipDefaults.filterChipColors(
                                            selectedContainerColor = semantic.place.copy(alpha = 0.18f),
                                            selectedLabelColor = semantic.place,
                                        ),
                                        modifier = Modifier.testTag("place_radius_$meters"),
                                    )
                                }
                            }
                        }

                        // How often
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                text = "How often?",
                                style = MaterialTheme.typography.labelMedium,
                                color = semantic.softText,
                            )
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                val freqOptions = listOf(
                                    PlaceFrequency.JUST_ONCE to stringResource(R.string.place_repeat_once),
                                    PlaceFrequency.EVERY_TIME to stringResource(R.string.place_repeat_every),
                                    PlaceFrequency.ONCE_A_DAY to stringResource(R.string.place_repeat_daily),
                                )
                                freqOptions.forEach { (option, label) ->
                                    FilterChip(
                                        selected = frequency == option,
                                        onClick = { frequency = option },
                                        label = { Text(label, style = MaterialTheme.typography.labelMedium) },
                                        colors = FilterChipDefaults.filterChipColors(
                                            selectedContainerColor = semantic.place.copy(alpha = 0.18f),
                                            selectedLabelColor = semantic.place,
                                        ),
                                        modifier = Modifier.testTag("place_freq_${option.name.lowercase()}"),
                                    )
                                }
                            }
                        }

                        // Only at certain times
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = stringResource(R.string.place_hours_toggle),
                                        style = MaterialTheme.typography.bodyLarge,
                                        color = MaterialTheme.colorScheme.onSurface,
                                    )
                                    Text(
                                        text = "Outside these hours the reminder stays quiet",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = semantic.softText,
                                    )
                                }
                                Switch(
                                    checked = restrictHours,
                                    onCheckedChange = { restrictHours = it },
                                    modifier = Modifier.testTag("place_restrict_hours_switch"),
                                )
                            }

                            AnimatedVisibility(visible = restrictHours) {
                                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    ) {
                                        OutlinedButton(
                                            onClick = {
                                                TimePickerDialog(
                                                    context,
                                                    { _, h, m ->
                                                        startHour = h
                                                        startMinute = m
                                                    },
                                                    startHour,
                                                    startMinute,
                                                    false,
                                                ).show()
                                            },
                                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                                            modifier = Modifier
                                                .weight(1f)
                                                .heightIn(min = 48.dp),
                                            shape = RoundedCornerShape(12.dp),
                                        ) {
                                            Text("From ${PlaceRuleEvaluator.formatHourMinute(startHour, startMinute)}")
                                        }
                                        OutlinedButton(
                                            onClick = {
                                                TimePickerDialog(
                                                    context,
                                                    { _, h, m ->
                                                        endHour = h
                                                        endMinute = m
                                                    },
                                                    endHour,
                                                    endMinute,
                                                    false,
                                                ).show()
                                            },
                                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                                            modifier = Modifier
                                                .weight(1f)
                                                .heightIn(min = 48.dp),
                                            shape = RoundedCornerShape(12.dp),
                                        ) {
                                            Text("To ${PlaceRuleEvaluator.formatHourMinute(endHour, endMinute)}")
                                        }
                                    }
                                    FlowRow(
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        val days = listOf(
                                            1 to "Mon",
                                            2 to "Tue",
                                            3 to "Wed",
                                            4 to "Thu",
                                            5 to "Fri",
                                            6 to "Sat",
                                            7 to "Sun",
                                        )
                                        days.forEach { (num, label) ->
                                            val selected = num in allowedDays
                                            FilterChip(
                                                selected = selected,
                                                onClick = {
                                                    allowedDays = if (selected && allowedDays.size > 1) {
                                                        allowedDays - num
                                                    } else {
                                                        allowedDays + num
                                                    }
                                                },
                                                label = { Text(label, style = MaterialTheme.typography.labelMedium) },
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        // Ring like an alarm switch (default on)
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
                                checked = ringLikeAlarm,
                                onCheckedChange = { ringLikeAlarm = it },
                                modifier = Modifier.testTag("place_ring_like_alarm_switch"),
                            )
                        }

                        // Save Button
                        DatewisePrimaryButton(
                            text = stringResource(R.string.place_save_button),
                            onClick = { attemptSave() },
                            modifier = Modifier.testTag("place_save_button"),
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                    }
                }
            }
        }
            }
        }
    }

    if (showPermissionDialog) {
        PlacePermissionFlowDialog(
            placeEngine = placeEngine,
            reminderScheduler = reminderScheduler,
            onCompleted = { grantedAllTheTime ->
                showPermissionDialog = false
                if (pinLat != null && pinLng != null) {
                    val status = if (grantedAllTheTime) PlaceStatus.WAITING else PlaceStatus.PAUSED
                    onSaveReminder(buildReminderEntity(status))
                }
            },
            onSaveAsPaused = {
                showPermissionDialog = false
                if (pinLat != null && pinLng != null) {
                    onSaveReminder(buildReminderEntity(PlaceStatus.PAUSED))
                }
            },
        )
    }

    if (showSaveMyPlaceDialog && pinLat != null && pinLng != null) {
        AlertDialog(
            onDismissRequest = { showSaveMyPlaceDialog = false },
            title = { Text("Save to My places", style = MaterialTheme.typography.titleLarge) },
            text = {
                OutlinedTextField(
                    value = customMyPlaceName,
                    onValueChange = { customMyPlaceName = it },
                    label = { Text("Name (for example Home, Work)") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val trimmed = customMyPlaceName.trim()
                        if (trimmed.isNotEmpty()) {
                            onSaveMyPlace(trimmed, pinLat!!, pinLng!!)
                        }
                        showSaveMyPlaceDialog = false
                    },
                ) {
                    Text("Save")
                }
            },
            dismissButton = {
                TextButton(onClick = { showSaveMyPlaceDialog = false }) {
                    Text(stringResource(R.string.action_cancel))
                }
            },
        )
    }

    if (showDeleteConfirm && editing != null && onDeleteReminder != null) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            title = {
                Text(
                    text = stringResource(R.string.place_delete_confirm),
                    style = MaterialTheme.typography.titleLarge,
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showDeleteConfirm = false
                        onDeleteReminder(editing.id)
                        onBack()
                    },
                    modifier = Modifier.testTag("place_delete_confirm_button"),
                ) {
                    Text(stringResource(R.string.action_delete), color = semantic.clash)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirm = false }) {
                    Text(stringResource(R.string.action_cancel))
                }
            },
        )
    }
}
