package com.example.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf

enum class ThemeMode {
    SYSTEM,
    NIGHT,
    DAY,
}

val LocalDatewiseColors = staticCompositionLocalOf { NightSemanticColors }

private val DatewiseNightColorScheme = darkColorScheme(
    primary = NightAccent,
    onPrimary = NightOnAccent,
    primaryContainer = NightAccentContainer,
    onPrimaryContainer = NightAccent,
    secondary = MeaningBusy,
    onSecondary = NightOnAccent,
    background = NightBackground,
    onBackground = NightMainText,
    surface = NightCard,
    onSurface = NightMainText,
    surfaceVariant = NightCard,
    onSurfaceVariant = NightSoftText,
    outline = NightLine,
    outlineVariant = NightLine,
    error = MeaningClash,
    onError = NightMainText,
)

private val DatewiseDayColorScheme = lightColorScheme(
    primary = DayAccent,
    onPrimary = DayOnAccent,
    primaryContainer = DayAccentContainer,
    onPrimaryContainer = DayAccent,
    secondary = MeaningBusy,
    onSecondary = DayOnAccent,
    background = DayBackground,
    onBackground = DayMainText,
    surface = DayCard,
    onSurface = DayMainText,
    surfaceVariant = DayCard,
    onSurfaceVariant = DaySoftText,
    outline = DayLine,
    outlineVariant = DayLine,
    error = MeaningClash,
    onError = DayOnAccent,
)

object DatewiseThemeTokens {
    val semantic: DatewiseSemanticColors
        @Composable
        @ReadOnlyComposable
        get() = LocalDatewiseColors.current
}

@Composable
fun isDatewiseDark(themeMode: ThemeMode): Boolean = when (themeMode) {
    ThemeMode.NIGHT -> true
    ThemeMode.DAY -> false
    ThemeMode.SYSTEM -> {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            true // Default follows phone, falls back to Night on API 26-28
        } else {
            isSystemInDarkTheme()
        }
    }
}

@Composable
fun DatewiseTheme(
    themeMode: ThemeMode = ThemeMode.SYSTEM,
    content: @Composable () -> Unit,
) {
    val darkTheme = isDatewiseDark(themeMode)
    val colorScheme = if (darkTheme) DatewiseNightColorScheme else DatewiseDayColorScheme
    val semanticColors = if (darkTheme) NightSemanticColors else DaySemanticColors

    CompositionLocalProvider(LocalDatewiseColors provides semanticColors) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = DatewiseTypography,
            shapes = DatewiseShapes,
            content = content,
        )
    }
}
