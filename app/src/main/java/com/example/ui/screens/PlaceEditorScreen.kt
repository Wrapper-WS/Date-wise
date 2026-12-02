package com.example.ui.screens

import android.app.TimePickerDialog
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.BookmarkAdd
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DeleteOutline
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
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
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
import com.example.ui.components.OsmSinglePinMap
import com.example.ui.components.PlacePermissionFlowDialog
import com.example.ui.theme.DatewiseDimens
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

private val DEFAULT_MY_PLACE_PRESETS = listOf("Home", "Work", "Church", "Campus", "Market")

@OptIn(ExperimentalLayoutApi::class)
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
    val semantic = DatewiseThemeTokens.semantic
    val scope = rememberCoroutineScope()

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

    var searchQuery by remember(seed) { mutableStateOf(seed.prefillSearchQuery) }
    var isSearching by remember { mutableStateOf(false) }
    var searchResults by remember { mutableStateOf<List<PlaceSearchResult>>(emptyList()) }
    var showNotFound by remember { mutableStateOf(false) }

    var mapCenter by remember { mutableStateOf(DEFAULT_MAP_LAT to DEFAULT_MAP_LNG) }
    var cameraTarget by remember(seed) {
        mutableStateOf(
            if (pinLat != null && pinLng != null) pinLat!! to pinLng!! else null,
        )
    }
    var cameraMoveNonce by remember { mutableIntStateOf(if (cameraTarget != null) 1 else 0) }

    var showPermissionDialog by remember { mutableStateOf(false) }
    var showDeleteConfirm by remember { mutableStateOf(false) }
    var showSaveMyPlaceDialog by remember { mutableStateOf(false) }
    var customMyPlaceName by remember { mutableStateOf("") }
    var locationHelperMessage by remember { mutableStateOf<String?>(null) }

    // Auto-search when launched from EventDetailScreen ("Remind me near this place")
    LaunchedEffect(seed.prefillSearchQuery) {
        val autoQuery = seed.prefillSearchQuery.trim()
        if (autoQuery.isNotEmpty() && pinLat == null) {
            isSearching = true
            val found = NominatimSearchService.searchPlaces(autoQuery, mapCenter.first, mapCenter.second)
            isSearching = false
            val first = found.firstOrNull()
            if (first != null) {
                pinLat = first.latitude
                pinLng = first.longitude
                if (name.isBlank()) name = first.name
                cameraTarget = first.latitude to first.longitude
                cameraMoveNonce += 1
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
        val results = NominatimSearchService.searchPlaces(trimmed, mapCenter.first, mapCenter.second)
        isSearching = false
        searchResults = results
        showNotFound = results.isEmpty()
    }

    fun buildReminderEntity(statusOverride: PlaceStatus): PlaceReminderEntity {
        val lat = pinLat ?: mapCenter.first
        val lng = pinLng ?: mapCenter.second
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

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .windowInsetsPadding(WindowInsets.safeDrawing),
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Top Map Region (44% height so map, search bar, My places, and pin are spacious and interactive)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(0.46f),
            ) {
                OsmSinglePinMap(
                    latitude = pinLat,
                    longitude = pinLng,
                    radiusMeters = radiusMeters,
                    cameraTarget = cameraTarget,
                    cameraMoveNonce = cameraMoveNonce,
                    isDarkTheme = isDarkTheme,
                    onPinMoved = { lat, lng ->
                        pinLat = lat
                        pinLng = lng
                        locationHelperMessage = null
                        scope.launch {
                            val reverse = NominatimSearchService.reverseLookupName(lat, lng)
                            if (!reverse.isNullOrBlank() && name.isBlank()) {
                                name = reverse
                            }
                        }
                    },
                    onMapCenterChanged = { lat, lng -> mapCenter = lat to lng },
                    modifier = Modifier.fillMaxSize(),
                )

                // Floating Top Section: My Places Chips + Floating Search Bar (16 dp from top, 14 dp corners)
                Column(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .fillMaxWidth()
                        .padding(top = 12.dp, start = 16.dp, end = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    // My places chips above search box (Section 4.3)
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
                                        cameraTarget = existing.latitude to existing.longitude
                                        cameraMoveNonce += 1
                                        locationHelperMessage = null
                                    } else if (pinLat != null && pinLng != null) {
                                        onSaveMyPlace(chipName, pinLat!!, pinLng!!)
                                        if (name.isBlank()) name = chipName
                                    } else {
                                        locationHelperMessage = "Drop a pin first, then tap $chipName to save it."
                                    }
                                },
                                shape = RoundedCornerShape(12.dp),
                                color = if (existing != null) {
                                    MaterialTheme.colorScheme.surface
                                } else {
                                    MaterialTheme.colorScheme.surface.copy(alpha = 0.88f)
                                },
                                border = BorderStroke(
                                    1.dp,
                                    if (existing != null) semantic.place.copy(alpha = 0.7f) else semantic.cardBorder,
                                ),
                                modifier = Modifier.testTag("my_place_chip_${chipName.lowercase()}"),
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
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

                    // Floating Search Bar (card style, 14 dp corners)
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
                                androidx.compose.foundation.text.BasicTextField(
                                    value = searchQuery,
                                    onValueChange = { searchQuery = it },
                                    singleLine = true,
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
                                Column {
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
                                                        cameraTarget = result.latitude to result.longitude
                                                        cameraMoveNonce += 1
                                                        searchResults = emptyList()
                                                        showNotFound = false
                                                        locationHelperMessage = null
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
                }

                // Bottom-right "Use where I am now" button on the map
                Surface(
                    onClick = {
                        scope.launch {
                            val loc = onRequestCurrentLocation()
                            if (loc != null) {
                                pinLat = loc.first
                                pinLng = loc.second
                                cameraTarget = loc
                                cameraMoveNonce += 1
                                locationHelperMessage = null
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
                        .align(Alignment.BottomEnd)
                        .padding(14.dp)
                        .heightIn(min = 48.dp)
                        .testTag("place_use_my_spot_button"),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.MyLocation,
                            contentDescription = stringResource(R.string.cd_my_location),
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
            }

            // Bottom Sheet Details Panel (all steps in Section 4.3 on one calm scrollable sheet)
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(0.54f),
                shape = RoundedCornerShape(
                    topStart = DatewiseDimens.SheetTopCorner,
                    topEnd = DatewiseDimens.SheetTopCorner,
                ),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, semantic.cardBorder),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = DatewiseDimens.ScreenMargin, vertical = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    // Sheet Header + hint
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (editing != null) "Edit place reminder" else stringResource(R.string.add_place_reminder),
                                style = MaterialTheme.typography.titleLarge,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = if (pinLat != null) {
                                    "Pin placed. Drag the purple pin on the map to adjust."
                                } else {
                                    "Search above, tap and hold on the map, or use where you are."
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = semantic.softText,
                            )
                        }
                        if (editing != null && onDeleteReminder != null) {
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
                    }

                    locationHelperMessage?.let { msg ->
                        Text(
                            text = msg,
                            style = MaterialTheme.typography.bodySmall,
                            color = semantic.headsUp,
                        )
                    }

                    // Step 2: Place name + Save as My place button
                    Row(
                        modifier = Modifier.fillMaxWidth(),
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

                    // Step 3: Note box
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
                            .testTag("place_note_input"),
                    )

                    // Step 4: Trigger ("When I arrive" / "When I leave")
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = "When?",
                            style = MaterialTheme.typography.labelMedium,
                            color = semantic.softText,
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            val triggerOptions = listOf(
                                PlaceTrigger.ARRIVE to stringResource(R.string.place_trigger_arrive),
                                PlaceTrigger.LEAVE to stringResource(R.string.place_trigger_leave),
                            )
                            triggerOptions.forEach { (option, label) ->
                                val selected = trigger == option
                                FilterChip(
                                    selected = selected,
                                    onClick = { trigger = option },
                                    label = { Text(label, style = MaterialTheme.typography.labelMedium) },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = semantic.place.copy(alpha = 0.18f),
                                        selectedLabelColor = semantic.place,
                                    ),
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("place_trigger_${option.name.lowercase()}"),
                                )
                            }
                        }
                    }

                    // Step 5: Distance (Close 150 m / Around 300 m / Wide 600 m)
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

                    // Step 6: How often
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

                    // Step 7: Only at certain times?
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
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(48.dp),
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
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(48.dp),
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

                    // Step 8: Big Save Button
                    DatewisePrimaryButton(
                        text = stringResource(R.string.place_save_button),
                        onClick = { attemptSave() },
                        modifier = Modifier.testTag("place_save_button"),
                    )
                    Spacer(modifier = Modifier.height(8.dp))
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
