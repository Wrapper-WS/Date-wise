package com.example.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.CameraAlt
import androidx.compose.material.icons.outlined.ContentPaste
import androidx.compose.material.icons.outlined.EditCalendar
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.LocationOn
import androidx.compose.material.icons.outlined.PhotoCamera
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.ui.components.DatewiseCard
import com.example.ui.theme.DatewiseDimens
import com.example.ui.theme.DatewiseMotion
import com.example.ui.theme.DatewiseThemeTokens

private enum class AddSheetStep { CHOICES, FLYER_SOURCE }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddEventSheet(
    onDismiss: () -> Unit,
    onTakeFlyerPhoto: () -> Unit,
    onPickFlyerGallery: () -> Unit,
    onOpenPasteMessage: () -> Unit,
    onTypeYourself: () -> Unit,
    showPlaceReminderOption: Boolean = true,
    onAddPlaceReminder: () -> Unit = {},
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var step by remember { mutableStateOf(AddSheetStep.CHOICES) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = RoundedCornerShape(
            topStart = DatewiseDimens.SheetTopCorner,
            topEnd = DatewiseDimens.SheetTopCorner,
        ),
        containerColor = MaterialTheme.colorScheme.surface,
        dragHandle = { BottomSheetDefaults.DragHandle() },
    ) {
        AnimatedContent(
            targetState = step,
            transitionSpec = {
                fadeIn(tween(DatewiseMotion.FastMs)) togetherWith
                    fadeOut(tween(DatewiseMotion.FastMs))
            },
            label = "add_sheet_step",
        ) { currentStep ->
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = DatewiseDimens.ScreenMargin)
                    .padding(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                when (currentStep) {
                    AddSheetStep.CHOICES -> {
                        Text(
                            text = stringResource(R.string.add_sheet_title),
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        AddOptionRow(
                            title = stringResource(R.string.add_scan_flyer),
                            subtitle = stringResource(R.string.add_scan_flyer_sub),
                            icon = Icons.Outlined.PhotoCamera,
                            onClick = { step = AddSheetStep.FLYER_SOURCE },
                            modifier = Modifier.testTag("add_option_scan_flyer"),
                        )
                        AddOptionRow(
                            title = stringResource(R.string.add_paste_message),
                            subtitle = stringResource(R.string.add_paste_message_sub),
                            icon = Icons.Outlined.ContentPaste,
                            onClick = {
                                onDismiss()
                                onOpenPasteMessage()
                            },
                            modifier = Modifier.testTag("add_option_paste_message"),
                        )
                        AddOptionRow(
                            title = stringResource(R.string.add_type_yourself),
                            subtitle = stringResource(R.string.add_type_yourself_sub),
                            icon = Icons.Outlined.EditCalendar,
                            onClick = {
                                onDismiss()
                                onTypeYourself()
                            },
                            modifier = Modifier.testTag("add_option_type_yourself"),
                        )
                        if (showPlaceReminderOption) {
                            AddOptionRow(
                                title = stringResource(R.string.add_place_reminder),
                                subtitle = stringResource(R.string.add_place_reminder_sub),
                                icon = Icons.Outlined.LocationOn,
                                iconTint = DatewiseThemeTokens.semantic.place,
                                onClick = {
                                    onDismiss()
                                    onAddPlaceReminder()
                                },
                                modifier = Modifier.testTag("add_option_place_reminder"),
                            )
                        }
                    }

                    AddSheetStep.FLYER_SOURCE -> {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            IconButton(onClick = { step = AddSheetStep.CHOICES }) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                                    contentDescription = stringResource(R.string.cd_back),
                                )
                            }
                            Text(
                                text = stringResource(R.string.add_scan_flyer),
                                style = MaterialTheme.typography.titleLarge,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                        }
                        AddOptionRow(
                            title = stringResource(R.string.add_take_photo),
                            subtitle = "Use your camera to capture a printed or screen flyer",
                            icon = Icons.Outlined.CameraAlt,
                            onClick = {
                                onDismiss()
                                onTakeFlyerPhoto()
                            },
                            modifier = Modifier.testTag("flyer_source_camera"),
                        )
                        AddOptionRow(
                            title = stringResource(R.string.add_choose_gallery),
                            subtitle = "Pick a saved flyer or screenshot from your phone",
                            icon = Icons.Outlined.Image,
                            onClick = {
                                onDismiss()
                                onPickFlyerGallery()
                            },
                            modifier = Modifier.testTag("flyer_source_gallery"),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun AddOptionRow(
    title: String,
    subtitle: String,
    icon: ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    iconTint: Color = MaterialTheme.colorScheme.primary,
) {
    val semantic = DatewiseThemeTokens.semantic
    DatewiseCard(
        modifier = modifier,
        onClick = onClick,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = iconTint,
                modifier = Modifier.size(24.dp),
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = semantic.softText,
                )
            }
        }
    }
}
