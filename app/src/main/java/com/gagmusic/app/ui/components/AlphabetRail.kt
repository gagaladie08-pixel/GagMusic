package com.gagmusic.app.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.gagmusic.app.ui.theme.LocalUniverse
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * The alphabet rail, on the right edge of a long list.
 *
 * You press it and drag: the letter under the finger is applied immediately and a bubble
 * shows which one it is, because on a rail a few millimetres wide the finger hides the
 * letter it is choosing. A haptic tick marks every change of letter — with 931 tracks in
 * the list, the difference between "I moved one letter" and "I moved four" has to be felt,
 * not seen.
 *
 * It fades out while a search is active: a rail that jumps into the middle of filtered
 * results is lying about where the letters are.
 */
@Composable
fun AlphabetRail(
    buckets: List<String>,
    active: Boolean,
    onPick: (String) -> Unit,
    modifier: Modifier = Modifier,
    visible: Boolean = true,
) {
    if (!visible || buckets.isEmpty()) return
    val universe = LocalUniverse.current
    val haptics = LocalHapticFeedback.current
    val layoutDirection = LocalLayoutDirection.current
    var picked by remember { mutableStateOf<String?>(null) }
    var height by remember { mutableFloatStateOf(0f) }
    val scope = rememberCoroutineScope()
    var tapJob by remember { mutableStateOf<Job?>(null) }
    val bubbleAlpha by animateFloatAsState(if (picked != null) 1f else 0f, tween(120), label = "bubble")

    /** Letter at a vertical position, or null when the finger is outside the rail. */
    fun letterAt(y: Float): String? {
        if (height <= 0f || buckets.isEmpty()) return null
        val slot = (y / (height / buckets.size)).toInt().coerceIn(0, buckets.lastIndex)
        return buckets[slot]
    }

    Box(modifier.fillMaxHeight().width(28.dp)) {
        Column(
            Modifier
                .fillMaxHeight()
                .testTag("alphabet_rail")
                .alpha(if (active) .35f else 1f)
                .pointerInput(buckets, height) {
                    detectVerticalDragGestures(
                        onDragStart = { offset ->
                            height = size.height.toFloat()
                            letterAt(offset.y)?.let { picked = it; onPick(it); haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove) }
                        },
                        onVerticalDrag = { change, _ ->
                            change.consume()
                            val letter = letterAt(change.position.y) ?: return@detectVerticalDragGestures
                            if (letter != picked) {
                                picked = letter; onPick(letter)
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            }
                        },
                        onDragEnd = { picked = null },
                        onDragCancel = { picked = null },
                    )
                }
                .onSizeChanged { height = it.height.toFloat() }
                // A rail that answers only to a drag looks broken: tapping a letter is the
                // obvious gesture, and it must land on the same letter a drag would.
                .pointerInput(buckets, height) {
                    detectTapGestures { offset ->
                        val letter = letterAt(offset.y) ?: return@detectTapGestures
                        picked = letter
                        onPick(letter)
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        // The bubble has to disappear on its own: a tap leaves no finger to
                        // tell us when the selection is over.
                        tapJob?.cancel()
                        tapJob = scope.launch { delay(700); if (picked == letter) picked = null }
                    }
                },
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            val size = when {
                buckets.size <= 8 -> 13.sp
                buckets.size <= 16 -> 11.sp
                else -> 9.5.sp
            }
            buckets.forEach { bucket ->
                Text(
                    bucket,
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = size),
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center,
                    color = if (picked == bucket) universe.accent else universe.text.copy(alpha = .72f),
                    modifier = Modifier.padding(vertical = 1.dp).then(
                        if (picked == bucket) Modifier.scale(1.25f) else Modifier,
                    ),
                )
            }
        }
        // The bubble sits to the side of the rail the thumb is not covering.
        val shown = picked
        if (shown != null) {
            val bubbleOnRight = layoutDirection == androidx.compose.ui.unit.LayoutDirection.Ltr
            Box(
                Modifier
                    .align(Alignment.CenterStart)
                    .offset(x = if (bubbleOnRight) (-52).dp else 40.dp, y = 0.dp)
                    .alpha(bubbleAlpha)
                    .size(48.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(universe.surface.copy(alpha = .97f)),
                contentAlignment = Alignment.Center,
            ) {
                Text(shown, style = MaterialTheme.typography.titleLarge, color = universe.accent)
            }
        }
    }
}
