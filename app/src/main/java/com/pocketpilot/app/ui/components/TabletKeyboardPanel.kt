package com.pocketpilot.app.ui.components

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.KeyboardArrowUp
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.pocketpilot.app.R
import com.pocketpilot.core.hid.HidShortcut
import com.pocketpilot.core.hid.HidSpecialKey

private data class ShortcutItem(
    val shortcut: HidShortcut,
    val labelRes: Int,
)

private val keyboardShortcuts = listOf(
    ShortcutItem(HidShortcut.SELECT_ALL, R.string.shortcut_select_all),
    ShortcutItem(HidShortcut.COPY, R.string.shortcut_copy),
    ShortcutItem(HidShortcut.PASTE, R.string.shortcut_paste),
    ShortcutItem(HidShortcut.CUT, R.string.shortcut_cut),
    ShortcutItem(HidShortcut.UNDO, R.string.shortcut_undo),
    ShortcutItem(HidShortcut.SWITCH_APP, R.string.shortcut_switch_app),
)

/**
 * F1 Bluetooth keyboard panel. Shown only when [HidState.Connected].
 * Security invariant: NEVER logs typed text; clears input only when [sendSuccessVersion] advances.
 */
@Composable
fun TabletKeyboardPanel(
    isSendingText: Boolean,
    sendSuccessVersion: Int,
    onSendText: (String) -> Unit,
    onSendKey: (HidSpecialKey) -> Unit,
    onSendShortcut: (HidShortcut) -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptic = LocalHapticFeedback.current
    var text by rememberSaveable { mutableStateOf("") }
    var lastHandledSuccessVersion by rememberSaveable { mutableIntStateOf(sendSuccessVersion) }

    LaunchedEffect(sendSuccessVersion) {
        if (sendSuccessVersion > lastHandledSuccessVersion) {
            text = ""
            lastHandledSuccessVersion = sendSuccessVersion
        }
    }

    val submitText = {
        if (text.isNotEmpty() && !isSendingText) {
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            onSendText(text)
        }
    }

    ElevatedCard(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.elevatedCardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainer,
        ),
        elevation = CardDefaults.elevatedCardElevation(defaultElevation = 2.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(
                text = stringResource(R.string.keyboard_panel_title),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.semantics { heading() },
            )

            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text(text = stringResource(R.string.keyboard_text_label)) },
                    placeholder = { Text(text = stringResource(R.string.keyboard_text_placeholder)) },
                    singleLine = false,
                    maxLines = 4,
                    enabled = !isSendingText,
                    shape = RoundedCornerShape(14.dp),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                    keyboardActions = KeyboardActions(onSend = { submitText() }),
                )

                Button(
                    onClick = submitText,
                    enabled = text.isNotEmpty() && !isSendingText,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp),
                    shape = RoundedCornerShape(14.dp),
                ) {
                    if (isSendingText) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.onPrimary,
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = stringResource(R.string.keyboard_sending),
                            style = MaterialTheme.typography.labelLarge,
                        )
                    } else {
                        Icon(
                            imageVector = Icons.AutoMirrored.Outlined.Send,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = stringResource(R.string.keyboard_action_send),
                            style = MaterialTheme.typography.labelLarge,
                        )
                    }
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = stringResource(R.string.keyboard_keys_label),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    KeyActionButton(
                        label = stringResource(R.string.keyboard_key_enter),
                        onClick = { onSendKey(HidSpecialKey.ENTER) },
                    )
                    KeyActionButton(
                        label = stringResource(R.string.keyboard_key_backspace),
                        onClick = { onSendKey(HidSpecialKey.BACKSPACE) },
                    )
                    KeyActionButton(
                        label = stringResource(R.string.keyboard_key_tab),
                        onClick = { onSendKey(HidSpecialKey.TAB) },
                    )
                    KeyActionButton(
                        label = stringResource(R.string.keyboard_key_esc),
                        onClick = { onSendKey(HidSpecialKey.ESCAPE) },
                    )
                    KeyActionButton(
                        label = stringResource(R.string.keyboard_key_space),
                        onClick = { onSendKey(HidSpecialKey.SPACE) },
                    )
                }
            }

            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = stringResource(R.string.keyboard_arrows_label),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.align(Alignment.Start),
                )
                ArrowKeyButton(
                    icon = Icons.Outlined.KeyboardArrowUp,
                    contentDescription = stringResource(R.string.keyboard_arrow_up_cd),
                    onClick = { onSendKey(HidSpecialKey.ARROW_UP) },
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    ArrowKeyButton(
                        icon = Icons.AutoMirrored.Outlined.KeyboardArrowLeft,
                        contentDescription = stringResource(R.string.keyboard_arrow_left_cd),
                        onClick = { onSendKey(HidSpecialKey.ARROW_LEFT) },
                    )
                    ArrowKeyButton(
                        icon = Icons.Outlined.KeyboardArrowDown,
                        contentDescription = stringResource(R.string.keyboard_arrow_down_cd),
                        onClick = { onSendKey(HidSpecialKey.ARROW_DOWN) },
                    )
                    ArrowKeyButton(
                        icon = Icons.AutoMirrored.Outlined.KeyboardArrowRight,
                        contentDescription = stringResource(R.string.keyboard_arrow_right_cd),
                        onClick = { onSendKey(HidSpecialKey.ARROW_RIGHT) },
                    )
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = stringResource(R.string.keyboard_shortcuts_label),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    keyboardShortcuts.forEach { item ->
                        AssistChip(
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onSendShortcut(item.shortcut)
                            },
                            label = {
                                Text(
                                    text = stringResource(item.labelRes),
                                    style = MaterialTheme.typography.labelLarge,
                                )
                            },
                            modifier = Modifier.heightIn(min = 48.dp),
                            shape = RoundedCornerShape(12.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun KeyActionButton(
    label: String,
    onClick: () -> Unit,
) {
    val haptic = LocalHapticFeedback.current
    FilledTonalButton(
        onClick = {
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            onClick()
        },
        modifier = Modifier.heightIn(min = 48.dp),
        shape = RoundedCornerShape(12.dp),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
        )
    }
}

@Composable
private fun ArrowKeyButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
) {
    val haptic = LocalHapticFeedback.current
    FilledTonalIconButton(
        onClick = {
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            onClick()
        },
        modifier = Modifier.size(56.dp),
        shape = RoundedCornerShape(14.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            modifier = Modifier.size(28.dp),
        )
    }
}
