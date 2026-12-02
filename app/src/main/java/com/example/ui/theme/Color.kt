package com.example.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color

// Night Theme Palette
val NightBackground = Color(0xFF0D1117)
val NightCard = Color(0xFF161B22)
val NightMainText = Color(0xFFE8EAED)
val NightSoftText = Color(0xFF9AA3AF)
val NightLine = Color(0xFF232A33)
val NightAccent = Color(0xFF3DB88C)
val NightOnAccent = Color(0xFF062118)
val NightAccentContainer = Color(0xFF142E26)

// Day Theme Palette
val DayBackground = Color(0xFFF7F8FA)
val DayCard = Color(0xFFFFFFFF)
val DayMainText = Color(0xFF1B1F24)
val DaySoftText = Color(0xFF667085)
val DayLine = Color(0xFFE4E7EC)
val DayAccent = Color(0xFF12875F)
val DayOnAccent = Color(0xFFFFFFFF)
val DayAccentContainer = Color(0xFFE6F4EE)

// Meaning Colours (always paired with an icon and a word, never colour alone)
val MeaningFree = Color(0xFF3FB67A)
val MeaningBusy = Color(0xFF5B8DEF)
val MeaningClash = Color(0xFFE5645A)
val MeaningHeadsUp = Color(0xFFE0A23A)
val MeaningPlace = Color(0xFF9B7BEA)

@Immutable
data class DatewiseSemanticColors(
    val free: Color = MeaningFree,
    val busy: Color = MeaningBusy,
    val clash: Color = MeaningClash,
    val headsUp: Color = MeaningHeadsUp,
    val place: Color = MeaningPlace,
    val cardBorder: Color = NightLine,
    val softText: Color = NightSoftText,
)

val NightSemanticColors = DatewiseSemanticColors(
    free = MeaningFree,
    busy = MeaningBusy,
    clash = MeaningClash,
    headsUp = MeaningHeadsUp,
    place = MeaningPlace,
    cardBorder = NightLine,
    softText = NightSoftText,
)

val DaySemanticColors = DatewiseSemanticColors(
    free = MeaningFree,
    busy = MeaningBusy,
    clash = MeaningClash,
    headsUp = MeaningHeadsUp,
    place = MeaningPlace,
    cardBorder = DayLine,
    softText = DaySoftText,
)
