package com.gagmusic.app.ui.components

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.IntSize

/**
 * "Hold, then drag" for the games of the immersive scenes. A short tap and a quick swipe are left
 * untouched, so they keep doing what they do in the player. Only once the finger has stayed still
 * long enough (with a small vibration) does the drag belong to the scene.
 */
internal fun Modifier.holdThenDrag(
    accepts: (Offset, IntSize) -> Boolean = { _, _ -> true },
    onStart: (Offset) -> Unit,
    onDrag: (PointerInputChange) -> Unit,
    onEnd: () -> Unit,
): Modifier = composed {
    val haptic = LocalHapticFeedback.current
    val start = rememberUpdatedState(onStart)
    val move = rememberUpdatedState(onDrag)
    val end = rememberUpdatedState(onEnd)
    pointerInput(Unit) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            if (!accepts(down.position, size)) return@awaitEachGesture
            // Null means the finger neither left nor moved before the delay: the hold succeeded.
            val gaveUp = withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
                while (true) {
                    val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                    if (!change.pressed || change.isConsumed ||
                        (change.position - down.position).getDistance() > viewConfiguration.touchSlop) break
                }
                true
            }
            if (gaveUp != null) return@awaitEachGesture
            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
            start.value(down.position)
            drag(down.id) { change ->
                move.value(change)
                change.consume()
            }
            // The lift must not count as a tap.
            currentEvent.changes.forEach { it.consume() }
            end.value()
        }
    }
}
