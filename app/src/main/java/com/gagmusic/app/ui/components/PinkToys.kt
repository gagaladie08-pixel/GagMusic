package com.gagmusic.app.ui.components

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import kotlin.math.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Three charms (heart, star, tiny cover) hanging from the clapet and swinging with the beat. */
@Composable
internal fun PinkCharms(artwork: String, x: Dp, y: Dp, time: Float, beat: Float) {
    listOf(34.dp, 58.dp, 82.dp).forEachIndexed { i, length ->
        Box(Modifier.offset(x - 13.dp + (i * 7 - 4).dp, y).size(26.dp, length + 28.dp).graphicsLayer {
            transformOrigin = TransformOrigin(.5f, 0f)
            rotationZ = sin(time * (2.6f - i * .4f) + i) * (6f + beat * 20f) - i * 5f
        }) {
            Canvas(Modifier.fillMaxSize()) {
                val end = length.toPx()
                var bead = 3.dp.toPx()
                while (bead < end) {
                    drawCircle(Color.White, 2.dp.toPx(), Offset(center.x, bead))
                    bead += 6.dp.toPx()
                }
                val at = Offset(center.x, end + 13.dp.toPx())
                val r = 12.dp.toPx()
                if (i == 0) {
                    val heart = Path().apply {
                        moveTo(at.x, at.y + r)
                        cubicTo(at.x - r * 1.8f, at.y - r * .2f, at.x - r * .7f, at.y - r * 1.4f, at.x, at.y - r * .4f)
                        cubicTo(at.x + r * .7f, at.y - r * 1.4f, at.x + r * 1.8f, at.y - r * .2f, at.x, at.y + r)
                    }
                    drawPath(heart, Color(0xFFFF2F92))
                    drawPath(heart, Color.White, style = Stroke(1.5.dp.toPx()))
                } else if (i == 1) {
                    val star = Path()
                    repeat(10) {
                        val angle = it * PI.toFloat() / 5f - PI.toFloat() / 2f
                        val far = if (it % 2 == 0) r else r * .45f
                        val p = at + Offset(cos(angle), sin(angle)) * far
                        if (it == 0) star.moveTo(p.x, p.y) else star.lineTo(p.x, p.y)
                    }
                    star.close()
                    drawPath(star, Color(0xFF5FB8FF))
                    drawPath(star, Color.White, style = Stroke(1.5.dp.toPx()))
                } else drawCircle(Color.White, r + 1.dp.toPx(), at)
            }
            if (i == 2) AsyncImage(artwork, null, Modifier.offset(2.dp, length + 2.dp).size(22.dp).clip(CircleShape),
                contentScale = ContentScale.Crop)
        }
    }
}

/** A tiny synthesized « pop », played over the music. */
private fun popSound(): AudioTrack? = runCatching {
    val rate = 22_050
    val samples = ShortArray(rate / 16) {
        val p = it / (rate / 16f)
        (sin(2 * PI * (320 + 900 * p) * it / rate) * (1 - p) * (1 - p) * 9000).toInt().toShort()
    }
    AudioTrack.Builder()
        .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build())
        .setAudioFormat(AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT).setSampleRate(rate)
            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
        .setTransferMode(AudioTrack.MODE_STATIC)
        .setBufferSizeInBytes(samples.size * 2)
        .build().also { it.write(samples, 0, samples.size) }
}.getOrNull()

