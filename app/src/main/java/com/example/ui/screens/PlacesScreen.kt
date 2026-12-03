package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.FormatListBulleted
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.LocationOn
import androidx.compose.material.icons.outlined.Map
import androidx.compose.material.icons.outlined.MyLocation
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.example.R
import com.example.data.local.PlaceReminderEntity
import com.example.data.local.PlaceStatus
import com.example.ui.components.DatewiseCard
import com.example.ui.components.DatewisePrimaryButton
import com.example.ui.components.FOCUSED_MAP_ZOOM
import com.example.ui.components.LocationPausedBanner
import com.example.ui.components.OsmOverviewMap
import com.example.ui.components.PlaceReminderCard
import com.example.ui.theme.DatewiseDimens
import com.example.ui.theme.DatewiseThemeTokens
import kotlinx.coroutines.launch

@Composable
fun PlacesScreen(
    reminders: List<PlaceReminderEntity>,
    showLocationPausedBanner: Boolean,
    isDarkTheme: Boolean,
    onGetLastKnownLocation: suspend () -> Pair<Double, Double>?,
    onRequestCurrentLocation: suspend () -> Pair<Double, Double>?,
    onReminderClick: (Long) -> Unit,
    onAddPlaceReminder: () -> Unit,
    onOpenCheckPlaceReminders: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val semantic = DatewiseThemeTokens.semantic
    val scope = rememberCoroutineScope()

    var showMapView by remember { mutableStateOf(false) }
    var selectedMapReminder by remember { mutableStateOf<PlaceReminderEntity?>(null) }
    var cameraTarget by remember { mutableStateOf<Pair<Double, Double>?>(null) }
    var cameraZoom by remember { mutableDoubleStateOf(FOCUSED_MAP_ZOOM) }
    var cameraMoveNonce by remember { mutableIntStateOf(0) }
    var hasInitializedMapCenter by remember { mutableStateOf(false) }

    val waiting = remember(reminders) { reminders.filter { it.placeStatus == PlaceStatus.WAITING } }
    val paused = remember(reminders) { reminders.filter { it.placeStatus == PlaceStatus.PAUSED } }
    val done = remember(reminders) { reminders.filter { it.placeStatus == PlaceStatus.DONE } }

    // When entering Map view for the first time, centre on user's last known location at zoom 16 if allowed;
    // otherwise OsmOverviewMap stays centred on Abuja, Nigeria at zoom 12.
    LaunchedEffect(showMapView) {
        if (showMapView && !hasInitializedMapCenter) {
            hasInitializedMapCenter = true
            val lastKnown = onGetLastKnownLocation()
            if (lastKnown != null) {
                cameraTarget = lastKnown
                cameraZoom = FOCUSED_MAP_ZOOM
                cameraMoveNonce += 1
            }
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding(),
    ) {
        // Fixed header with "Places" title and List / Map switch always visible on top
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.background)
                .zIndex(2f)
                .padding(horizontal = DatewiseDimens.ScreenMargin, vertical = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.nav_places),
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.onBackground,
            )

            OutlinedButton(
                onClick = {
                    showMapView = !showMapView
                    selectedMapReminder = null
                },
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, semantic.cardBorder),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                modifier = Modifier
                    .height(48.dp)
                    .testTag("places_toggle_map_list"),
            ) {
                Icon(
                    imageVector = if (showMapView) {
                        Icons.AutoMirrored.Outlined.FormatListBulleted
                    } else {
                        Icons.Outlined.Map
                    },
                    contentDescription = stringResource(R.string.cd_toggle_map_list),
                    tint = semantic.place,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(modifier = Modifier.size(6.dp))
                Text(
                    text = if (showMapView) "List" else "Map",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onBackground,
                )
            }
        }

        if (showLocationPausedBanner) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.background)
                    .zIndex(2f)
                    .padding(horizontal = DatewiseDimens.ScreenMargin)
                    .padding(bottom = 10.dp),
            ) {
                LocationPausedBanner(onTurnOn = onOpenCheckPlaceReminders)
            }
        }

        // Fixed clipped content area strictly below the header and above the bottom bar
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .clipToBounds(),
        ) {
            if (showMapView) {
                OsmOverviewMap(
                    reminders = waiting,
                    cameraTarget = cameraTarget,
                    cameraZoom = cameraZoom,
                    cameraMoveNonce = cameraMoveNonce,
                    isDarkTheme = isDarkTheme,
                    onSelectReminder = { reminder -> selectedMapReminder = reminder },
                    modifier = Modifier.fillMaxSize(),
                )

                // Centre-on-me floating button
                Surface(
                    onClick = {
                        scope.launch {
                            val loc = onRequestCurrentLocation()
                            if (loc != null) {
                                cameraTarget = loc
                                cameraZoom = FOCUSED_MAP_ZOOM
                                cameraMoveNonce += 1
                            }
                        }
                    },
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, semantic.cardBorder),
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(16.dp)
                        .size(48.dp)
                        .testTag("places_map_center_me"),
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

                // Selected place card overlay at bottom of map
                selectedMapReminder?.let { active ->
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .padding(16.dp),
                    ) {
                        Box(modifier = Modifier.fillMaxWidth()) {
                            PlaceReminderCard(
                                reminder = active,
                                onClick = { onReminderClick(active.id) },
                                modifier = Modifier.testTag("places_map_selected_card"),
                            )
                            IconButton(
                                onClick = { selectedMapReminder = null },
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .padding(4.dp)
                                    .size(40.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Close,
                                    contentDescription = stringResource(R.string.cd_close),
                                    tint = semantic.softText,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(
                        start = DatewiseDimens.ScreenMargin,
                        end = DatewiseDimens.ScreenMargin,
                        top = 4.dp,
                        bottom = 28.dp,
                    ),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    if (reminders.isEmpty()) {
                        item(key = "places_empty") {
                            DatewiseCard(
                                modifier = Modifier
                                    .padding(top = 8.dp)
                                    .testTag("places_empty_card"),
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 20.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(12.dp),
                                ) {
                                    Surface(
                                        shape = CircleShape,
                                        color = semantic.place.copy(alpha = 0.16f),
                                        modifier = Modifier.size(56.dp),
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Icon(
                                                imageVector = Icons.Outlined.LocationOn,
                                                contentDescription = stringResource(R.string.cd_place_pin),
                                                tint = semantic.place,
                                                modifier = Modifier.size(28.dp),
                                            )
                                        }
                                    }
                                    Text(
                                        text = stringResource(R.string.places_empty),
                                        style = MaterialTheme.typography.bodyLarge,
                                        color = semantic.softText,
                                        textAlign = TextAlign.Center,
                                    )
                                    Spacer(modifier = Modifier.height(4.dp))
                                    DatewisePrimaryButton(
                                        text = stringResource(R.string.add_place_reminder),
                                        onClick = onAddPlaceReminder,
                                        modifier = Modifier.testTag("places_empty_add_button"),
                                    )
                                }
                            }
                        }
                    } else {
                        if (waiting.isNotEmpty()) {
                            item(key = "section_waiting") {
                                Text(
                                    text = "Waiting",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = semantic.softText,
                                    modifier = Modifier.padding(top = 4.dp, start = 2.dp),
                                )
                            }
                            items(waiting, key = { "waiting_${it.id}" }) { reminder ->
                                PlaceReminderCard(
                                    reminder = reminder,
                                    onClick = { onReminderClick(reminder.id) },
                                )
                            }
                        }

                        if (paused.isNotEmpty()) {
                            item(key = "section_paused") {
                                Text(
                                    text = "Paused",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = semantic.softText,
                                    modifier = Modifier.padding(top = 8.dp, start = 2.dp),
                                )
                            }
                            items(paused, key = { "paused_${it.id}" }) { reminder ->
                                PlaceReminderCard(
                                    reminder = reminder,
                                    onClick = { onReminderClick(reminder.id) },
                                )
                            }
                        }

                        if (done.isNotEmpty()) {
                            item(key = "section_done") {
                                Text(
                                    text = "Done",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = semantic.softText,
                                    modifier = Modifier.padding(top = 8.dp, start = 2.dp),
                                )
                            }
                            items(done, key = { "done_${it.id}" }) { reminder ->
                                PlaceReminderCard(
                                    reminder = reminder,
                                    onClick = { onReminderClick(reminder.id) },
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
