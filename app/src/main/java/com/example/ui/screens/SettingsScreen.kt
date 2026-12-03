package com.example.ui.screens

import android.Manifest
import android.app.Activity
import android.app.TimePickerDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Alarm
import androidx.compose.material.icons.outlined.BatteryChargingFull
import androidx.compose.material.icons.outlined.CalendarToday
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.CheckCircleOutline
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.LocationOn
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.WifiOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusEvent
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.R
import com.example.data.local.EventEntity
import com.example.data.prefs.ReminderStyle
import com.example.data.prefs.UserPreferences
import com.example.domain.ScheduleExporter
import com.example.places.PlaceRuleEvaluator
import com.example.reminders.DeviceCalendarOption
import com.example.reminders.PhoneCalendarBridge
import com.example.reminders.ReminderScheduler
import com.example.ui.KeyCheckUiState
import com.example.ui.components.DatewiseCard
import com.example.ui.theme.DatewiseDimens
import com.example.ui.theme.DatewiseThemeTokens
import com.example.ui.theme.ThemeMode

@OptIn(ExperimentalLayoutApi::class, ExperimentalFoundationApi::class)
@Composable
fun SettingsScreen(
    preferences: UserPreferences,
    events: List<EventEntity>,
    reminderScheduler: ReminderScheduler,
    phoneCalendarBridge: PhoneCalendarBridge,
    onSetThemeMode: (ThemeMode) -> Unit,
    onSetDefaultReminders: (Boolean, Boolean, Boolean, Boolean) -> Unit,
    onSetMorningSummary: (Boolean) -> Unit,
    onSetSundayLookAhead: (Boolean) -> Unit,
    onSetTightGapMinutes: (Int) -> Unit,
    onTestReminder: () -> Unit,
    onSetReminderStyle: (ReminderStyle) -> Unit = {},
    onSetAlarmSound: (String, String) -> Unit = { _, _ -> },
    onSetAlarmGradualVolume: (Boolean) -> Unit = {},
    onSetAlarmVibrate: (Boolean) -> Unit = {},
    onSetAlarmSnoozeMinutes: (Int) -> Unit = {},
    onSetAlarmRingAgainIfMissed: (Boolean) -> Unit = {},
    onTestAlarm: () -> Unit = {},
    onOpenCheckReminders: () -> Unit = {},
    onSetCheckPhoneCalendar: (Boolean) -> Unit,
    onSetAddPhoneCalendar: (Boolean) -> Unit,
    writableCalendars: List<DeviceCalendarOption>,
    onSelectPhoneCalendar: (Long, String) -> Unit,
    placeRemindersSupported: Boolean = true,
    onSetPlaceRemindersEnabled: (Boolean) -> Unit = {},
    onSetPlaceDefaultRadius: (Int) -> Unit = {},
    onSetPlaceCooldownHours: (Int) -> Unit = {},
    onSetPlaceQuietHours: (Boolean, Int, Int) -> Unit = { _, _, _ -> },
    onOpenCheckPlaceReminders: () -> Unit = {},
    maskedSavedReadingKey: String = "",
    keyCheckState: KeyCheckUiState = KeyCheckUiState.Idle,
    focusFlyerReadingTrigger: Int = 0,
    onSaveReadingKey: (String) -> Unit = {},
    onCheckReadingKey: (String) -> Unit = {},
    onRemoveReadingKey: () -> Unit = {},
    onClearAllData: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val semantic = DatewiseThemeTokens.semantic
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val readingKeyBringIntoView = remember { BringIntoViewRequester() }
    var showClearConfirm by remember { mutableStateOf(false) }
    var showCalendarPicker by remember { mutableStateOf(false) }
    var exactAlarmsAllowed by remember { mutableStateOf(reminderScheduler.canScheduleExactAlarms()) }
    var readingKeyInput by remember { mutableStateOf("") }

    LaunchedEffect(focusFlyerReadingTrigger) {
        if (focusFlyerReadingTrigger > 0) {
            listState.animateScrollToItem(2)
        }
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                exactAlarmsAllowed = reminderScheduler.canScheduleExactAlarms()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val readCalendarLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        onSetCheckPhoneCalendar(granted)
    }

    val writeCalendarLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions(),
    ) { results ->
        val granted = results[Manifest.permission.WRITE_CALENDAR] == true
        onSetAddPhoneCalendar(granted)
    }

    val ringtonePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val data = result.data
            val pickedUri: Uri? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                data?.getParcelableExtra(RingtoneManager.EXTRA_RINGTONE_PICKED_URI, Uri::class.java)
            } else {
                @Suppress("DEPRECATION")
                data?.getParcelableExtra(RingtoneManager.EXTRA_RINGTONE_PICKED_URI)
            }
            val resolvedTitle = if (pickedUri != null) {
                runCatching {
                    RingtoneManager.getRingtone(context, pickedUri)?.getTitle(context)
                }.getOrNull().orEmpty()
            } else {
                ""
            }
            onSetAlarmSound(pickedUri?.toString().orEmpty(), resolvedTitle)
        }
    }

    LazyColumn(
        state = listState,
        modifier = modifier
            .fillMaxSize()
            .statusBarsPadding()
            .imePadding(),
        contentPadding = PaddingValues(
            start = DatewiseDimens.ScreenMargin,
            end = DatewiseDimens.ScreenMargin,
            top = 12.dp,
            bottom = 28.dp,
        ),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item(key = "settings_title") {
            Text(
                text = stringResource(R.string.nav_settings),
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.onBackground,
            )
        }

        // 1. Theme selector
        item(key = "theme_card") {
            DatewiseCard {
                Text(
                    text = stringResource(R.string.settings_theme_title),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Spacer(modifier = Modifier.height(10.dp))
                val fullSystemLabel = stringResource(R.string.theme_system)
                val shortSystemLabel = stringResource(R.string.theme_system_short)
                val nightLabel = stringResource(R.string.theme_night)
                val dayLabel = stringResource(R.string.theme_day)
                val chipStyle = MaterialTheme.typography.labelMedium
                val textMeasurer = rememberTextMeasurer()
                val density = LocalDensity.current

                BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                    val slotWidthPx = with(density) { ((maxWidth - 16.dp) / 3f - 16.dp).toPx() }
                    val followPhoneFits = remember(fullSystemLabel, chipStyle, slotWidthPx) {
                        val measured = textMeasurer.measure(
                            text = fullSystemLabel,
                            style = chipStyle,
                            maxLines = 1,
                            softWrap = false,
                        )
                        measured.size.width <= slotWidthPx
                    }
                    val systemLabel = if (followPhoneFits) fullSystemLabel else shortSystemLabel
                    val modes = listOf(
                        ThemeMode.SYSTEM to systemLabel,
                        ThemeMode.NIGHT to nightLabel,
                        ThemeMode.DAY to dayLabel,
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(IntrinsicSize.Max),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        modes.forEach { (mode, label) ->
                            SettingsOptionChip(
                                label = label,
                                selected = preferences.themeMode == mode,
                                onClick = { onSetThemeMode(mode) },
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxHeight()
                                    .testTag("theme_chip_${mode.name.lowercase()}"),
                            )
                        }
                    }
                }
            }
        }

        // 1b. Flyer reading (in-app Gemini key)
        item(key = "flyer_reading_card") {
            DatewiseCard {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Key,
                        contentDescription = stringResource(R.string.cd_reading_key),
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp),
                    )
                    Text(
                        text = stringResource(R.string.settings_flyer_reading_title),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }

                if (maskedSavedReadingKey.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = stringResource(R.string.settings_key_saved_masked, maskedSavedReadingKey),
                        style = MaterialTheme.typography.labelMedium,
                        color = semantic.free,
                        modifier = Modifier.testTag("flyer_key_masked_display"),
                    )
                }

                Spacer(modifier = Modifier.height(10.dp))

                val keyLabelText = stringResource(R.string.settings_your_reading_key)
                val pasteButtonText = stringResource(R.string.paste_button)
                val keyLabelStyle = MaterialTheme.typography.labelMedium
                val pasteButtonStyle = MaterialTheme.typography.labelLarge
                val keyMeasurer = rememberTextMeasurer()
                val keyDensity = LocalDensity.current

                val pasteFromClipboard: () -> Unit = {
                    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                    val pasted = clipboard?.primaryClip
                        ?.takeIf { it.itemCount > 0 }
                        ?.getItemAt(0)
                        ?.coerceToText(context)
                        ?.toString()
                        .orEmpty()
                    if (pasted.isNotBlank()) {
                        onSaveReadingKey(pasted)
                        readingKeyInput = ""
                    }
                }

                BoxWithConstraints(
                    modifier = Modifier
                        .fillMaxWidth()
                        .bringIntoViewRequester(readingKeyBringIntoView),
                ) {
                    val pasteWidthPx = remember(pasteButtonText, pasteButtonStyle) {
                        keyMeasurer.measure(
                            text = pasteButtonText,
                            style = pasteButtonStyle,
                            maxLines = 1,
                            softWrap = false,
                        ).size.width
                    }
                    val labelWidthPx = remember(keyLabelText, keyLabelStyle) {
                        keyMeasurer.measure(
                            text = keyLabelText,
                            style = keyLabelStyle,
                            maxLines = 1,
                            softWrap = false,
                        ).size.width
                    }
                    val totalRowPx = with(keyDensity) { maxWidth.toPx() }
                    val chromePaddingPx = with(keyDensity) { (28.dp + 36.dp + 8.dp).toPx() }
                    val fitsSideBySide = (pasteWidthPx + labelWidthPx + chromePaddingPx) <= totalRowPx

                    val fieldFocusModifier = Modifier.onFocusEvent { focusState ->
                        if (focusState.isFocused) {
                            scope.launch {
                                readingKeyBringIntoView.bringIntoView()
                                delay(220L)
                                listState.animateScrollToItem(2)
                                readingKeyBringIntoView.bringIntoView()
                            }
                        }
                    }

                    if (fitsSideBySide) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            OutlinedTextField(
                                value = readingKeyInput,
                                onValueChange = { readingKeyInput = it },
                                label = {
                                    Text(
                                        text = keyLabelText,
                                        style = keyLabelStyle,
                                    )
                                },
                                placeholder = {
                                    Text(
                                        text = maskedSavedReadingKey.ifEmpty {
                                            stringResource(R.string.settings_key_placeholder)
                                        },
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = semantic.softText,
                                    )
                                },
                                singleLine = true,
                                visualTransformation = PasswordVisualTransformation(),
                                keyboardOptions = KeyboardOptions(
                                    autoCorrectEnabled = false,
                                    imeAction = ImeAction.Done,
                                ),
                                keyboardActions = KeyboardActions(
                                    onDone = {
                                        if (readingKeyInput.isNotBlank()) {
                                            onSaveReadingKey(readingKeyInput)
                                            readingKeyInput = ""
                                        }
                                    },
                                ),
                                shape = RoundedCornerShape(DatewiseDimens.ButtonCorner),
                                modifier = Modifier
                                    .weight(1f)
                                    .then(fieldFocusModifier)
                                    .testTag("flyer_key_input"),
                            )

                            OutlinedButton(
                                onClick = pasteFromClipboard,
                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
                                modifier = Modifier
                                    .heightIn(min = 54.dp)
                                    .testTag("flyer_key_paste_button"),
                                shape = RoundedCornerShape(DatewiseDimens.ButtonCorner),
                                border = BorderStroke(1.dp, semantic.cardBorder),
                            ) {
                                Text(
                                    text = pasteButtonText,
                                    style = pasteButtonStyle,
                                    maxLines = 1,
                                    softWrap = false,
                                    textAlign = TextAlign.Center,
                                )
                            }
                        }
                    } else {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            OutlinedTextField(
                                value = readingKeyInput,
                                onValueChange = { readingKeyInput = it },
                                label = {
                                    Text(
                                        text = keyLabelText,
                                        style = keyLabelStyle,
                                    )
                                },
                                placeholder = {
                                    Text(
                                        text = maskedSavedReadingKey.ifEmpty {
                                            stringResource(R.string.settings_key_placeholder)
                                        },
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = semantic.softText,
                                    )
                                },
                                singleLine = true,
                                visualTransformation = PasswordVisualTransformation(),
                                keyboardOptions = KeyboardOptions(
                                    autoCorrectEnabled = false,
                                    imeAction = ImeAction.Done,
                                ),
                                keyboardActions = KeyboardActions(
                                    onDone = {
                                        if (readingKeyInput.isNotBlank()) {
                                            onSaveReadingKey(readingKeyInput)
                                            readingKeyInput = ""
                                        }
                                    },
                                ),
                                shape = RoundedCornerShape(DatewiseDimens.ButtonCorner),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .then(fieldFocusModifier)
                                    .testTag("flyer_key_input"),
                            )

                            OutlinedButton(
                                onClick = pasteFromClipboard,
                                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 52.dp)
                                    .testTag("flyer_key_paste_button"),
                                shape = RoundedCornerShape(DatewiseDimens.ButtonCorner),
                                border = BorderStroke(1.dp, semantic.cardBorder),
                            ) {
                                Text(
                                    text = pasteButtonText,
                                    style = pasteButtonStyle,
                                    maxLines = 1,
                                    softWrap = false,
                                    textAlign = TextAlign.Center,
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Button(
                        onClick = {
                            val toCheck = readingKeyInput
                            if (toCheck.isNotBlank()) {
                                readingKeyInput = ""
                            }
                            onCheckReadingKey(toCheck)
                        },
                        enabled = keyCheckState != KeyCheckUiState.Checking,
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 52.dp)
                            .testTag("flyer_key_check_button"),
                        shape = RoundedCornerShape(DatewiseDimens.ButtonCorner),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary,
                        ),
                    ) {
                        if (keyCheckState == KeyCheckUiState.Checking) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.onPrimary,
                            )
                        } else {
                            Text(
                                text = stringResource(R.string.settings_check_my_key),
                                style = MaterialTheme.typography.labelLarge,
                                maxLines = 1,
                                softWrap = false,
                                textAlign = TextAlign.Center,
                            )
                        }
                    }

                    OutlinedButton(
                        onClick = {
                            readingKeyInput = ""
                            onRemoveReadingKey()
                        },
                        enabled = (maskedSavedReadingKey.isNotEmpty() || readingKeyInput.isNotBlank()) &&
                            keyCheckState != KeyCheckUiState.Checking,
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 52.dp)
                            .testTag("flyer_key_remove_button"),
                        shape = RoundedCornerShape(DatewiseDimens.ButtonCorner),
                        border = BorderStroke(1.dp, semantic.cardBorder),
                    ) {
                        Text(
                            text = stringResource(R.string.settings_remove_my_key),
                            style = MaterialTheme.typography.labelLarge,
                            maxLines = 1,
                            softWrap = false,
                            textAlign = TextAlign.Center,
                        )
                    }
                }

                when (keyCheckState) {
                    KeyCheckUiState.Success -> {
                        Spacer(modifier = Modifier.height(10.dp))
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.testTag("flyer_key_status_success"),
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.CheckCircleOutline,
                                contentDescription = null,
                                tint = semantic.free,
                                modifier = Modifier.size(18.dp),
                            )
                            Text(
                                text = stringResource(R.string.settings_key_works),
                                style = MaterialTheme.typography.bodySmall,
                                color = semantic.free,
                            )
                        }
                    }
                    is KeyCheckUiState.Failed -> {
                        var copied by remember(keyCheckState) { mutableStateOf(false) }
                        Spacer(modifier = Modifier.height(10.dp))
                        Column(modifier = Modifier.testTag("flyer_key_status_failed")) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.ErrorOutline,
                                    contentDescription = null,
                                    tint = semantic.clash,
                                    modifier = Modifier.size(18.dp),
                                )
                                Text(
                                    text = keyCheckState.message,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = semantic.clash,
                                )
                            }
                            if (!keyCheckState.diagnosticsText.isNullOrBlank()) {
                                TextButton(
                                    onClick = {
                                        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                        clipboard?.setPrimaryClip(
                                            ClipData.newPlainText("Datewise details", keyCheckState.diagnosticsText),
                                        )
                                        copied = true
                                    },
                                    contentPadding = PaddingValues(horizontal = 4.dp, vertical = 4.dp),
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .testTag("flyer_key_copy_details_button"),
                                ) {
                                    Text(
                                        text = if (copied) {
                                            stringResource(R.string.details_copied)
                                        } else {
                                            stringResource(R.string.action_copy_details)
                                        },
                                        style = MaterialTheme.typography.labelMedium,
                                        color = semantic.softText,
                                    )
                                }
                            }
                        }
                    }
                    is KeyCheckUiState.Offline -> {
                        var copied by remember(keyCheckState) { mutableStateOf(false) }
                        Spacer(modifier = Modifier.height(10.dp))
                        Column(modifier = Modifier.testTag("flyer_key_status_offline")) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.WifiOff,
                                    contentDescription = null,
                                    tint = semantic.headsUp,
                                    modifier = Modifier.size(18.dp),
                                )
                                Text(
                                    text = stringResource(R.string.settings_key_offline),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = semantic.headsUp,
                                )
                            }
                            if (!keyCheckState.diagnosticsText.isNullOrBlank()) {
                                TextButton(
                                    onClick = {
                                        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                        clipboard?.setPrimaryClip(
                                            ClipData.newPlainText("Datewise details", keyCheckState.diagnosticsText),
                                        )
                                        copied = true
                                    },
                                    contentPadding = PaddingValues(horizontal = 4.dp, vertical = 4.dp),
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .testTag("flyer_key_copy_details_button"),
                                ) {
                                    Text(
                                        text = if (copied) {
                                            stringResource(R.string.details_copied)
                                        } else {
                                            stringResource(R.string.action_copy_details)
                                        },
                                        style = MaterialTheme.typography.labelMedium,
                                        color = semantic.softText,
                                    )
                                }
                            }
                        }
                    }
                    KeyCheckUiState.Idle, KeyCheckUiState.Checking -> Unit
                }

                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = stringResource(R.string.settings_flyer_key_help),
                    style = MaterialTheme.typography.bodySmall,
                    color = semantic.softText,
                )
            }
        }

        // 2. Default reminders
        item(key = "default_reminders_card") {
            DatewiseCard {
                Text(
                    text = "Default reminders",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Spacer(modifier = Modifier.height(10.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    FilterChip(
                        selected = preferences.defaultReminderDayBefore,
                        onClick = {
                            onSetDefaultReminders(
                                !preferences.defaultReminderDayBefore,
                                preferences.defaultReminderTwoHours,
                                preferences.defaultReminderThirtyMins,
                                preferences.defaultReminderMorningOf,
                            )
                        },
                        label = {
                            Text(
                                text = stringResource(R.string.reminder_day_before),
                                style = MaterialTheme.typography.labelMedium,
                                modifier = Modifier.padding(vertical = 4.dp),
                            )
                        },
                        modifier = Modifier.heightIn(min = 48.dp),
                    )
                    FilterChip(
                        selected = preferences.defaultReminderTwoHours,
                        onClick = {
                            onSetDefaultReminders(
                                preferences.defaultReminderDayBefore,
                                !preferences.defaultReminderTwoHours,
                                preferences.defaultReminderThirtyMins,
                                preferences.defaultReminderMorningOf,
                            )
                        },
                        label = {
                            Text(
                                text = stringResource(R.string.reminder_two_hours),
                                style = MaterialTheme.typography.labelMedium,
                                modifier = Modifier.padding(vertical = 4.dp),
                            )
                        },
                        modifier = Modifier.heightIn(min = 48.dp),
                    )
                    FilterChip(
                        selected = preferences.defaultReminderThirtyMins,
                        onClick = {
                            onSetDefaultReminders(
                                preferences.defaultReminderDayBefore,
                                preferences.defaultReminderTwoHours,
                                !preferences.defaultReminderThirtyMins,
                                preferences.defaultReminderMorningOf,
                            )
                        },
                        label = {
                            Text(
                                text = stringResource(R.string.reminder_thirty_mins),
                                style = MaterialTheme.typography.labelMedium,
                                modifier = Modifier.padding(vertical = 4.dp),
                            )
                        },
                        modifier = Modifier.heightIn(min = 48.dp),
                    )
                    FilterChip(
                        selected = preferences.defaultReminderMorningOf,
                        onClick = {
                            onSetDefaultReminders(
                                preferences.defaultReminderDayBefore,
                                preferences.defaultReminderTwoHours,
                                preferences.defaultReminderThirtyMins,
                                !preferences.defaultReminderMorningOf,
                            )
                        },
                        label = {
                            Text(
                                text = stringResource(R.string.reminder_morning_of),
                                style = MaterialTheme.typography.labelMedium,
                                modifier = Modifier.padding(vertical = 4.dp),
                            )
                        },
                        modifier = Modifier.heightIn(min = 48.dp),
                    )
                }
            }
        }

        // 2b. Alarm style
        item(key = "alarm_style_card") {
            DatewiseCard {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Alarm,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp),
                    )
                    Text(
                        text = stringResource(R.string.settings_alarm_style_title),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }

                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    text = stringResource(R.string.settings_reminder_style_label),
                    style = MaterialTheme.typography.labelMedium,
                    color = semantic.softText,
                )
                Spacer(modifier = Modifier.height(6.dp))

                val styleOptions = listOf(
                    ReminderStyle.ALARM to stringResource(R.string.settings_style_alarm),
                    ReminderStyle.LOUD_NOTIFICATION to stringResource(R.string.settings_style_loud),
                    ReminderStyle.QUIET_NOTIFICATION to stringResource(R.string.settings_style_quiet),
                )
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    styleOptions.forEach { (styleOption, label) ->
                        val isSelected = preferences.reminderStyle == styleOption
                        Surface(
                            onClick = { onSetReminderStyle(styleOption) },
                            shape = RoundedCornerShape(10.dp),
                            color = if (isSelected) {
                                MaterialTheme.colorScheme.primaryContainer
                            } else {
                                MaterialTheme.colorScheme.surface
                            },
                            border = BorderStroke(
                                1.dp,
                                if (isSelected) {
                                    MaterialTheme.colorScheme.primary.copy(alpha = 0.65f)
                                } else {
                                    semantic.cardBorder
                                },
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .testTag("settings_reminder_style_${styleOption.name.lowercase()}"),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 12.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = label,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = if (isSelected) {
                                        MaterialTheme.colorScheme.onPrimaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.onSurface
                                    },
                                    modifier = Modifier.weight(1f),
                                )
                                if (isSelected) {
                                    Icon(
                                        imageVector = Icons.Outlined.Check,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .clickable {
                            val currentUri = preferences.alarmSoundUri
                                .takeIf { it.isNotBlank() }
                                ?.let { runCatching { Uri.parse(it) }.getOrNull() }
                                ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
                            val pickerIntent = Intent(RingtoneManager.ACTION_RINGTONE_PICKER).apply {
                                putExtra(RingtoneManager.EXTRA_RINGTONE_TYPE, RingtoneManager.TYPE_ALARM)
                                putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_DEFAULT, true)
                                putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_SILENT, false)
                                putExtra(
                                    RingtoneManager.EXTRA_RINGTONE_TITLE,
                                    context.getString(R.string.settings_alarm_sound_label),
                                )
                                putExtra(RingtoneManager.EXTRA_RINGTONE_EXISTING_URI, currentUri)
                            }
                            runCatching { ringtonePickerLauncher.launch(pickerIntent) }
                        }
                        .padding(horizontal = 4.dp, vertical = 8.dp)
                        .testTag("settings_alarm_sound_row"),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.weight(1f),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.MusicNote,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp),
                        )
                        Column {
                            Text(
                                text = stringResource(R.string.settings_alarm_sound_label),
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = preferences.alarmSoundName.ifBlank {
                                    stringResource(R.string.settings_alarm_sound_default)
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = semantic.softText,
                            )
                        }
                    }
                    Icon(
                        imageVector = Icons.AutoMirrored.Outlined.KeyboardArrowRight,
                        contentDescription = null,
                        tint = semantic.softText,
                        modifier = Modifier.size(20.dp),
                    )
                }

                Spacer(modifier = Modifier.height(10.dp))
                SettingsToggleRow(
                    title = stringResource(R.string.settings_alarm_gradual),
                    subtitle = "Rise to full volume over 10 seconds",
                    checked = preferences.alarmGradualVolume,
                    onCheckedChange = onSetAlarmGradualVolume,
                    tag = "settings_alarm_gradual_switch",
                )

                Spacer(modifier = Modifier.height(10.dp))
                SettingsToggleRow(
                    title = stringResource(R.string.settings_alarm_vibrate),
                    subtitle = "Vibrate while the alarm is ringing",
                    checked = preferences.alarmVibrate,
                    onCheckedChange = onSetAlarmVibrate,
                    tag = "settings_alarm_vibrate_switch",
                )

                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    text = stringResource(R.string.settings_alarm_snooze_length),
                    style = MaterialTheme.typography.labelMedium,
                    color = semantic.softText,
                )
                Spacer(modifier = Modifier.height(6.dp))
                SettingsOptionChipRow(
                    options = listOf(5 to "5 min", 10 to "10 min", 15 to "15 min"),
                    selectedValue = preferences.alarmSnoozeMinutes,
                    onSelect = onSetAlarmSnoozeMinutes,
                    tagPrefix = "settings_snooze_",
                )

                Spacer(modifier = Modifier.height(12.dp))
                SettingsToggleRow(
                    title = stringResource(R.string.settings_alarm_ring_again),
                    subtitle = stringResource(R.string.settings_alarm_ring_again_sub),
                    checked = preferences.alarmRingAgainIfMissed,
                    onCheckedChange = onSetAlarmRingAgainIfMissed,
                    tag = "settings_alarm_ring_again_switch",
                )

                Spacer(modifier = Modifier.height(14.dp))
                OutlinedButton(
                    onClick = onTestAlarm,
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 52.dp)
                        .testTag("settings_test_alarm_button"),
                    shape = RoundedCornerShape(DatewiseDimens.ButtonCorner),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.55f)),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Alarm,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.size(8.dp))
                    Text(
                        text = stringResource(R.string.alarm_test_button),
                        style = MaterialTheme.typography.labelLarge,
                        textAlign = TextAlign.Center,
                    )
                }
            }
        }

        // 3. Summaries
        item(key = "summaries_card") {
            DatewiseCard {
                Text(
                    text = "Quiet summaries",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Spacer(modifier = Modifier.height(10.dp))
                SettingsToggleRow(
                    title = "Morning summary",
                    subtitle = "Every day at 7:00 am",
                    checked = preferences.morningSummaryEnabled,
                    onCheckedChange = onSetMorningSummary,
                    tag = "settings_morning_summary_switch",
                )
                Spacer(modifier = Modifier.height(10.dp))
                SettingsToggleRow(
                    title = "Sunday look-ahead",
                    subtitle = "Every Sunday at 7:00 pm",
                    checked = preferences.sundayLookAheadEnabled,
                    onCheckedChange = onSetSundayLookAhead,
                    tag = "settings_sunday_lookahead_switch",
                )
            }
        }

        // 4. Tight Gap setting
        item(key = "gap_card") {
            DatewiseCard {
                Text(
                    text = "Tight schedule warning gap",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "Warn when two events are closer than this",
                    style = MaterialTheme.typography.bodySmall,
                    color = semantic.softText,
                )
                Spacer(modifier = Modifier.height(10.dp))
                SettingsOptionChipRow(
                    options = listOf(30 to "30m", 60 to "60m", 90 to "90m", 120 to "120m"),
                    selectedValue = preferences.tightGapMinutes,
                    onSelect = onSetTightGapMinutes,
                    tagPrefix = "gap_chip_",
                )
            }
        }

        // 5. Battery help & Check my reminders test
        item(key = "reliability_card") {
            DatewiseCard {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.BatteryChargingFull,
                        contentDescription = null,
                        tint = semantic.headsUp,
                    )
                    Text(
                        text = "Keep reminders on time",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = stringResource(R.string.awake_help),
                    style = MaterialTheme.typography.bodySmall,
                    color = semantic.softText,
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = stringResource(R.string.setup_phone_tip),
                    style = MaterialTheme.typography.bodySmall,
                    color = semantic.softText,
                )
                Spacer(modifier = Modifier.height(12.dp))
                if (!exactAlarmsAllowed) {
                    OutlinedButton(
                        onClick = {
                            runCatching {
                                context.startActivity(reminderScheduler.buildExactAlarmSettingsIntent())
                            }
                        },
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 52.dp)
                            .testTag("settings_exact_alarms_button"),
                        shape = RoundedCornerShape(DatewiseDimens.ButtonCorner),
                        border = BorderStroke(1.dp, semantic.headsUp.copy(alpha = 0.6f)),
                    ) {
                        Text(
                            text = "Allow exact reminders",
                            style = MaterialTheme.typography.labelLarge,
                            textAlign = TextAlign.Center,
                        )
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                }
                OutlinedButton(
                    onClick = {
                        runCatching {
                            context.startActivity(reminderScheduler.buildBatterySettingsIntent())
                        }
                    },
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 52.dp)
                        .testTag("settings_battery_help_button"),
                    shape = RoundedCornerShape(DatewiseDimens.ButtonCorner),
                    border = BorderStroke(1.dp, semantic.cardBorder),
                ) {
                    Text(
                        text = "Open battery settings",
                        style = MaterialTheme.typography.labelLarge,
                        textAlign = TextAlign.Center,
                    )
                }
                Spacer(modifier = Modifier.height(10.dp))
                OutlinedButton(
                    onClick = onOpenCheckReminders,
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 52.dp)
                        .testTag("settings_check_reminders_button"),
                    shape = RoundedCornerShape(DatewiseDimens.ButtonCorner),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.NotificationsActive,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.size(8.dp))
                    Text(
                        text = stringResource(R.string.check_my_reminders),
                        style = MaterialTheme.typography.labelLarge,
                        textAlign = TextAlign.Center,
                    )
                }
            }
        }

        // 6. Phone calendar two-way toggles
        item(key = "phone_calendar_card") {
            DatewiseCard {
                Text(
                    text = "Phone calendar",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Spacer(modifier = Modifier.height(10.dp))
                SettingsToggleRow(
                    title = stringResource(R.string.settings_phone_cal_clash),
                    subtitle = "Include events already in your phone calendar when checking clashes",
                    checked = preferences.checkPhoneCalendarForClashes,
                    onCheckedChange = { wantOn ->
                        if (wantOn && !phoneCalendarBridge.hasReadPermission()) {
                            readCalendarLauncher.launch(Manifest.permission.READ_CALENDAR)
                        } else {
                            onSetCheckPhoneCalendar(wantOn)
                        }
                    },
                    tag = "settings_phone_cal_clash_switch",
                )
                Spacer(modifier = Modifier.height(10.dp))
                SettingsToggleRow(
                    title = stringResource(R.string.settings_phone_cal_add),
                    subtitle = "Save new Datewise events to your phone calendar as well",
                    checked = preferences.addEventsToPhoneCalendar,
                    onCheckedChange = { wantOn ->
                        if (wantOn && !phoneCalendarBridge.hasWritePermission()) {
                            writeCalendarLauncher.launch(
                                arrayOf(
                                    Manifest.permission.READ_CALENDAR,
                                    Manifest.permission.WRITE_CALENDAR,
                                ),
                            )
                        } else {
                            onSetAddPhoneCalendar(wantOn)
                        }
                    },
                    tag = "settings_phone_cal_add_switch",
                )
                if (preferences.addEventsToPhoneCalendar) {
                    Spacer(modifier = Modifier.height(10.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { showCalendarPicker = true }
                            .padding(horizontal = 4.dp, vertical = 8.dp)
                            .testTag("settings_select_calendar_row"),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.weight(1f),
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.CalendarToday,
                                contentDescription = stringResource(R.string.cd_phone_calendar),
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp),
                            )
                            Column {
                                Text(
                                    text = "Save to calendar",
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                                Text(
                                    text = preferences.selectedPhoneCalendarName.ifBlank { "Primary phone calendar" },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = semantic.softText,
                                )
                            }
                        }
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

        // 6b. Place reminders settings
        item(key = "place_reminders_card") {
            DatewiseCard {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.LocationOn,
                        contentDescription = stringResource(R.string.cd_place_pin),
                        tint = semantic.place,
                        modifier = Modifier.size(20.dp),
                    )
                    Text(
                        text = stringResource(R.string.settings_place_reminders),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
                Spacer(modifier = Modifier.height(10.dp))

                if (!placeRemindersSupported) {
                    Text(
                        text = stringResource(R.string.place_no_google_services),
                        style = MaterialTheme.typography.bodySmall,
                        color = semantic.softText,
                    )
                } else {
                    SettingsToggleRow(
                        title = stringResource(R.string.settings_place_reminders),
                        subtitle = "Ring when you arrive at or leave saved places",
                        checked = preferences.placeRemindersEnabled,
                        onCheckedChange = onSetPlaceRemindersEnabled,
                        tag = "settings_place_enabled_switch",
                    )

                    Spacer(modifier = Modifier.height(12.dp))
                    Text(
                        text = stringResource(R.string.settings_place_default_distance),
                        style = MaterialTheme.typography.labelMedium,
                        color = semantic.softText,
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    SettingsOptionChipRow(
                        options = listOf(150 to "150 m", 300 to "300 m", 600 to "600 m"),
                        selectedValue = preferences.placeDefaultRadiusMeters,
                        onSelect = onSetPlaceDefaultRadius,
                        tagPrefix = "settings_place_radius_",
                    )

                    Spacer(modifier = Modifier.height(12.dp))
                    Text(
                        text = stringResource(R.string.settings_place_repeat_cooldown),
                        style = MaterialTheme.typography.labelMedium,
                        color = semantic.softText,
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    SettingsOptionChipRow(
                        options = listOf(1 to "1 hour", 2 to "2 hours", 4 to "4 hours"),
                        selectedValue = preferences.placeCooldownHours,
                        onSelect = onSetPlaceCooldownHours,
                        tagPrefix = "settings_place_cooldown_",
                    )

                    Spacer(modifier = Modifier.height(12.dp))
                    SettingsToggleRow(
                        title = stringResource(R.string.settings_place_quiet_hours),
                        subtitle = if (preferences.placeQuietHoursEnabled) {
                            "Quiet from ${PlaceRuleEvaluator.formatHourMinute(preferences.placeQuietStartHour, 0)} to ${PlaceRuleEvaluator.formatHourMinute(preferences.placeQuietEndHour, 0)}"
                        } else {
                            "Stay quiet during your sleep hours"
                        },
                        checked = preferences.placeQuietHoursEnabled,
                        onCheckedChange = { enabled ->
                            onSetPlaceQuietHours(enabled, preferences.placeQuietStartHour, preferences.placeQuietEndHour)
                        },
                        tag = "settings_place_quiet_switch",
                    )

                    if (preferences.placeQuietHoursEnabled) {
                        Spacer(modifier = Modifier.height(8.dp))
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(IntrinsicSize.Max),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            OutlinedButton(
                                onClick = {
                                    TimePickerDialog(
                                        context,
                                        { _, h, _ ->
                                            onSetPlaceQuietHours(true, h, preferences.placeQuietEndHour)
                                        },
                                        preferences.placeQuietStartHour,
                                        0,
                                        false,
                                    ).show()
                                },
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxHeight()
                                    .heightIn(min = 52.dp),
                                shape = RoundedCornerShape(12.dp),
                            ) {
                                Text(
                                    text = "From ${PlaceRuleEvaluator.formatHourMinute(preferences.placeQuietStartHour, 0)}",
                                    style = MaterialTheme.typography.labelMedium,
                                    textAlign = TextAlign.Center,
                                )
                            }
                            OutlinedButton(
                                onClick = {
                                    TimePickerDialog(
                                        context,
                                        { _, h, _ ->
                                            onSetPlaceQuietHours(true, preferences.placeQuietStartHour, h)
                                        },
                                        preferences.placeQuietEndHour,
                                        0,
                                        false,
                                    ).show()
                                },
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxHeight()
                                    .heightIn(min = 52.dp),
                                shape = RoundedCornerShape(12.dp),
                            ) {
                                Text(
                                    text = "To ${PlaceRuleEvaluator.formatHourMinute(preferences.placeQuietEndHour, 0)}",
                                    style = MaterialTheme.typography.labelMedium,
                                    textAlign = TextAlign.Center,
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(12.dp))
                    OutlinedButton(
                        onClick = onOpenCheckPlaceReminders,
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 52.dp)
                            .testTag("settings_check_place_reminders"),
                        shape = RoundedCornerShape(DatewiseDimens.ButtonCorner),
                        border = BorderStroke(1.dp, semantic.place.copy(alpha = 0.55f)),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.LocationOn,
                            contentDescription = null,
                            tint = semantic.place,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.size(8.dp))
                        Text(
                            text = stringResource(R.string.settings_place_check),
                            style = MaterialTheme.typography.labelLarge,
                            textAlign = TextAlign.Center,
                        )
                    }
                }
            }
        }

        // 7. Share my schedule & Privacy & Clear all data & About
        item(key = "export_privacy_card") {
            DatewiseCard {
                OutlinedButton(
                    onClick = {
                        val exported = ScheduleExporter.formatUpcomingSchedule(events)
                        val shareIntent = Intent(Intent.ACTION_SEND).apply {
                            type = "text/plain"
                            putExtra(Intent.EXTRA_TEXT, exported)
                        }
                        context.startActivity(Intent.createChooser(shareIntent, "Share my schedule"))
                    },
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 52.dp)
                        .testTag("settings_share_schedule_button"),
                    shape = RoundedCornerShape(DatewiseDimens.ButtonCorner),
                    border = BorderStroke(1.dp, semantic.cardBorder),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Share,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.size(8.dp))
                    Text(
                        text = stringResource(R.string.settings_share_schedule),
                        style = MaterialTheme.typography.labelLarge,
                        textAlign = TextAlign.Center,
                    )
                }

                Spacer(modifier = Modifier.height(14.dp))

                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.Top,
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Shield,
                        contentDescription = stringResource(R.string.cd_privacy_shield),
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier
                            .padding(top = 2.dp)
                            .size(20.dp),
                    )
                    Text(
                        text = stringResource(R.string.privacy_note),
                        style = MaterialTheme.typography.bodySmall,
                        color = semantic.softText,
                    )
                }

                Spacer(modifier = Modifier.height(16.dp))

                OutlinedButton(
                    onClick = { showClearConfirm = true },
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 52.dp)
                        .testTag("settings_clear_data_button"),
                    shape = RoundedCornerShape(DatewiseDimens.ButtonCorner),
                    border = BorderStroke(1.dp, semantic.clash.copy(alpha = 0.5f)),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.DeleteOutline,
                        contentDescription = null,
                        tint = semantic.clash,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.size(8.dp))
                    Text(
                        text = "Clear all my data",
                        style = MaterialTheme.typography.labelLarge,
                        color = semantic.clash,
                        textAlign = TextAlign.Center,
                    )
                }
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = stringResource(R.string.settings_clear_data),
                    style = MaterialTheme.typography.bodySmall,
                    color = semantic.softText,
                )
            }
        }

        item(key = "about_card") {
            DatewiseCard {
                Text(
                    text = "About Datewise",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "Datewise keeps your schedule privately on this phone with no accounts, no ads, and no tracking.",
                    style = MaterialTheme.typography.bodySmall,
                    color = semantic.softText,
                )
            }
        }
    }

    if (showClearConfirm) {
        AlertDialog(
            onDismissRequest = { showClearConfirm = false },
            title = {
                Text(
                    text = "Clear all my data?",
                    style = MaterialTheme.typography.titleLarge,
                )
            },
            text = {
                Text(
                    text = stringResource(R.string.settings_clear_confirm),
                    style = MaterialTheme.typography.bodyMedium,
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showClearConfirm = false
                        onClearAllData()
                    },
                    modifier = Modifier.testTag("clear_data_confirm_button"),
                ) {
                    Text("Clear", color = semantic.clash)
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearConfirm = false }) {
                    Text(stringResource(R.string.action_cancel))
                }
            },
        )
    }
    if (showCalendarPicker) {
        AlertDialog(
            onDismissRequest = { showCalendarPicker = false },
            title = {
                Text(
                    text = "Choose phone calendar",
                    style = MaterialTheme.typography.titleLarge,
                )
            },
            text = {
                if (writableCalendars.isEmpty()) {
                    Text(
                        text = "No writable phone calendars found.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = semantic.softText,
                    )
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        writableCalendars.forEach { cal ->
                            val isSelected = preferences.selectedPhoneCalendarId == cal.id ||
                                (preferences.selectedPhoneCalendarId == null && cal.isPrimary)
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable {
                                        onSelectPhoneCalendar(cal.id, cal.displayName)
                                        showCalendarPicker = false
                                    }
                                    .padding(horizontal = 8.dp, vertical = 8.dp)
                                    .testTag("calendar_option_${cal.id}"),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = cal.displayName,
                                        style = MaterialTheme.typography.bodyLarge,
                                        color = MaterialTheme.colorScheme.onSurface,
                                    )
                                    if (cal.accountName.isNotBlank() && cal.accountName != cal.displayName) {
                                        Text(
                                            text = cal.accountName,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = semantic.softText,
                                        )
                                    }
                                }
                                if (isSelected) {
                                    Icon(
                                        imageVector = Icons.Outlined.Check,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(20.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showCalendarPicker = false }) {
                    Text(stringResource(R.string.action_cancel))
                }
            },
        )
    }
}

@Composable
private fun SettingsToggleRow(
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

/**
 * Equal-height single-line selectable chip that never clips or misaligns across font sizes.
 */
@Composable
private fun SettingsOptionChip(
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

/**
 * Renders equal-width single-line option chips in one row when they fit comfortably at the active
 * font scale, or cleanly wraps into balanced 2-column rows at very large font sizes so text never clips.
 */
@Composable
private fun <T> SettingsOptionChipRow(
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
