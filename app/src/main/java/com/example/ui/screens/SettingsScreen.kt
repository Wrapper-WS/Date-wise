package com.example.ui.screens

import android.content.Intent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Alarm
import androidx.compose.material.icons.outlined.BatteryChargingFull
import androidx.compose.material.icons.outlined.CalendarToday
import androidx.compose.material.icons.outlined.DarkMode
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.LocationOn
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.WbSunny
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.BuildConfig
import com.example.R
import com.example.data.local.EventEntity
import com.example.data.prefs.ReminderStyle
import com.example.data.prefs.UserPreferences
import com.example.domain.ScheduleExporter
import com.example.places.PlaceReadinessState
import com.example.reminders.ReminderScheduler
import com.example.ui.theme.DatewiseDimens
import com.example.ui.theme.DatewiseThemeTokens
import com.example.ui.theme.ThemeMode

@Composable
fun SettingsScreen(
    preferences: UserPreferences,
    events: List<EventEntity>,
    reminderScheduler: ReminderScheduler,
    placeReadiness: PlaceReadinessState,
    placeRemindersSupported: Boolean,
    maskedSavedReadingKey: String,
    onOpenAppearance: () -> Unit,
    onOpenFlyerReading: () -> Unit,
    onOpenDefaultReminders: () -> Unit,
    onOpenAlarmStyle: () -> Unit,
    onOpenKeepOnTime: () -> Unit,
    onOpenDailySummaries: () -> Unit,
    onOpenScheduleWarnings: () -> Unit,
    onOpenPhoneCalendar: () -> Unit,
    onOpenPlaceReminders: () -> Unit,
    onOpenPrivacyAndData: () -> Unit,
    onOpenAbout: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val semantic = DatewiseThemeTokens.semantic
    val listState = rememberLazyListState()

    var alarmReadiness by remember { mutableStateOf(reminderScheduler.checkAlarmReadiness()) }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                alarmReadiness = reminderScheduler.checkAlarmReadiness()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val appearanceSummary = when (preferences.themeMode) {
        ThemeMode.SYSTEM -> stringResource(R.string.settings_theme_follows_phone)
        ThemeMode.NIGHT -> stringResource(R.string.theme_night)
        ThemeMode.DAY -> stringResource(R.string.theme_day)
    }

    val hasKey = maskedSavedReadingKey.isNotEmpty()
    val flyerSummary = if (hasKey) {
        stringResource(R.string.settings_key_saved_short)
    } else {
        stringResource(R.string.settings_not_set_up)
    }

    val defaultRemindersCount = listOf(
        preferences.defaultReminderDayBefore,
        preferences.defaultReminderTwoHours,
        preferences.defaultReminderThirtyMins,
        preferences.defaultReminderMorningOf,
    ).count { it }
    val defaultRemindersSummary = if (defaultRemindersCount == 0) {
        "Off"
    } else {
        "$defaultRemindersCount on"
    }

    val alarmStyleSummary = when (preferences.reminderStyle) {
        ReminderStyle.ALARM -> "Alarm, ${preferences.alarmSnoozeMinutes} min snooze"
        ReminderStyle.LOUD_NOTIFICATION -> stringResource(R.string.settings_style_loud)
        ReminderStyle.QUIET_NOTIFICATION -> stringResource(R.string.settings_style_quiet)
    }

    val keepOnTimeReady = alarmReadiness.allReady
    val keepOnTimeSummary = if (keepOnTimeReady) {
        stringResource(R.string.place_check_ready)
    } else {
        stringResource(R.string.settings_needs_a_look)
    }

    val dailySummariesSummary =
        "Morning ${if (preferences.morningSummaryEnabled) "on" else "off"}, Sunday ${if (preferences.sundayLookAheadEnabled) "on" else "off"}"

    val scheduleWarningsSummary = "${preferences.tightGapMinutes} minutes"

    val phoneCalendarSummary = when {
        preferences.checkPhoneCalendarForClashes && preferences.addEventsToPhoneCalendar ->
            "Checking clashes and adding events"
        preferences.checkPhoneCalendarForClashes -> "Checking clashes"
        preferences.addEventsToPhoneCalendar -> "Adding events"
        else -> "Off"
    }

    val placeSummary = when {
        !placeRemindersSupported -> "Off"
        !preferences.placeRemindersEnabled -> "Off"
        else -> "On, ${preferences.placeDefaultRadiusMeters} m"
    }
    val placeLocationNeedsAttention = placeRemindersSupported &&
        preferences.placeRemindersEnabled &&
        !placeReadiness.allLocationReady

    LazyColumn(
        state = listState,
        modifier = modifier
            .fillMaxSize()
            .statusBarsPadding(),
        contentPadding = PaddingValues(
            start = DatewiseDimens.ScreenMargin,
            end = DatewiseDimens.ScreenMargin,
            top = 12.dp,
            bottom = 28.dp,
        ),
        verticalArrangement = Arrangement.spacedBy(0.dp),
    ) {
        item(key = "settings_title") {
            Text(
                text = stringResource(R.string.nav_settings),
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.onBackground,
            )
            Spacer(modifier = Modifier.height(20.dp))
        }

        // Group 1: Look and reading
        item(key = "group_look_reading") {
            SettingsGroupHeading(title = stringResource(R.string.settings_group_look_reading))
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SettingsHubRow(
                    icon = Icons.Outlined.DarkMode,
                    iconTint = MaterialTheme.colorScheme.primary,
                    title = stringResource(R.string.settings_theme_title),
                    summary = appearanceSummary,
                    onClick = onOpenAppearance,
                    tag = "settings_row_appearance",
                )
                SettingsHubRow(
                    icon = Icons.Outlined.Key,
                    iconTint = MaterialTheme.colorScheme.primary,
                    title = stringResource(R.string.settings_flyer_reading_title),
                    summary = flyerSummary,
                    summaryColor = if (hasKey) semantic.free else semantic.headsUp,
                    showAmberDot = !hasKey,
                    onClick = onOpenFlyerReading,
                    tag = "settings_row_flyer_reading",
                )
            }
            Spacer(modifier = Modifier.height(24.dp))
        }

        // Group 2: Reminders
        item(key = "group_reminders") {
            SettingsGroupHeading(title = stringResource(R.string.settings_group_reminders))
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SettingsHubRow(
                    icon = Icons.Outlined.NotificationsActive,
                    iconTint = MaterialTheme.colorScheme.primary,
                    title = stringResource(R.string.settings_default_reminders_title),
                    summary = defaultRemindersSummary,
                    onClick = onOpenDefaultReminders,
                    tag = "settings_row_default_reminders",
                )
                SettingsHubRow(
                    icon = Icons.Outlined.Alarm,
                    iconTint = MaterialTheme.colorScheme.primary,
                    title = stringResource(R.string.settings_alarm_style_title),
                    summary = alarmStyleSummary,
                    onClick = onOpenAlarmStyle,
                    tag = "settings_row_alarm_style",
                )
                SettingsHubRow(
                    icon = Icons.Outlined.BatteryChargingFull,
                    iconTint = semantic.headsUp,
                    title = stringResource(R.string.settings_keep_on_time_title),
                    summary = keepOnTimeSummary,
                    summaryColor = if (keepOnTimeReady) semantic.softText else semantic.headsUp,
                    showAmberDot = !keepOnTimeReady,
                    onClick = onOpenKeepOnTime,
                    tag = "settings_row_keep_on_time",
                )
                SettingsHubRow(
                    icon = Icons.Outlined.WbSunny,
                    iconTint = MaterialTheme.colorScheme.primary,
                    title = stringResource(R.string.settings_daily_summaries_title),
                    summary = dailySummariesSummary,
                    onClick = onOpenDailySummaries,
                    tag = "settings_row_daily_summaries",
                )
                SettingsHubRow(
                    icon = Icons.Outlined.Schedule,
                    iconTint = MaterialTheme.colorScheme.primary,
                    title = stringResource(R.string.settings_schedule_warnings_title),
                    summary = scheduleWarningsSummary,
                    onClick = onOpenScheduleWarnings,
                    tag = "settings_row_schedule_warnings",
                )
            }
            Spacer(modifier = Modifier.height(24.dp))
        }

        // Group 3: Calendar and places
        item(key = "group_calendar_places") {
            SettingsGroupHeading(title = stringResource(R.string.settings_group_calendar_places))
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SettingsHubRow(
                    icon = Icons.Outlined.CalendarToday,
                    iconTint = MaterialTheme.colorScheme.primary,
                    title = stringResource(R.string.settings_phone_calendar_title),
                    summary = phoneCalendarSummary,
                    onClick = onOpenPhoneCalendar,
                    tag = "settings_row_phone_calendar",
                )
                SettingsHubRow(
                    icon = Icons.Outlined.LocationOn,
                    iconTint = semantic.place,
                    title = stringResource(R.string.settings_place_reminders),
                    summary = placeSummary,
                    showAmberDot = placeLocationNeedsAttention,
                    onClick = onOpenPlaceReminders,
                    tag = "settings_row_place_reminders",
                )
            }
            Spacer(modifier = Modifier.height(24.dp))
        }

        // Group 4: Your data
        item(key = "group_your_data") {
            SettingsGroupHeading(title = stringResource(R.string.settings_group_your_data))
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SettingsHubRow(
                    icon = Icons.Outlined.Share,
                    iconTint = MaterialTheme.colorScheme.primary,
                    title = stringResource(R.string.settings_share_schedule),
                    summary = stringResource(R.string.settings_share_schedule_summary),
                    showArrow = false,
                    onClick = {
                        val exported = ScheduleExporter.formatUpcomingSchedule(events)
                        val shareIntent = Intent(Intent.ACTION_SEND).apply {
                            type = "text/plain"
                            putExtra(Intent.EXTRA_TEXT, exported)
                        }
                        context.startActivity(Intent.createChooser(shareIntent, "Share my schedule"))
                    },
                    tag = "settings_row_share_schedule",
                )
                SettingsHubRow(
                    icon = Icons.Outlined.Shield,
                    iconTint = MaterialTheme.colorScheme.primary,
                    title = stringResource(R.string.settings_privacy_data_title),
                    summary = stringResource(R.string.settings_privacy_data_summary),
                    onClick = onOpenPrivacyAndData,
                    tag = "settings_row_privacy_data",
                )
                SettingsHubRow(
                    icon = Icons.Outlined.Info,
                    iconTint = MaterialTheme.colorScheme.primary,
                    title = stringResource(R.string.settings_about_title),
                    summary = "Version ${BuildConfig.VERSION_NAME}",
                    onClick = onOpenAbout,
                    tag = "settings_row_about",
                )
            }
        }
    }
}