/** During silences, bubbles drift up the screen and burst under the finger. */
@Composable
internal fun PinkPopBubbles(bubble: ImageBitmap, wide: Dp, tall: Dp, time: Float) {
    val sound = remember { popSound() }
    DisposableEffect(Unit) { onDispose { sound?.release() } }
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    listOf(.04f to .24f, .79f to .2f, .02f to .5f, .8f to .47f, .12f to .72f, .66f to .75f, .39f to .83f)
        .forEachIndexed { i, (x, y) ->
            val burst = remember { Animatable(0f) }
            val size = wide * (.16f + (i % 3) * .03f)
            Box(Modifier.offset(wide * x, tall * y + (sin(time * 1.6f + i) * 10f).dp).size(size)
                .clickable(remember { MutableInteractionSource() }, indication = null, enabled = burst.value == 0f) {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    sound?.run { runCatching { stop(); reloadStaticData(); play() } }
                    scope.launch {
                        burst.animateTo(1f, tween(350))
                        delay(2500)
                        burst.snapTo(0f)
                    }
                }) {
                Canvas(Modifier.fillMaxSize()) {
                    val p = burst.value
                    if (p == 0f) pinkSticker(bubble, center, this.size.width)
                    else if (p < 1f) repeat(10) {
                        val angle = it * 2f * PI.toFloat() / 10f
                        drawCircle(Color.White, this.size.width * .07f * (1f - p),
                            center + Offset(cos(angle), sin(angle)) * (this.size.width * (.3f + .5f * p)), alpha = 1f - p)
                    }
                }
            }
        }
}

/** Last chorus: gumball after gumball, the cover appears. [built] goes from 0 to 1. */
@Composable
internal fun PinkGumCover(artwork: String, wide: Dp, tall: Dp, built: Float) {
    val side = wide * .84f
    val cells = 9
    // Rows fill from the bottom, in a jumbled order within neighbouring rows.
    val order = remember { (0 until cells * cells).sortedBy { (cells - it / cells) * cells + (it * 37) % (cells * 2) } }
    val shown = (built * order.size).toInt()
    AsyncImage(artwork, null, Modifier.offset((wide - side) / 2, tall * .4f).size(side).drawWithContent {
        val step = size.width / cells
        val path = Path()
        order.take(shown).forEach {
            val c = Offset((it % cells + .5f) * step, (it / cells + .5f) * step)
            path.addOval(Rect(c.x - step * .72f, c.y - step * .72f, c.x + step * .72f, c.y + step * .72f))
        }
        clipPath(path) { this@drawWithContent.drawContent() }
        order.take(shown).forEach {
            val c = Offset((it % cells + .5f) * step, (it / cells + .5f) * step)
            drawCircle(Color.White, step * .46f, c, alpha = .35f, style = Stroke(step * .04f))
            drawCircle(Color.White, step * .09f, c - Offset(step * .18f, step * .18f), alpha = .7f)
        }
    }, contentScale = ContentScale.Crop)
}

/** Second chorus: the machine cannot hold them any more. */
internal fun DrawScope.pinkSpill(time: Float) {
    val radius = size.width * .035f
    repeat(18) {
        val p = (time * .7f + it / 18f) % 1f
        val side = if (it % 2 == 0) 1f else -1f
        val at = Offset(center.x + side * size.width * (.08f + p * (.2f + (it % 5) * .06f)),
            size.height * (.74f - .2f * sin(p * PI.toFloat()) + .24f * p * p))
        drawCircle(listOf(Color(0xFFFF2F92), Color(0xFF5FB8FF), Color(0xFFFF8CC6))[it % 3], radius, at)
        drawCircle(Color.White, radius * .28f, at - Offset(radius * .35f, radius * .35f))
    }
}

/** The gumball that carries the message. */
internal fun DrawScope.pinkMessageBall(at: Offset, radius: Float, alpha: Float) {
    drawCircle(Brush.radialGradient(listOf(Color.White, Color(0xFFFF2F92), Color(0xFF9B0050)),
        at - Offset(radius * .35f, radius * .35f), radius * 1.6f), radius, at, alpha = alpha)
    if (alpha > .5f) pinkEnvelope(at, radius, 0f)
}

/** The message gumball flattens into a disc on its way to the player. */
internal fun DrawScope.pinkMessageDisc(at: Offset, radius: Float, progress: Float) {
    val alpha = 1f - progress * progress
    rotate(progress * 540f, at) {
        drawCircle(Brush.sweepGradient(listOf(Color(0xFFFF9ED0), Color.White, Color(0xFF87CEEB), Color.White, Color(0xFFFF9ED0)), at),
            radius, at, alpha = alpha)
        drawCircle(PinkPlum, radius * .1f, at, alpha = alpha)
    }
    if (progress < .6f) pinkEnvelope(at, radius * .7f, progress * 540f)
}
