package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Shapes
import androidx.compose.ui.unit.dp

object DatewiseDimens {
    val ScreenMargin = 16.dp
    val CardCorner = 16.dp
    val ButtonHeight = 52.dp
    val ButtonCorner = 14.dp
    val MinTapSize = 48.dp
    val SheetTopCorner = 24.dp
    val CardBorderWidth = 1.dp
}

object DatewiseMotion {
    const val FastMs = 180
    const val StandardMs = 210
    const val SheetMs = 240
}

val DatewiseShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(DatewiseDimens.ButtonCorner),
    large = RoundedCornerShape(DatewiseDimens.CardCorner),
    extraLarge = RoundedCornerShape(
        topStart = DatewiseDimens.SheetTopCorner,
        topEnd = DatewiseDimens.SheetTopCorner,
        bottomStart = 0.dp,
        bottomEnd = 0.dp,
    ),
)