@Composable
private fun SettingsGroupHeading(title: String) {
    Text(
        text = title,
        style = MaterialTheme.typography.labelMedium,
        color = DatewiseThemeTokens.semantic.softText,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.padding(start = 4.dp, bottom = 8.dp),
    )
}

@Composable
private fun SettingsHubRow(
    icon: ImageVector,
    iconTint: Color,
    title: String,
    summary: String,
    onClick: () -> Unit,
    tag: String,
    summaryColor: Color = DatewiseThemeTokens.semantic.softText,
    showAmberDot: Boolean = false,
    showArrow: Boolean = true,
) {
    val semantic = DatewiseThemeTokens.semantic
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(DatewiseDimens.CardCorner),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, semantic.cardBorder),
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 64.dp)
            .testTag(tag),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(iconTint.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = iconTint,
                    modifier = Modifier.size(24.dp),
                )
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    if (showAmberDot) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(semantic.headsUp),
                        )
                    }
                    Text(
                        text = summary,
                        style = MaterialTheme.typography.bodySmall,
                        color = summaryColor,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            if (showArrow) {
                Icon(
                    imageVector = Icons.AutoMirrored.Outlined.KeyboardArrowRight,
                    contentDescription = null,
                    tint = semantic.softText,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SettingsSubScreenScaffold(
    title: String,
    onBack: () -> Unit,
    listState: LazyListState = rememberLazyListState(),
    applyImePadding: Boolean = false,
    content: LazyListScope.() -> Unit,
) {
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleLarge,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                navigationIcon = {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.testTag("settings_sub_back"),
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
        val listModifier = Modifier
            .fillMaxSize()
            .padding(innerPadding)
            .let { if (applyImePadding) it.imePadding() else it }

        LazyColumn(
            state = listState,
            modifier = listModifier,
            contentPadding = PaddingValues(
                start = DatewiseDimens.ScreenMargin,
                end = DatewiseDimens.ScreenMargin,
                top = 8.dp,
                bottom = 28.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            content = content,
        )
    }
}

@Composable
internal fun SettingsToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    tag: String,
) {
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
                .padding(end = 12.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = DatewiseThemeTokens.semantic.softText,
            )
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = Modifier.testTag(tag),
        )
    }
}

@Composable
internal fun SettingsOptionChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val semantic = DatewiseThemeTokens.semantic
    val containerColor = if (selected) {
        MaterialTheme.colorScheme.primaryContainer
    } else {
        MaterialTheme.colorScheme.surface
    }
    val borderColor = if (selected) {
        MaterialTheme.colorScheme.primary.copy(alpha = 0.65f)
    } else {
        semantic.cardBorder
    }
    val contentColor = if (selected) {
        MaterialTheme.colorScheme.onPrimaryContainer
    } else {
        MaterialTheme.colorScheme.onSurface
    }

    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(10.dp),
        color = containerColor,
        border = BorderStroke(1.dp, borderColor),
        modifier = modifier.heightIn(min = 48.dp),
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 10.dp),
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = contentColor,
                maxLines = 1,
                softWrap = false,
                textAlign = TextAlign.Center,
            )
        }
    }
}

