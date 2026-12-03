package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Clear
import androidx.compose.material.icons.outlined.ContentPaste
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusEvent
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.ui.components.DatewisePrimaryButton
import com.example.ui.theme.DatewiseDimens
import com.example.ui.theme.DatewiseThemeTokens
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun PasteMessageScreen(
    onBack: () -> Unit,
    onReadMessage: (String) -> Unit,
    cooldownSeconds: Int = 0,
    isReadingBusy: Boolean = false,
) {
    val semantic = DatewiseThemeTokens.semantic
    val clipboardManager = LocalClipboardManager.current
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    val inputBringIntoView = remember { BringIntoViewRequester() }
    val scrollState = rememberScrollState()

    var messageInput by remember { mutableStateOf("") }
    var clipboardEmptyHint by remember { mutableStateOf(false) }
    var hasSubmitted by remember(isReadingBusy, cooldownSeconds) { mutableStateOf(false) }

    val imeBottom = WindowInsets.ime.getBottom(density)
    val navBarBottom = WindowInsets.navigationBars.getBottom(density)
    val useImePadding = imeBottom > navBarBottom

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = stringResource(R.string.add_paste_message),
                        style = MaterialTheme.typography.titleLarge,
                    )
                },
                navigationIcon = {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.testTag("paste_screen_back"),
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
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .then(
                    if (useImePadding) {
                        Modifier.imePadding()
                    } else {
                        Modifier.navigationBarsPadding()
                    },
                ),
        ) {
            BoxWithConstraints(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
            ) {
                val availableHeight = maxHeight
                val targetMinInputHeight = (availableHeight - 156.dp).coerceAtLeast(140.dp)

                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(scrollState)
                        .padding(horizontal = DatewiseDimens.ScreenMargin, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(
                        text = "Paste an invite, group announcement, or chat message. Greetings and extra talk will be ignored.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = semantic.softText,
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        OutlinedButton(
                            onClick = {
                                val clipText = clipboardManager.getText()?.text.orEmpty().trim()
                                if (clipText.isNotEmpty()) {
                                    messageInput = clipText
                                    clipboardEmptyHint = false
                                } else {
                                    clipboardEmptyHint = true
                                }
                            },
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)),
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("paste_clipboard_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.ContentPaste,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(modifier = Modifier.size(8.dp))
                            Text(
                                text = stringResource(R.string.paste_button),
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }

                        if (messageInput.isNotBlank()) {
                            TextButton(
                                onClick = {
                                    messageInput = ""
                                    clipboardEmptyHint = false
                                },
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("paste_clear_button"),
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Clear,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp),
                                )
                                Spacer(modifier = Modifier.size(4.dp))
                                Text(
                                    text = "Clear",
                                    style = MaterialTheme.typography.labelMedium,
                                )
                            }
                        }
                    }

                    if (clipboardEmptyHint) {
                        Text(
                            text = "Nothing copied yet. Copy an invite message first, or type it below.",
                            style = MaterialTheme.typography.bodySmall,
                            color = semantic.headsUp,
                        )
                    }

                    OutlinedTextField(
                        value = messageInput,
                        onValueChange = {
                            messageInput = it
                            if (clipboardEmptyHint) clipboardEmptyHint = false
                        },
                        placeholder = {
                            Text(
                                text = stringResource(R.string.paste_placeholder),
                                style = MaterialTheme.typography.bodyMedium,
                                color = semantic.softText,
                            )
                        },
                        minLines = 5,
                        shape = RoundedCornerShape(DatewiseDimens.CardCorner),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = targetMinInputHeight)
                            .bringIntoViewRequester(inputBringIntoView)
                            .onFocusEvent { state ->
                                if (state.isFocused) {
                                    scope.launch {
                                        inputBringIntoView.bringIntoView()
                                        delay(220L)
                                        inputBringIntoView.bringIntoView()
                                    }
                                }
                            }
                            .testTag("paste_message_input"),
                    )
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = DatewiseDimens.ScreenMargin, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (cooldownSeconds > 0) {
                    Text(
                        text = if (cooldownSeconds == 1) {
                            stringResource(R.string.error_too_many_requests_countdown_one)
                        } else {
                            stringResource(R.string.error_too_many_requests_countdown, cooldownSeconds)
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = semantic.headsUp,
                        modifier = Modifier.testTag("paste_cooldown_message"),
                    )
                }

                DatewisePrimaryButton(
                    text = stringResource(R.string.read_message_button),
                    enabled = messageInput.isNotBlank() && !hasSubmitted && !isReadingBusy && cooldownSeconds <= 0,
                    onClick = {
                        if (!hasSubmitted && !isReadingBusy && cooldownSeconds <= 0) {
                            hasSubmitted = true
                            onReadMessage(messageInput.trim())
                        }
                    },
                    modifier = Modifier.testTag("read_message_submit_button"),
                )
            }
        }
    }
}
