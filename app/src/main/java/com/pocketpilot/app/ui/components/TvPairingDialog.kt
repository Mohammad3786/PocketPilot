package com.pocketpilot.app.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pocketpilot.app.R
import com.pocketpilot.core.tv.TvPairingState
import com.pocketpilot.core.tv.protocol.AndroidTvProtocol

/**
 * Material 3 dialog driving Android TV Remote v2 pairing states.
 * Security invariant: NEVER logs pairing codes.
 */
@Composable
fun TvPairingDialog(
    pairingState: TvPairingState,
    onSubmitCode: (String) -> Unit,
    onRetry: () -> Unit,
    onCancel: () -> Unit,
) {
    if (pairingState is TvPairingState.Idle || pairingState is TvPairingState.Paired) return

    val haptic = LocalHapticFeedback.current
    var codeInput by remember(pairingState is TvPairingState.AwaitingCode) { mutableStateOf("") }
    val isCodeValid = codeInput.length == AndroidTvProtocol.ENCODING_SYMBOL_LENGTH &&
        codeInput.all { it.isHexChar() }
    val codeCd = stringResource(R.string.tv_pairing_code_cd)

    AlertDialog(
        onDismissRequest = onCancel,
        icon = if (pairingState is TvPairingState.Failed) {
            {
                Icon(
                    imageVector = Icons.Outlined.ErrorOutline,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.error,
                )
            }
        } else {
            null
        },
        title = {
            Text(
                text = if (pairingState is TvPairingState.Failed) {
                    stringResource(R.string.tv_pairing_failed_title)
                } else {
                    stringResource(R.string.tv_pairing_title)
                },
                modifier = Modifier.semantics { heading() },
            )
        },
        text = {
            when (pairingState) {
                is TvPairingState.Connecting -> Row(
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(22.dp),
                        strokeWidth = 2.5.dp,
                    )
                    Text(
                        text = stringResource(R.string.tv_pairing_connecting, pairingState.tvName),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
                is TvPairingState.AwaitingCode -> Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(
                        text = stringResource(
                            R.string.tv_pairing_code_instructions,
                            pairingState.tvName,
                            pairingState.host,
                        ),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    OutlinedTextField(
                        value = codeInput,
                        onValueChange = { raw ->
                            // Accept hex chars only, uppercase, capped at 6 characters.
                            codeInput = raw
                                .uppercase()
                                .filter { it.isHexChar() }
                                .take(AndroidTvProtocol.ENCODING_SYMBOL_LENGTH)
                        },
                        label = { Text(text = stringResource(R.string.tv_pairing_code_label)) },
                        placeholder = { Text(text = stringResource(R.string.tv_pairing_code_placeholder)) },
                        supportingText = {
                            Text(
                                text = stringResource(R.string.tv_pairing_code_hint, codeInput.length),
                            )
                        },
                        singleLine = true,
                        textStyle = MaterialTheme.typography.titleLarge.copy(
                            fontFamily = FontFamily.Monospace,
                            letterSpacing = 4.sp,
                        ),
                        keyboardOptions = KeyboardOptions(
                            capitalization = KeyboardCapitalization.Characters,
                            autoCorrectEnabled = false,
                            keyboardType = KeyboardType.Ascii,
                            imeAction = ImeAction.Done,
                        ),
                        keyboardActions = KeyboardActions(
                            onDone = {
                                if (isCodeValid) {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onSubmitCode(codeInput)
                                }
                            },
                        ),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .semantics { contentDescription = codeCd },
                    )
                }
                is TvPairingState.Verifying -> Row(
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(22.dp),
                        strokeWidth = 2.5.dp,
                    )
                    Text(
                        text = stringResource(R.string.tv_pairing_verifying, pairingState.tvName),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
                is TvPairingState.Failed -> Column(
                    modifier = Modifier
                        .verticalScroll(rememberScrollState())
                        .semantics { liveRegion = LiveRegionMode.Polite },
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(
                        text = pairingState.reason,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Text(
                                text = stringResource(R.string.capability_next_step_label),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary,
                            )
                            Text(
                                text = pairingState.nextStep,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
                TvPairingState.Idle,
                is TvPairingState.Paired,
                -> Unit
            }
        },
        confirmButton = {
            when (pairingState) {
                is TvPairingState.AwaitingCode -> TextButton(
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onSubmitCode(codeInput)
                    },
                    enabled = isCodeValid,
                    modifier = Modifier.heightIn(min = 48.dp),
                ) {
                    Text(text = stringResource(R.string.tv_action_pair))
                }
                is TvPairingState.Failed -> TextButton(
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onRetry()
                    },
                    modifier = Modifier.heightIn(min = 48.dp),
                ) {
                    Text(text = stringResource(R.string.tv_action_try_again))
                }
                else -> Unit
            }
        },
        dismissButton = {
            TextButton(
                onClick = onCancel,
                modifier = Modifier.heightIn(min = 48.dp),
            ) {
                Text(
                    text = if (pairingState is TvPairingState.Failed) {
                        stringResource(R.string.action_close_sheet)
                    } else {
                        stringResource(R.string.action_cancel)
                    },
                )
            }
        },
    )
}

private fun Char.isHexChar(): Boolean =
    this in '0'..'9' || this in 'A'..'F' || this in 'a'..'f'
