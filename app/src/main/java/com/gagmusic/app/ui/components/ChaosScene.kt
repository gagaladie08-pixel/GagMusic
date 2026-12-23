@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package com.gagmusic.app.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CutCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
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

private val Silver = Color(0xFFC0C0C0)
private val Steel = Color(0xFF1A1A1A)
private val Void = Color(0xFF050505)
private val Chrome = listOf(Color.White, Color(0xFF8A8A8A), Color(0xFFF0F0F0), Color(0xFFB0B0B0))

private fun DrawScope.piece(image: ImageBitmap, x: Float, y: Float, width: Float, alpha: Float = 1f) {
    drawImage(image, dstOffset = IntOffset(x.toInt(), y.toInt()),
        dstSize = IntSize(width.toInt().coerceAtLeast(1), (width * image.height / image.width).toInt().coerceAtLeast(1)),
        alpha = alpha.coerceIn(0f, 1f))
}

/** A chain hanging from the top down to [end], made of one repeated link tile. */
private fun DrawScope.chain(image: ImageBitmap, x: Float, end: Float, width: Float) {
    val step = width * image.height / image.width
    var y = end - step
    while (y > -step) {
        piece(image, x - width / 2, y, width)
        y -= step
    }
}

/** Chaos Born, "La Métamorphose": verses are riveted beside the chrysalis, the chorus is the birth. */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
@Composable
internal fun ChaosScene(title: String, artist: String, lines: List<LyricLine>, active: Int, now: Long, onReveal: () -> Unit) {
    val chrysalis = ImageBitmap.imageResource(R.drawable.chaos_chrysalis)
    val wing = ImageBitmap.imageResource(R.drawable.chaos_wing)
    val links = ImageBitmap.imageResource(R.drawable.chaos_chain)
    DisposableEffect(Unit) { angelImmersive = true; onDispose { angelImmersive = false } }
    val effects = LocalEffects.current
    val line = lines.getOrNull(active)
    val text = line?.text.orEmpty()
    val words = Regex("\\S+").findAll(text).toList()
    val chorus = words.isNotEmpty() && isChorus(lines, active)
    var first = active
    while (first > 0 && isChorus(lines, first - 1) == chorus) first--
    val since = now - (lines.getOrNull(first)?.timeMs ?: 0L)
    val section = if (effects) (since / 800f).coerceIn(0f, 1f) else 1f
    val eased = 1f - (1f - section).pow(3)
    // Glitch only when passing between verse and chorus.
    val glitch = effects && active > 0 && first == active && since in 0L..350L
    val next = lines.getOrNull(active + 1)?.timeMs ?: line?.endMs ?: ((line?.timeMs ?: 0L) + 4000L)
    val span = ((next - (line?.timeMs ?: 0L)) * .7f).coerceIn(300f, 4000f)
    val leaving = if (effects) (1f - (next - now) / 200f).coerceIn(0f, 1f) else 0f
    val starts = words.map { word ->
        val l = line ?: return@map 0L
        val real = l.words.firstOrNull { word.range.first < it.endChar && word.range.last >= it.startChar }
        real?.startMs ?: (l.timeMs + (span * word.range.first / text.length).toLong())
    }
    // Without words, the chrysalis cracks little by little until the next line.
    val cracking = if (words.isNotEmpty()) 0f else {
        val from = line?.timeMs ?: 0L
        val to = lines.getOrNull(active + 1)?.timeMs ?: (from + 8000L)
        ((now - from).toFloat() / (to - from).coerceAtLeast(1L)).coerceIn(0f, 1f)
    }
    val energy = if (effects) AudioTap.energy else 0f
    val time = if (effects) now / 1000f else 0f
    // Time moving in jerks, as the theme asks.
    val jerk = floor(time * 6f) / 6f
    val font = MaterialTheme.typography.titleLarge.fontFamily
    BoxWithConstraints(Modifier.fillMaxSize().testTag("immersive_lyrics").clickable(onClick = onReveal)) {
        val wide = maxWidth
        Canvas(Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            drawRect(Void)
            drawRect(Brush.radialGradient(listOf(Silver.copy(alpha = .16f + energy * .14f), Color.Transparent),
                Offset(w / 2, h * .3f), w * .9f))
            if (chorus) {
                val heart = Offset(w / 2, h * .33f)
                // Both wings open from the body, then beat with the sound.
                val beat = 1f - .14f * abs(sin(time * 3.2f)) - .08f * energy
                val width = w * .5f
                val height = width * wing.height / wing.width
                for (side in 0..1) scale(if (side == 0) 1f else -1f, 1f, heart) {
                    scale((.08f + .92f * eased) * beat, .7f + .3f * eased, heart) {
                        piece(wing, heart.x - width, heart.y - height / 2, width)
                    }
                }
                // Broken chains swing on both sides.
                for (side in 0..1) {
                    val x = w * (if (side == 0) .07f else .93f)
                    rotate(sin(jerk * 2f + side * 2f) * 6f, Offset(x, 0f)) { chain(links, x, h * .2f, w * .07f) }
                }
                val random = Random(21)
                repeat(36) {
                    val angle = random.nextFloat() * 2f * PI.toFloat()
                    val speed = .3f + random.nextFloat()
                    val far = w * (.1f + eased * speed * .75f) + energy * w * .04f
                    val at = heart + Offset(cos(angle) * far, sin(angle) * far + jerk % 4f * speed * 8f)
                    val r = w * (.008f + random.nextFloat() * .022f)
                    val shard = Path().apply {
                        moveTo(at.x, at.y - r * 1.8f); lineTo(at.x + r, at.y + r); lineTo(at.x - r * .7f, at.y + r * .4f); close()
                    }
                    rotate(angle * 57f + jerk * 90f * speed, at) { drawPath(shard, Brush.linearGradient(Chrome, at - Offset(r, r), at + Offset(r, r))) }
                }
                // Shock wave of the birth.
                if (section < 1f) drawCircle(Color.White, w * eased, heart, alpha = 1f - section, style = Stroke(w * .012f))
            } else {
                val width = w * .42f
                val height = width * chrysalis.height / chrysalis.width
                val top = h * .11f - (1f - eased) * h * .5f
                val shake = if (cracking > .5f && sin(jerk * 17f) > .3f) w * .006f * cracking else 0f
                rotate(sin(jerk * 1.6f) * 2.5f, Offset(w / 2, 0f)) {
                    chain(links, w / 2 + shake, top + height * .035f, w * .08f)
                    piece(chrysalis, (w - width) / 2 + shake, top, width * (1f + energy * .02f))
                    // Cracks of light run down the shell.
                    val random = Random(5)
                    var at = Offset(w / 2 + shake, top + height * .2f)
                    repeat((cracking * 14).toInt()) {
                        val to = at + Offset((random.nextFloat() - .5f) * width * .3f, height * .048f)
                        drawLine(Color.White.copy(alpha = .35f), at, to, w * .022f, StrokeCap.Round)
                        drawLine(Color.White, at, to, w * .006f, StrokeCap.Round)
                        at = to
                    }
                }
            }
        }
        if (words.isNotEmpty()) {
            val longest = words.maxOf { it.value.length }
            val base = if (chorus) 46f else 30f
            val fitted = if (text.length <= 45) base else base * .75f
            val size = minOf(fitted, (wide.value - 80f) / (longest * .85f))
            val style = TextStyle(fontFamily = font, fontWeight = FontWeight.Black, fontSize = size.sp,
                lineHeight = (size * 1.25f).sp, textAlign = TextAlign.Center)
            FlowRow(Modifier.align(BiasAlignment(0f, if (chorus) .55f else .62f)).fillMaxWidth().padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.Center, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                words.forEachIndexed { i, word ->
                    val random = Random(active * 131 + i)
                    // Each word snaps in after its own irregular 100 to 400 ms, in three jerks.
                    val duration = 100f + random.nextInt(300)
                    val t = if (effects) ((now - starts[i]) / duration).coerceIn(0f, 1f) else 1f
                    val step = ceil(t * 3f) / 3f
                    val side = if (random.nextBoolean()) 1f else -1f
                    val shown = word.value.uppercase()
                    Box(Modifier.padding(horizontal = 4.dp).graphicsLayer {
                        alpha = if (t > 0f) 1f - leaving * .7f else 0f
                        translationX = (1f - step) * side * 120f
                        rotationZ = (1f - step) * side * 9f
                        scaleX = 1f + (1f - step) * if (chorus) .8f else .25f
                        scaleY = scaleX
                    }.drawWithContent {
                        // At the end of the line the word breaks into shifted slices.
                        if (leaving <= 0f) drawContent() else repeat(3) { slice ->
                            val shift = (if (slice % 2 == 0) side else -side) * leaving * 60f
                            translate(left = shift) {
                                clipRect(top = this@drawWithContent.size.height * slice / 3f,
                                    bottom = this@drawWithContent.size.height * (slice + 1) / 3f) { this@drawWithContent.drawContent() }
                            }
                        }
                    }.then(if (chorus) Modifier else Modifier.drawBehind {
                        // Riveted metal plate with cut corners.
                        val cut = 8.dp.toPx()
                        val w = this.size.width
                        val h = this.size.height
                        val plate = Path().apply {
                            moveTo(cut, 0f); lineTo(w - cut, 0f); lineTo(w, cut); lineTo(w, h - cut)
                            lineTo(w - cut, h); lineTo(cut, h); lineTo(0f, h - cut); lineTo(0f, cut); close()
                        }
                        drawPath(plate, Brush.linearGradient(listOf(Color(0xFF4A4A4A), Steel, Color(0xFF333333))))
                        drawPath(plate, Silver, style = Stroke(1.5.dp.toPx()))
                        for (x in listOf(cut, w - cut)) for (y in listOf(cut, h - cut)) drawCircle(Silver, 2.dp.toPx(), Offset(x, y))
                    }).padding(horizontal = 14.dp, vertical = 6.dp)) {
                        if (chorus) Text(shown, style = style.copy(color = Void, drawStyle = Stroke(14f, join = StrokeJoin.Miter)))
                        Text(shown, style = style.copy(brush = Brush.verticalGradient(Chrome)))
                    }
                }
            }
        }
        if (glitch) Canvas(Modifier.fillMaxSize()) {
            val random = Random((since / 70L).toInt())
            repeat(9) {
                val y = random.nextFloat() * size.height
                drawRect(if (it % 3 == 0) Silver else Steel, Offset((random.nextFloat() - .5f) * size.width * .4f, y),
                    Size(size.width, size.height * (.004f + random.nextFloat() * .03f)), alpha = .55f)
            }
        }
        Column(Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(top = 8.dp, start = 24.dp, end = 24.dp)
            .background(Void.copy(alpha = .85f), CutCornerShape(8.dp)).border(1.dp, Silver, CutCornerShape(8.dp))
            .padding(horizontal = 18.dp, vertical = 6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = Color.White, maxLines = 1,
                overflow = TextOverflow.Ellipsis, modifier = Modifier.testTag("immersive_title"))
            Text(artist, style = MaterialTheme.typography.bodySmall, color = Silver, maxLines = 1)
        }
    }
}