@Composable
internal fun <T> SettingsOptionChipRow(
    options: List<Pair<T, String>>,
    selectedValue: T,
    onSelect: (T) -> Unit,
    tagPrefix: String,
) {
    val chipStyle = MaterialTheme.typography.labelMedium
    val textMeasurer = rememberTextMeasurer()
    val density = LocalDensity.current

    BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
        val count = options.size.coerceAtLeast(1)
        val totalGap = 8.dp * (count - 1)
        val slotWidthPx = with(density) { ((maxWidth - totalGap) / count - 16.dp).toPx() }
        val allFitOneRow = remember(options, chipStyle, slotWidthPx) {
            options.all { (_, label) ->
                textMeasurer.measure(
                    text = label,
                    style = chipStyle,
                    maxLines = 1,
                    softWrap = false,
                ).size.width <= slotWidthPx
            }
        }

        if (allFitOneRow) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(IntrinsicSize.Max),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                options.forEach { (value, label) ->
                    SettingsOptionChip(
                        label = label,
                        selected = selectedValue == value,
                        onClick = { onSelect(value) },
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .testTag("$tagPrefix$value"),
                    )
                }
            }
        } else {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                options.chunked(2).forEach { rowItems ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(IntrinsicSize.Max),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        rowItems.forEach { (value, label) ->
                            SettingsOptionChip(
                                label = label,
                                selected = selectedValue == value,
                                onClick = { onSelect(value) },
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxHeight()
                                    .testTag("$tagPrefix$value"),
                            )
                        }
                        if (rowItems.size == 1) {
                            Spacer(modifier = Modifier.weight(1f))
                        }
                    }
                }
            }
        }
    }
}
