@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package com.gagmusic.app.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.gagmusic.app.R
import com.gagmusic.app.data.LyricLine
import com.gagmusic.app.playback.AudioTap
import com.gagmusic.app.ui.theme.LocalEffects
import kotlin.math.*
import kotlin.random.Random

private val Gold = Color(0xFFFFD700)
private val Night = Color(0xFF1C0430)

private fun DrawScope.prop(image: ImageBitmap, x: Float, y: Float, width: Float, alpha: Float = 1f, grow: Float = 1f) {
    val height = width * image.height / image.width * grow
    drawImage(image, dstOffset = IntOffset(x.toInt(), y.toInt()), dstSize = IntSize(width.toInt(), height.toInt().coerceAtLeast(1)),
        alpha = alpha.coerceIn(0f, 1f))
}

/** Slay Queen: verses walk down a runway under the flashes, the chorus is a coronation in liquid gold. */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
@Composable
internal fun QueenScene(title: String, artist: String, lines: List<LyricLine>, active: Int, now: Long, onReveal: () -> Unit) {
    val runway = ImageBitmap.imageResource(R.drawable.queen_runway)
    val camera = ImageBitmap.imageResource(R.drawable.queen_camera)
    val shoe = ImageBitmap.imageResource(R.drawable.queen_shoe)
    val crown = ImageBitmap.imageResource(R.drawable.queen_crown)
    val drip = ImageBitmap.imageResource(R.drawable.queen_drip)
    DisposableEffect(Unit) { angelImmersive = true; onDispose { angelImmersive = false } }
    val effects = LocalEffects.current
    val line = lines.getOrNull(active)
    val chorus = isChorus(lines, active)
    var first = active
    while (first > 0 && isChorus(lines, first - 1) == chorus) first--
    val section = if (effects) ((now - (lines.getOrNull(first)?.timeMs ?: 0L)) / 900f).coerceIn(0f, 1f) else 1f
    val eased = 1f - (1f - section).pow(3)
    // A volley of flashes, only when passing between verse and chorus.
    val volley = if (effects && line != null && active > 0 && first == active) ((now - line.timeMs) / 600f).coerceIn(0f, 1f) else 1f
    val energy = if (effects) AudioTap.energy else 0f
    val time = if (effects) now / 1000f else 0f
    val font = MaterialTheme.typography.titleLarge.fontFamily
    val text = line?.text.orEmpty()
    val words = Regex("\\S+").findAll(text).toList()
    val next = lines.getOrNull(active + 1)?.timeMs ?: line?.endMs ?: ((line?.timeMs ?: 0L) + 4000L)
    val span = ((next - (line?.timeMs ?: 0L)) * .7f).coerceIn(300f, 4000f)
    val starts = words.map { word ->
        val l = line ?: return@map 0L
        val real = l.words.firstOrNull { word.range.first < it.endChar && word.range.last >= it.startChar }
        (real?.startMs ?: (l.timeMs + (span * word.range.first / text.length).toLong())).coerceIn(l.timeMs, l.timeMs + span.toLong())
    }
    BoxWithConstraints(Modifier.fillMaxSize().testTag("immersive_lyrics").clickable(onClick = onReveal)) {
        val wide = maxWidth
        Canvas(Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            drawRect(Brush.verticalGradient(listOf(Night.copy(alpha = .75f), Color(0xB3300850), Night.copy(alpha = .92f))))
            val runwayWidth = w * 1.1f
            prop(runway, -w * .05f, h * 1.02f - runwayWidth * runway.height / runway.width + (1f - eased) * h * .2f,
                runwayWidth, if (chorus) .55f else 1f)
            // Paparazzi on both sides; each new word fires one of them.
            val newest = starts.indexOfLast { now >= it }
            val age = if (newest >= 0) now - starts[newest] else 1000L
            for (side in 0..1) scale(if (side == 0) 1f else -1f, 1f, Offset(w / 2, h / 2)) {
                val width = w * .28f
                rotate(sin(time * 2f + side) * 4f, Offset(w * .08f, h * .74f)) { prop(camera, -w * .05f, h * .68f, width) }
                if (effects && !chorus && newest >= 0 && newest % 2 == side && age < 170) {
                    val lamp = Offset(w * .11f, h * .695f)
                    drawCircle(Brush.radialGradient(listOf(Color.White, Gold.copy(alpha = .5f), Color.Transparent), lamp, w * .45f),
                        w * .45f, lamp, alpha = 1f - age / 170f)
                }
                val tap = Offset(w * .12f, h * .95f)
                rotate(-10f * energy - 6f * abs(sin(time * 4f + side * 1.5f)), tap) { prop(shoe, -w * .03f, h * .89f, w * .32f) }
            }
            // Gold dust.
            val random = Random(9)
            repeat(40) {
                val at = Offset(random.nextFloat() * w, ((random.nextFloat() + time * .04f) % 1f) * h)
                drawCircle(Gold, w * .006f * random.nextFloat() * (1f + energy), at, alpha = abs(sin(time * 3f + it)))
            }
            if (chorus) {
                // Liquid gold pours from the top, then the crown comes down.
                prop(drip, -w * .02f, 0f, w * 1.04f, grow = .15f + .85f * eased + .08f * sin(time * 1.7f))
                val width = w * .56f
                val y = h * .2f - (1f - eased) * h * .5f + sin(time * 1.5f) * h * .006f
                val heart = Offset(w / 2, y + width * .5f)
                drawCircle(Brush.radialGradient(listOf(Gold.copy(alpha = .45f + energy * .3f), Color.Transparent), heart, w * .6f), w * .6f, heart)
                prop(crown, (w - width) / 2, y, width)
                repeat(10) {
                    val p = Offset((w - width) / 2 + random.nextFloat() * width, y + random.nextFloat() * width)
                    val r = w * .03f * max(0f, sin(time * 5f + it * 1.7f))
                    drawLine(Color.White, p - Offset(r, 0f), p + Offset(r, 0f), 3f)
                    drawLine(Color.White, p - Offset(0f, r), p + Offset(0f, r), 3f)
                }
            }
        }
        if (line != null && text.isNotBlank()) {
            val longest = words.maxOfOrNull { it.value.length } ?: 1
            val size = minOf(if (text.length <= 40) 44f else 34f, (wide.value - 56f) / (longest * .72f))
            val style = TextStyle(fontFamily = font, fontWeight = FontWeight.Black, fontSize = size.sp,
                lineHeight = (size * 1.35f).sp, textAlign = TextAlign.Center)
            FlowRow(Modifier.align(BiasAlignment(0f, if (chorus) .3f else .05f)).fillMaxWidth().padding(horizontal = 24.dp)
                .background(Brush.radialGradient(listOf(Night.copy(alpha = .75f), Color.Transparent))).padding(vertical = 30.dp),
                horizontalArrangement = Arrangement.Center) {
                words.forEachIndexed { i, word ->
                    val t = if (effects) ((now - starts[i]) / 420f).coerceIn(0f, 1f) else 1f
                    val shown = if (chorus) word.value.uppercase() else word.value
                    Box(Modifier.padding(horizontal = 5.dp).graphicsLayer {
                        alpha = if (t > 0f) (t * 2f).coerceAtMost(1f) else 0f
                        if (chorus) {
                            scaleX = 1f + (1f - t) * 1.2f
                            scaleY = scaleX
                        } else {
                            // Walks down the runway towards the front, hips swaying.
                            scaleX = .2f + .8f * t
                            scaleY = scaleX
                            translationY = -(1f - t) * 520f
                            rotationZ = sin(t * PI.toFloat() * 3f) * 7f * (1f - t)
                        }
                    }) {
                        Text(shown, style = style.copy(color = Color(0xFF2A0840), drawStyle = Stroke(12f, join = StrokeJoin.Round)))
                        Text(shown, style = style.copy(brush = Brush.verticalGradient(
                            if (chorus) listOf(Color(0xFFFFF6C2), Gold, Color(0xFFC98A00)) else listOf(Color.White, Color(0xFFFFE9A8)))))
                    }
                }
            }
        }
        if (volley < 1f) Canvas(Modifier.fillMaxSize()) {
            val random = Random((volley * 6).toInt())
            repeat(3) {
                val at = Offset(random.nextFloat() * size.width, random.nextFloat() * size.height)
                drawCircle(Brush.radialGradient(listOf(Color.White, Color.Transparent), at, size.width * .5f), size.width * .5f, at, alpha = 1f - volley)
            }
            drawRect(Color.White, alpha = .7f * (1f - volley) * abs(cos(volley * 14f)))
        }
        Column(Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(top = 8.dp, start = 24.dp, end = 24.dp)
            .background(Night.copy(alpha = .88f), RoundedCornerShape(12.dp)).border(2.dp, Gold, RoundedCornerShape(12.dp))
            .padding(horizontal = 18.dp, vertical = 6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = Color.White, maxLines = 1,
                overflow = TextOverflow.Ellipsis, modifier = Modifier.testTag("immersive_title"))
            Text(artist, style = MaterialTheme.typography.bodySmall, color = Gold, maxLines = 1)
        }
    }
}
