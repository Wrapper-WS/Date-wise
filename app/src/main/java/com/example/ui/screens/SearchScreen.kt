package com.example.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.local.EventEntity
import com.example.data.local.EventStatus
import com.example.domain.DateTimeFormatting
import com.example.ui.components.DatewiseCard
import com.example.ui.components.EventListCard
import com.example.ui.theme.DatewiseDimens
import com.example.ui.theme.DatewiseThemeTokens

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SearchScreen(
    events: List<EventEntity>,
    onBack: () -> Unit,
    onEventClick: (Long) -> Unit,
) {
    val semantic = DatewiseThemeTokens.semantic
    var query by remember { mutableStateOf("") }
    var statusFilter by remember { mutableStateOf<EventStatus?>(null) }

    val filtered = remember(events, query, statusFilter) {
        val q = query.trim().lowercase()
        events.filter { ev ->
            val matchesStatus = statusFilter == null || ev.eventStatus == statusFilter
            val matchesQuery = q.isEmpty() ||
                ev.title.lowercase().contains(q) ||
                ev.venue.lowercase().contains(q) ||
                ev.address.lowercase().contains(q) ||
                ev.organizer.lowercase().contains(q) ||
                ev.dressCode.lowercase().contains(q) ||
                ev.notes.lowercase().contains(q) ||
                DateTimeFormatting.formatDateIso(ev.startDate).lowercase().contains(q)
            matchesStatus && matchesQuery
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = stringResource(R.string.search_title),
                        style = MaterialTheme.typography.titleLarge,
                    )
                },
                navigationIcon = {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.testTag("search_back"),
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
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item(key = "search_input") {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = {
                        Text(
                            text = stringResource(R.string.search_placeholder),
                            color = semantic.softText,
                        )
                    },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Outlined.Search,
                            contentDescription = null,
                        )
                    },
                    trailingIcon = {
                        if (query.isNotEmpty()) {
                            IconButton(onClick = { query = "" }) {
                                Icon(
                                    imageVector = Icons.Outlined.Close,
                                    contentDescription = stringResource(R.string.cd_close),
                                )
                            }
                        }
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(DatewiseDimens.CardCorner),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("search_query_input"),
                )
            }

            item(key = "status_filters") {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = statusFilter == null,
                        onClick = { statusFilter = null },
                        label = { Text("All", style = MaterialTheme.typography.labelMedium) },
                    )
                    FilterChip(
                        selected = statusFilter == EventStatus.GOING,
                        onClick = { statusFilter = EventStatus.GOING },
                        label = { Text(stringResource(R.string.status_going), style = MaterialTheme.typography.labelMedium) },
                    )
                    FilterChip(
                        selected = statusFilter == EventStatus.MAYBE,
                        onClick = { statusFilter = EventStatus.MAYBE },
                        label = { Text(stringResource(R.string.status_maybe), style = MaterialTheme.typography.labelMedium) },
                    )
                    FilterChip(
                        selected = statusFilter == EventStatus.NOT_GOING,
                        onClick = { statusFilter = EventStatus.NOT_GOING },
                        label = { Text(stringResource(R.string.status_not_going), style = MaterialTheme.typography.labelMedium) },
                    )
                }
            }

            if (filtered.isEmpty()) {
                item(key = "no_matches") {
                    DatewiseCard {
                        Text(
                            text = if (events.isEmpty()) {
                                stringResource(R.string.empty_home)
                            } else {
                                "No matching events found."
                            },
                            style = MaterialTheme.typography.bodyLarge,
                            color = semantic.softText,
                        )
                    }
                }
            } else {
                items(filtered, key = { it.id }) { ev ->
                    EventListCard(
                        event = ev,
                        hasClash = false,
                        onClick = { onEventClick(ev.id) },
                        showDate = true,
                    )
                }
            }
        }
    }
}
