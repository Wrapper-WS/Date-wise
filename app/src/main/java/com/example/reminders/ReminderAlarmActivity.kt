package com.example.reminders

import android.app.KeyguardManager
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.AlarmOff
import androidx.compose.material.icons.outlined.LocationOn
import androidx.compose.material.icons.outlined.Snooze
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.example.R
import com.example.data.prefs.PreferencesRepository
import com.example.data.prefs.UserPreferences
import com.example.domain.DateTimeFormatting
import com.example.ui.theme.DatewiseDimens
import com.example.ui.theme.DatewiseTheme
import com.example.ui.theme.DatewiseThemeTokens
import com.example.ui.theme.PoppinsFontFamily
import com.example.ui.theme.ThemeMode
import java.io.File
import java.time.LocalTime
import kotlin.math.roundToInt

/**
 * Full-screen alarm clock screen that shows over the lock screen, turns the screen on,
 * and always uses Datewise Night colours regardless of app theme.
 */
class ReminderAlarmActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        configureLockScreenWindow()
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
        )
        WindowCompat.setDecorFitsSystemWindows(window, false)

        val fallbackPayload = AlarmPayload.fromIntent(intent)
        val prefsRepo = PreferencesRepository(applicationContext)

        setContent {
            val activeAlarms by AlarmStateHolder.activeAlarms.collectAsStateWithLifecycle()
            val prefs by prefsRepo.preferences.collectAsStateWithLifecycle(initialValue = UserPreferences())
            var hasSeenActive by remember { mutableStateOf(activeAlarms.isNotEmpty()) }

            LaunchedEffect(activeAlarms) {
                if (activeAlarms.isNotEmpty()) {
                    hasSeenActive = true
                } else if (hasSeenActive) {
                    finish()
                }
            }

            val displayList = activeAlarms.ifEmpty { listOfNotNull(fallbackPayload) }
            if (displayList.isEmpty()) {
                LaunchedEffect(Unit) { finish() }
                return@setContent
            }

            // Always use Night colours regardless of the user's selected theme
            DatewiseTheme(themeMode = ThemeMode.NIGHT) {
                AlarmClockScreen(
                    alarms = displayList,
                    snoozeMinutes = prefs.alarmSnoozeMinutes.coerceIn(5, 15),
                    onDismiss = {
                        ReminderAlarmService.dismissActive(this)
                        finish()
                    },
                    onSnooze = {
                        ReminderAlarmService.snoozeActive(this)
                        finish()
                    },
                    onOpenEvent = { item ->
                        requestUnlockAndOpen(item)
                    },
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
    }

    private fun configureLockScreenWindow() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        } else {
            @Suppress("DEPRECATION")
            window.addFlags(
                WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
                    WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON,
            )
        }
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    }

    private fun requestUnlockAndOpen(item: AlarmPayload) {
        val openAction = {
            ReminderAlarmService.openEventFromAlarm(
                context = this,
                eventId = item.eventId,
                placeId = item.placeId,
            )
            finish()
        }

        val km = getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager
        if (km != null && km.isKeyguardLocked) {
            km.requestDismissKeyguard(
                this,
                object : KeyguardManager.KeyguardDismissCallback() {
                    override fun onDismissSucceeded() {
                        openAction()
                    }

                    override fun onDismissCancelled() {
                        // Keep alarm UI visible if user cancelled unlock
                    }

                    override fun onDismissError() {
                        openAction()
                    }
                },
            )
        } else {
            openAction()
        }
    }
}

