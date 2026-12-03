package com.example.ui.screens

import android.Manifest
import android.app.TimePickerDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.CalendarToday
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.CheckCircleOutline
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.LocationOn
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.WifiOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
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
import com.example.BuildConfig
import com.example.R
import com.example.data.prefs.UserPreferences
import com.example.places.PlaceRuleEvaluator
import com.example.reminders.DeviceCalendarOption
import com.example.reminders.PhoneCalendarBridge
import com.example.ui.KeyCheckUiState
import com.example.ui.components.DatewiseCard
import com.example.ui.theme.DatewiseDimens
import com.example.ui.theme.DatewiseThemeTokens
import com.example.ui.theme.ThemeMode
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun AppearanceSettingsScreen(
    preferences: UserPreferences,
    onSetThemeMode: (ThemeMode) -> Unit,
    onBack: () -> Unit,
) {
    SettingsSubScreenScaffold(
        title = stringResource(R.string.settings_theme_title),
        onBack = onBack,
    ) {
        item(key = "theme_card") {
            DatewiseCard {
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
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun FlyerReadingSettingsScreen(
    maskedSavedReadingKey: String,
    keyCheckState: KeyCheckUiState,
    onSaveReadingKey: (String) -> Unit,
    onCheckReadingKey: (String) -> Unit,
    onRemoveReadingKey: () -> Unit,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val semantic = DatewiseThemeTokens.semantic
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val readingKeyBringIntoView = remember { BringIntoViewRequester() }
    var readingKeyInput by remember { mutableStateOf("") }
    var showRemoveConfirm by remember { mutableStateOf(false) }

    SettingsSubScreenScaffold(
        title = stringResource(R.string.settings_flyer_reading_title),
        onBack = onBack,
        listState = listState,
        applyImePadding = true,
    ) {
        item(key = "flyer_reading_card") {
            DatewiseCard {
                if (maskedSavedReadingKey.isNotEmpty()) {
                    Text(
                        text = stringResource(R.string.settings_key_saved_masked, maskedSavedReadingKey),
                        style = MaterialTheme.typography.labelMedium,
                        color = semantic.free,
                        modifier = Modifier.testTag("flyer_key_masked_display"),
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                }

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
                                listState.animateScrollToItem(0)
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
                        onClick = { showRemoveConfirm = true },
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
    }

    if (showRemoveConfirm) {
        AlertDialog(
            onDismissRequest = { showRemoveConfirm = false },
            title = {
                Text(
                    text = stringResource(R.string.settings_remove_key_confirm_title),
                    style = MaterialTheme.typography.titleLarge,
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showRemoveConfirm = false
                        readingKeyInput = ""
                        onRemoveReadingKey()
                    },
                    modifier = Modifier.testTag("remove_key_confirm_button"),
                ) {
                    Text(
                        text = stringResource(R.string.waiting_action_remove),
                        color = semantic.clash,
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { showRemoveConfirm = false }) {
                    Text(stringResource(R.string.action_cancel))
                }
            },
        )
    }
}

@Composable
fun PhoneCalendarSettingsScreen(
    preferences: UserPreferences,
    phoneCalendarBridge: PhoneCalendarBridge,
    writableCalendars: List<DeviceCalendarOption>,
    onSetCheckPhoneCalendar: (Boolean) -> Unit,
    onSetAddPhoneCalendar: (Boolean) -> Unit,
    onSelectPhoneCalendar: (Long, String) -> Unit,
    onBack: () -> Unit,
) {
    val semantic = DatewiseThemeTokens.semantic
    var showCalendarPicker by remember { mutableStateOf(false) }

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

    SettingsSubScreenScaffold(
        title = stringResource(R.string.settings_phone_calendar_title),
        onBack = onBack,
    ) {
        item(key = "phone_calendar_card") {
            DatewiseCard {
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
fun PlaceRemindersSettingsScreen(
    preferences: UserPreferences,
    placeRemindersSupported: Boolean,
    onSetPlaceRemindersEnabled: (Boolean) -> Unit,
    onSetPlaceDefaultRadius: (Int) -> Unit,
    onSetPlaceCooldownHours: (Int) -> Unit,
    onSetPlaceQuietHours: (Boolean, Int, Int) -> Unit,
    onOpenCheckPlaceReminders: () -> Unit,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val semantic = DatewiseThemeTokens.semantic

    SettingsSubScreenScaffold(
        title = stringResource(R.string.settings_place_reminders),
        onBack = onBack,
    ) {
        item(key = "place_reminders_card") {
            DatewiseCard {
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
    }
}

@Composable
fun PrivacyAndDataSettingsScreen(
    onClearAllData: () -> Unit,
    onBack: () -> Unit,
) {
    val semantic = DatewiseThemeTokens.semantic
    var showClearConfirm by remember { mutableStateOf(false) }

    SettingsSubScreenScaffold(
        title = stringResource(R.string.settings_privacy_data_title),
        onBack = onBack,
    ) {
        item(key = "privacy_note_card") {
            DatewiseCard {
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
                        style = MaterialTheme.typography.bodyMedium,
                        color = semantic.softText,
                    )
                }
            }
        }

        item(key = "clear_data_section") {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp),
            ) {
                OutlinedButton(
                    onClick = { showClearConfirm = true },
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 52.dp)
                        .testTag("settings_clear_data_button"),
                    shape = RoundedCornerShape(DatewiseDimens.ButtonCorner),
                    border = BorderStroke(1.dp, semantic.clash.copy(alpha = 0.6f)),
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
                    modifier = Modifier.padding(horizontal = 4.dp),
                )
            }
        }
    }

    if (showClearConfirm) {
        AlertDialog(
            onDismissRequest = { showClearConfirm = false },
            title = {
                Text(
                    text = stringResource(R.string.settings_clear_confirm_title),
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
}

@Composable
fun AboutDatewiseSettingsScreen(
    onBack: () -> Unit,
) {
    val semantic = DatewiseThemeTokens.semantic

    SettingsSubScreenScaffold(
        title = stringResource(R.string.settings_about_title),
        onBack = onBack,
    ) {
        item(key = "about_card") {
            DatewiseCard {
                Text(
                    text = "Datewise keeps your schedule privately on this phone with no accounts, no ads, and no tracking.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    text = "Version ${BuildConfig.VERSION_NAME}",
                    style = MaterialTheme.typography.bodySmall,
                    color = semantic.softText,
                    modifier = Modifier.testTag("settings_about_version"),
                )
            }
        }
    }
}
