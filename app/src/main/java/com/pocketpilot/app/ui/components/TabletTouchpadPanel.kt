package com.pocketpilot.app.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.LockOpen
import androidx.compose.material.icons.outlined.TouchApp
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.pocketpilot.app.R
import com.pocketpilot.core.hid.HidMouseButton
import kotlin.math.abs
import kotlin.math.hypot

private const val TOUCHPAD_POINTER_SENSITIVITY = 0.85f
private const val SCROLL_PIXELS_PER_STEP = 36f
private const val BUTTON_SCROLL_STEP = 2

/**
 * F2 Bluetooth touchpad panel. Shown only when [HidState.Connected].
 *
 * Gesture mapping:
 * - 1-finger drag: relative mouse move with fractional remainder accumulation.
 * - 1-finger tap: left click.
 * - 2-finger tap: right click.
 * - 2-finger vertical drag: smooth scroll wheel.
 */
@Composable
fun TabletTouchpadPanel(
    isDragLocked: Boolean,
    onMouseMove: (dx: Int, dy: Int) -> Unit,
    onMouseClick: (HidMouseButton) -> Unit,
    onMouseScroll: (delta: Int) -> Unit,
    onDragLockChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptic = LocalHapticFeedback.current
    val touchSlop = LocalViewConfiguration.current.touchSlop

    val currentOnMouseMove by rememberUpdatedState(onMouseMove)
    val currentOnMouseClick by rememberUpdatedState(onMouseClick)
    val currentOnMouseScroll by rememberUpdatedState(onMouseScroll)
    val currentHaptic by rememberUpdatedState(haptic)

    val touchpadCd = stringResource(R.string.touchpad_surface_cd)
    val dragLockCd = stringResource(R.string.touchpad_action_drag_lock_cd)
    val scrollUpCd = stringResource(R.string.touchpad_action_scroll_up_cd)
    val scrollDownCd = stringResource(R.string.touchpad_action_scroll_down_cd)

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
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.touchpad_panel_title),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.semantics { heading() },
                )
                if (isDragLocked) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = MaterialTheme.colorScheme.primaryContainer,
                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    ) {
                        Text(
                            text = stringResource(R.string.touchpad_drag_lock_active),
                            style = MaterialTheme.typography.labelSmall,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        )
                    }
                }
            }

            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 240.dp)
                    .semantics { contentDescription = touchpadCd }
                    .pointerInput(touchSlop) {
                        awaitEachGesture {
                            awaitFirstDown(requireUnconsumed = false)

                            var maxPointersSeen = 1
                            var totalSingleDrag = 0f
                            var didDrag = false
                            var didScroll = false
                            var moveAccumX = 0f
                            var moveAccumY = 0f
                            var scrollAccumY = 0f
                            var previousTwoFingerY: Float? = null

                            while (true) {
                                val event = awaitPointerEvent()
                                val pressed = event.changes.filter { it.pressed }
                                if (pressed.isEmpty()) break

                                maxPointersSeen = maxOf(maxPointersSeen, pressed.size)

                                if (pressed.size == 1 && maxPointersSeen == 1) {
                                    previousTwoFingerY = null
                                    val change = pressed.first()
                                    val dx = change.position.x - change.previousPosition.x
                                    val dy = change.position.y - change.previousPosition.y
                                    totalSingleDrag += hypot(dx, dy)

                                    if (totalSingleDrag > touchSlop) {
                                        didDrag = true
                                    }
                                    if (didDrag) {
                                        moveAccumX += dx * TOUCHPAD_POINTER_SENSITIVITY
                                        moveAccumY += dy * TOUCHPAD_POINTER_SENSITIVITY
                                        val sendDx = moveAccumX.toInt()
                                        val sendDy = moveAccumY.toInt()
                                        if (sendDx != 0 || sendDy != 0) {
                                            moveAccumX -= sendDx
                                            moveAccumY -= sendDy
                                            currentOnMouseMove(sendDx, sendDy)
                                        }
                                    }
                                    change.consume()
                                } else if (pressed.size >= 2) {
                                    val avgY = (pressed[0].position.y + pressed[1].position.y) / 2f
                                    val prevY = previousTwoFingerY
                                    previousTwoFingerY = avgY

                                    if (prevY != null) {
                                        val deltaY = avgY - prevY
                                        if (abs(deltaY) > 0f) {
                                            scrollAccumY += deltaY
                                            if (abs(scrollAccumY) >= SCROLL_PIXELS_PER_STEP) {
                                                val steps = (scrollAccumY / SCROLL_PIXELS_PER_STEP).toInt()
                                                scrollAccumY -= steps * SCROLL_PIXELS_PER_STEP
                                                didScroll = true
                                                // Natural scroll: fingers up (deltaY < 0) -> wheel down (negative).
                                                currentOnMouseScroll(steps)
                                            }
                                        }
                                    }
                                    pressed.forEach { it.consume() }
                                } else {
                                    previousTwoFingerY = null
                                    pressed.forEach { it.consume() }
                                }
                            }

                            when {
                                maxPointersSeen == 1 && !didDrag -> {
                                    currentHaptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    currentOnMouseClick(HidMouseButton.LEFT)
                                }
                                maxPointersSeen == 2 && !didScroll -> {
                                    currentHaptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    currentOnMouseClick(HidMouseButton.RIGHT)
                                }
                            }
                        }
                    },
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(
                    width = if (isDragLocked) 2.dp else 1.5.dp,
                    color = if (isDragLocked) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
                    },
                ),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 240.dp)
                        .padding(20.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.TouchApp,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.85f),
                            modifier = Modifier.size(32.dp),
                        )
                        Text(
                            text = stringResource(R.string.touchpad_hint_primary),
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                        )
                        Text(
                            text = stringResource(R.string.touchpad_hint_secondary),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                FilledTonalButton(
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onMouseClick(HidMouseButton.LEFT)
                    },
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp),
                    shape = RoundedCornerShape(14.dp),
                ) {
                    Text(
                        text = stringResource(R.string.touchpad_action_left_click),
                        style = MaterialTheme.typography.labelLarge,
                    )
                }
                FilledTonalButton(
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onMouseClick(HidMouseButton.RIGHT)
                    },
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp),
                    shape = RoundedCornerShape(14.dp),
                ) {
                    Text(
                        text = stringResource(R.string.touchpad_action_right_click),
                        style = MaterialTheme.typography.labelLarge,
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                FilterChip(
                    selected = isDragLocked,
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onDragLockChange(!isDragLocked)
                    },
                    label = {
                        Text(
                            text = stringResource(R.string.touchpad_action_drag_lock),
                            style = MaterialTheme.typography.labelLarge,
                        )
                    },
                    leadingIcon = {
                        Icon(
                            imageVector = if (isDragLocked) Icons.Outlined.Lock else Icons.Outlined.LockOpen,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                    },
                    modifier = Modifier
                        .weight(1.2f)
                        .heightIn(min = 48.dp)
                        .semantics { contentDescription = dragLockCd },
                    shape = RoundedCornerShape(14.dp),
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                        selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
                        selectedLeadingIconColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    ),
                )
                OutlinedButton(
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onMouseScroll(BUTTON_SCROLL_STEP)
                    },
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .semantics { contentDescription = scrollUpCd },
                    shape = RoundedCornerShape(14.dp),
                ) {
                    Text(
                        text = stringResource(R.string.touchpad_action_scroll_up),
                        style = MaterialTheme.typography.labelLarge,
                    )
                }
                OutlinedButton(
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onMouseScroll(-BUTTON_SCROLL_STEP)
                    },
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .semantics { contentDescription = scrollDownCd },
                    shape = RoundedCornerShape(14.dp),
                ) {
                    Text(
                        text = stringResource(R.string.touchpad_action_scroll_down),
                        style = MaterialTheme.typography.labelLarge,
                    )
                }
            }
        }
    }
}