@Composable
private fun AlarmClockScreen(
    alarms: List<AlarmPayload>,
    snoozeMinutes: Int,
    onDismiss: () -> Unit,
    onSnooze: () -> Unit,
    onOpenEvent: (AlarmPayload) -> Unit,
) {
    val semantic = DatewiseThemeTokens.semantic
    val primary = alarms.first()
    val clockTime = remember(primary.timeDisplay) {
        primary.timeDisplay.ifBlank { DateTimeFormatting.formatTime(LocalTime.now()) }
    }
    val openTarget = remember(alarms) {
        alarms.firstOrNull { it.eventId > 0L } ?: alarms.firstOrNull { it.placeId > 0L }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = DatewiseDimens.ScreenMargin, vertical = 20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Spacer(modifier = Modifier.height(12.dp))

        // Small label "Reminder"
        Text(
            text = stringResource(R.string.alarm_label_reminder),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary,
            maxLines = 1,
            modifier = Modifier.testTag("alarm_label_reminder"),
        )

        Spacer(modifier = Modifier.height(6.dp))

        // Time in very large type ("6:00 pm")
        Text(
            text = clockTime,
            fontFamily = PoppinsFontFamily,
            fontWeight = FontWeight.SemiBold,
            fontSize = 52.sp,
            lineHeight = 58.sp,
            color = MaterialTheme.colorScheme.onBackground,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
            modifier = Modifier.testTag("alarm_large_time"),
        )

        Spacer(modifier = Modifier.height(18.dp))

        // Middle content (single reminder or list when multiple due at once)
        if (alarms.size == 1) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                if (primary.kind == AlarmKind.PLACE) {
                    Text(
                        text = primary.subtitleLine.ifBlank { "You are near ${primary.title}" },
                        style = MaterialTheme.typography.headlineMedium,
                        color = MaterialTheme.colorScheme.onBackground,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center,
                    )
                    if (primary.note.isNotBlank()) {
                        Spacer(modifier = Modifier.height(10.dp))
                        Text(
                            text = primary.note,
                            style = MaterialTheme.typography.bodyLarge,
                            color = semantic.softText,
                            maxLines = 3,
                            overflow = TextOverflow.Ellipsis,
                            textAlign = TextAlign.Center,
                        )
                    }
                } else {
                    Text(
                        text = primary.title,
                        style = MaterialTheme.typography.headlineMedium,
                        color = MaterialTheme.colorScheme.onBackground,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.testTag("alarm_event_title"),
                    )
                    if (primary.place.isNotBlank()) {
                        Spacer(modifier = Modifier.height(10.dp))
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.LocationOn,
                                contentDescription = null,
                                tint = semantic.softText,
                                modifier = Modifier.size(18.dp),
                            )
                            Text(
                                text = primary.place,
                                style = MaterialTheme.typography.bodyLarge,
                                color = semantic.softText,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                textAlign = TextAlign.Center,
                            )
                        }
                    }
                    if (primary.subtitleLine.isNotBlank()) {
                        Spacer(modifier = Modifier.height(10.dp))
                        Surface(
                            shape = RoundedCornerShape(20.dp),
                            color = MaterialTheme.colorScheme.surface,
                            border = BorderStroke(1.dp, semantic.cardBorder),
                        ) {
                            Text(
                                text = primary.subtitleLine,
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                            )
                        }
                    }
                }

                val flyerFile = remember(primary.flyerPath) {
                    primary.flyerPath?.let { File(it) }?.takeIf { it.exists() }
                }
                if (flyerFile != null) {
                    Spacer(modifier = Modifier.height(18.dp))
                    AsyncImage(
                        model = flyerFile,
                        contentDescription = stringResource(R.string.cd_flyer_image),
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(88.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .testTag("alarm_flyer_thumbnail"),
                    )
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentPadding = PaddingValues(vertical = 4.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                items(alarms, key = { it.key }) { item ->
                    AlarmDueItemCard(item = item)
                }
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        // Bottom controls: Slide to dismiss, Snooze X minutes, Open event
        SlideToDismissControl(
            label = stringResource(R.string.alarm_slide_to_dismiss),
            onDismissed = onDismiss,
            modifier = Modifier.testTag("alarm_slide_to_dismiss"),
        )

        Spacer(modifier = Modifier.height(14.dp))

        OutlinedButton(
            onClick = onSnooze,
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 54.dp)
                .testTag("alarm_snooze_button"),
            shape = RoundedCornerShape(DatewiseDimens.ButtonCorner),
            border = BorderStroke(1.dp, semantic.cardBorder),
            colors = ButtonDefaults.outlinedButtonColors(
                containerColor = MaterialTheme.colorScheme.surface,
                contentColor = MaterialTheme.colorScheme.onSurface,
            ),
        ) {
            Icon(
                imageVector = Icons.Outlined.Snooze,
                contentDescription = null,
                modifier = Modifier.size(20.dp),
            )
            Spacer(modifier = Modifier.size(8.dp))
            Text(
                text = stringResource(R.string.alarm_snooze_minutes, snoozeMinutes),
                style = MaterialTheme.typography.titleSmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }

        if (openTarget != null) {
            Spacer(modifier = Modifier.height(6.dp))
            TextButton(
                onClick = { onOpenEvent(openTarget) },
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("alarm_open_event_button"),
            ) {
                Text(
                    text = stringResource(R.string.alarm_open_event),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
        }
    }
}

@Composable
private fun AlarmDueItemCard(item: AlarmPayload) {
    val semantic = DatewiseThemeTokens.semantic
    val flyerFile = remember(item.flyerPath) {
        item.flyerPath?.let { File(it) }?.takeIf { it.exists() }
    }
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(DatewiseDimens.CardCorner),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, semantic.cardBorder),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (flyerFile != null) {
                AsyncImage(
                    model = flyerFile,
                    contentDescription = stringResource(R.string.cd_flyer_image),
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(48.dp)
                        .clip(RoundedCornerShape(10.dp)),
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = if (item.kind == AlarmKind.PLACE) {
                        item.subtitleLine.ifBlank { "You are near ${item.title}" }
                    } else {
                        item.title
                    },
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                val secondLine = if (item.kind == AlarmKind.PLACE) {
                    item.note
                } else {
                    listOf(item.subtitleLine, item.place).filter { it.isNotBlank() }.joinToString(" • ")
                }
                if (secondLine.isNotBlank()) {
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = secondLine,
                        style = MaterialTheme.typography.bodySmall,
                        color = semantic.softText,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
private fun SlideToDismissControl(
    label: String,
    onDismissed: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val semantic = DatewiseThemeTokens.semantic
    val density = LocalDensity.current
    val haptic = LocalHapticFeedback.current

    val thumbSize = 56.dp
    val trackPadding = 5.dp
    var dragOffsetPx by remember { mutableFloatStateOf(0f) }
    var triggered by remember { mutableStateOf(false) }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 66.dp)
            .clip(RoundedCornerShape(34.dp))
            .background(MaterialTheme.colorScheme.surface)
            .padding(trackPadding),
    ) {
        val maxDragPx = with(density) { (maxWidth - thumbSize).toPx().coerceAtLeast(1f) }
        val progress = (dragOffsetPx / maxDragPx).coerceIn(0f, 1f)
        val animatedOffset by animateFloatAsState(
            targetValue = dragOffsetPx,
            animationSpec = tween(durationMillis = if (dragOffsetPx == 0f) 220 else 0),
            label = "slide_dismiss_offset",
        )

        // Centered prompt fades as user drags across
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = thumbSize),
            contentAlignment = Alignment.Center,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier
                    .padding(start = 52.dp, end = 16.dp)
                    .alpha((1f - progress * 1.3f).coerceIn(0f, 1f)),
            ) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Icon(
                    imageVector = Icons.AutoMirrored.Outlined.KeyboardArrowRight,
                    contentDescription = null,
                    tint = semantic.softText,
                    modifier = Modifier.size(20.dp),
                )
            }
        }

        // Draggable thumb
        Surface(
            modifier = Modifier
                .offset { IntOffset(animatedOffset.roundToInt(), 0) }
                .size(thumbSize)
                .draggable(
                    orientation = Orientation.Horizontal,
                    state = rememberDraggableState { delta ->
                        if (!triggered) {
                            dragOffsetPx = (dragOffsetPx + delta).coerceIn(0f, maxDragPx)
                        }
                    },
                    onDragStopped = {
                        if (!triggered && dragOffsetPx >= maxDragPx * 0.78f) {
                            triggered = true
                            dragOffsetPx = maxDragPx
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            onDismissed()
                        } else if (!triggered) {
                            dragOffsetPx = 0f
                        }
                    },
                ),
            shape = CircleShape,
            color = MaterialTheme.colorScheme.primary,
            shadowElevation = 4.dp,
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = Icons.Outlined.AlarmOff,
                    contentDescription = label,
                    tint = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier.size(26.dp),
                )
            }
        }
    }
}
