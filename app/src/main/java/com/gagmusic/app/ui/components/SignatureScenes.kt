@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package com.gagmusic.app.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.*
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.gagmusic.app.data.LyricLine
import com.gagmusic.app.playback.AudioTap
import com.gagmusic.app.ui.theme.LocalEffects
import kotlin.math.*
import kotlin.random.Random

private val Gold = Color(0xFFFFD700)
private val Cream = Color(0xFFFFF8DC)
private val Wine = Color(0xFF8B0000)
private val Red = Color(0xFFFF0044)

/** A line sung at least twice is treated as the chorus. */
private fun isChorus(lines: List<LyricLine>, index: Int): Boolean {
    val text = lines.getOrNull(index)?.text?.trim()?.lowercase().orEmpty()
    return text.length > 5 && lines.count { it.text.trim().lowercase() == text } > 1
}

/** Velvet Stage and Bad Angel: verses and chorus live in two different worlds. */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
@Composable
internal fun SignatureScene(velvet: Boolean, title: String, artist: String, lines: List<LyricLine>,
                            active: Int, now: Long, onReveal: () -> Unit) {
    val effects = LocalEffects.current
    val line = lines.getOrNull(active)
    val chorus = isChorus(lines, active)
    var first = active
    while (first > 0 && isChorus(lines, first - 1) == chorus) first--
    // 0 when the section starts, 1 once the curtain is open / the crack is complete.
    val section = if (effects) ((now - (lines.getOrNull(first)?.timeMs ?: 0L)) / 1100f).coerceIn(0f, 1f) else 1f
    val nextAt = lines.getOrNull(active + 1)?.timeMs ?: line?.endMs ?: ((line?.timeMs ?: 0L) + 4000L)
    val leaving = if (effects) (1f - (nextAt - now) / 250f).coerceIn(0f, 1f) else 0f
    val energy = if (effects) AudioTap.energy else 0f
    val time = if (effects) now / 1000f else 0f
    val font = MaterialTheme.typography.titleLarge.fontFamily
    Box(Modifier.fillMaxSize().testTag("immersive_lyrics").clickable(onClick = onReveal)) {
        Canvas(Modifier.fillMaxSize()) {
            if (velvet) velvetStage(chorus, section, time, energy) else angelStage(chorus, section, time, energy)
        }
        Column(Modifier.align(Alignment.TopCenter).padding(top = 24.dp).background(Color.Black.copy(alpha = .7f))
            .padding(horizontal = 14.dp, vertical = 6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = Cream, maxLines = 1,
                modifier = Modifier.testTag("immersive_title"))
            Text(artist, style = MaterialTheme.typography.bodySmall, color = if (velvet) Gold else Red, maxLines = 1)
        }
        if (line == null || line.text.isBlank()) return@Box
        val words = Regex("\\S+").findAll(line.text).toList()
        val span = ((nextAt - line.timeMs) * .7f).coerceIn(300f, 4000f)
        val base = (if (words.size <= 5) 50 else if (words.size <= 11) 38 else 29) + if (chorus) 4 else 0
        FlowRow(Modifier.align(Alignment.Center).fillMaxWidth().padding(horizontal = 24.dp).graphicsLayer {
            alpha = 1f - leaving
            translationY = leaving * (if (velvet) -90f else 120f)
        }, horizontalArrangement = Arrangement.Center) {
            words.forEachIndexed { index, word ->
                val real = line.words.firstOrNull { word.range.first < it.endChar && word.range.last >= it.startChar }
                val start = real?.startMs ?: (line.timeMs + (span * word.range.first / line.text.length).toLong())
                val end = real?.endMs ?: (start + (span * (word.value.length + 1) / line.text.length).toLong())
                val t = if (effects) ((now - start) / 280f).coerceIn(0f, 1f) else 1f
                val singing = now in start until end
                val color = when {
                    velvet -> if (chorus || singing) Gold else Cream
                    chorus -> if (index % 2 == 0) Red else Color.White
                    else -> Color.White
                }
                // Velvet chorus: the marquee lights the word letter by letter.
                val lit = if (velvet && chorus && effects) (((now - start) / 60).toInt()).coerceIn(0, word.value.length) else word.value.length
                val text = buildAnnotatedString {
                    append(word.value.take(lit))
                    withStyle(SpanStyle(color = color.copy(alpha = .15f), shadow = Shadow(Color.Transparent))) { append(word.value.drop(lit)) }
                }
                val size = if (word.value.length > 8) base * 8 / word.value.length.coerceAtMost(18) else base
                Text(if (chorus) text.toUpperCase() else text,
                    style = TextStyle(color = color, fontFamily = font, fontSize = size.sp, lineHeight = (size * 1.3f).sp,
                        textAlign = TextAlign.Center,
                        shadow = if (chorus || singing) Shadow(if (velvet) Color(0xFFFF8C00) else if (color == Red) Color.Black else Red, Offset(0f, 0f), 30f)
                            else Shadow(Color.Black, Offset(2f, 4f), 10f)),
                    modifier = Modifier.padding(horizontal = 5.dp).graphicsLayer {
                        val left = 1f - t
                        alpha = t
                        when {
                            velvet -> { translationY = left * 80f; rotationX = left * 70f }
                            chorus -> {
                                scaleX = 1f + left * 2f + if (singing) energy * .12f else 0f
                                scaleY = scaleX
                                translationX = sin(time * 40f + index) * energy * 6f
                            }
                            else -> { translationY = -left * 130f; rotationZ = left * if (index % 2 == 0) 25f else -25f }
                        }
                    })
            }
        }
    }
}

private fun AnnotatedString.toUpperCase() = buildAnnotatedString {
    append(this@toUpperCase.text.uppercase().take(this@toUpperCase.length))
    this@toUpperCase.spanStyles.forEach { addStyle(it.item, it.start, it.end) }
}

private fun DrawScope.velvetStage(chorus: Boolean, section: Float, time: Float, energy: Float) {
    val w = size.width
    val h = size.height
    // Follow-spot: the house goes dark, one beam sweeps slowly over the lyrics.
    val spot = Offset(w * (.5f + .25f * sin(time * .8f)), h * .5f)
    drawRect(Brush.radialGradient(listOf(Color.Transparent, Color.Black.copy(alpha = if (chorus) .55f else .8f)), spot, w * (.75f + energy * .2f)))
    val beam = Path().apply { moveTo(w * .5f - 30f, 0f); lineTo(spot.x - w * .3f, spot.y); lineTo(spot.x + w * .3f, spot.y); lineTo(w * .5f + 30f, 0f); close() }
    drawPath(beam, Brush.verticalGradient(listOf(Gold.copy(alpha = .3f), Color.Transparent), endY = spot.y))
    if (chorus) {
        // Marquee bulbs chasing around the lyrics.
        val box = androidx.compose.ui.geometry.Rect(w * .03f, h * .3f, w * .97f, h * .7f)
        drawRect(Color(0xCC1A0010), box.topLeft, box.size)
        drawRect(Gold, box.topLeft, box.size, style = Stroke(3.dp.toPx()))
        val step = (time * 8f).toInt()
        fun bulb(i: Int, p: Offset) {
            val on = (i + step) % 3 == 0
            if (on) drawCircle(Gold.copy(alpha = .3f), 12.dp.toPx(), p)
            drawCircle(if (on) Cream else Color(0xFF7A5C00), 4.dp.toPx(), p)
        }
        for (i in 0..12) { val x = box.left + box.width * i / 12; bulb(i, Offset(x, box.top)); bulb(12 - i, Offset(x, box.bottom)) }
        for (i in 1..9) { val y = box.top + box.height * i / 10; bulb(i + 12, Offset(box.right, y)); bulb(12 - i, Offset(box.left, y)) }
        // Two feather fans opening at the foot of the stage.
        listOf(Offset(0f, h), Offset(w, h)).forEachIndexed { side, pivot ->
            for (i in 0..6) {
                val angle = (if (side == 0) 0f else -90f) + i * 15f * section + sin(time * 2f + i) * 3f
                rotate(angle, pivot) {
                    drawOval(Brush.verticalGradient(listOf(Cream, Wine), pivot.y - w * .5f, pivot.y),
                        Offset(pivot.x - 22f, pivot.y - w * .5f), Size(44f, w * .42f), alpha = .85f)
                }
            }
        }
        val random = Random(3)
        repeat(24) {
            val p = Offset(random.nextFloat() * w, random.nextFloat() * h)
            val r = 14f * max(0f, sin(time * 4f + it))
            drawLine(Red, p - Offset(r, 0f), p + Offset(r, 0f), 3f)
            drawLine(Red, p - Offset(0f, r), p + Offset(0f, r), 3f)
        }
    }
    // Curtains: closed at each change of section, then they part and stay as drapes.
    val drape = w * (.5f - .42f * (1f - (1f - section).pow(3)))
    val folds = 5
    for (side in 0..1) for (i in 0 until folds) {
        val fold = drape / folds
        val x = if (side == 0) i * fold else w - drape + i * fold
        drawRect(Brush.horizontalGradient(listOf(Color(0xFF2A0006), Color(0xFFA30F22), Color(0xFF2A0006)), x, x + fold), Offset(x, 0f), Size(fold + 1f, h))
    }
    for (i in 0..5) drawCircle(Color(0xFF5E0712), w / 10f, Offset(w * i / 5f, 0f))
    for (i in 0..5) drawArc(Gold, 0f, 180f, false, Offset(w * i / 5f - w / 10f, -w / 10f), Size(w / 5f, w / 5f), style = Stroke(2.dp.toPx()))
}

private fun DrawScope.angelStage(chorus: Boolean, section: Float, time: Float, energy: Float) {
    val w = size.width
    val h = size.height
    if (!chorus) {
        // Heaven side: soft shade, a breathing halo above the words.
        drawRect(Brush.verticalGradient(listOf(Color.White.copy(alpha = .22f), Color.Black.copy(alpha = .55f), Color.Black.copy(alpha = .75f))))
        val ring = Size(w * .46f, w * .12f)
        val at = Offset((w - ring.width) / 2, h * .24f + sin(time * 1.5f) * 12f)
        drawOval(Color.White.copy(alpha = .25f), at, ring, style = Stroke(18.dp.toPx() * (1f + energy)))
        drawOval(Color.White, at, ring, style = Stroke(3.dp.toPx()))
    } else {
        drawRect(Color.Black.copy(alpha = .6f))
        drawRect(Brush.radialGradient(listOf(Red.copy(alpha = .35f + energy * .3f), Color.Transparent), center, w * .9f))
        // Shadow horns rise behind the lyrics.
        for (side in listOf(-1f, 1f)) {
            val x = w / 2 + side * w * .2f
            val y = h * .36f + (1f - section) * h * .2f
            val horn = Path().apply {
                moveTo(x, y)
                cubicTo(x + side * w * .25f, y - h * .02f, x + side * w * .27f, y - h * .11f, x + side * w * .17f, y - h * .18f)
                cubicTo(x + side * w * .17f, y - h * .09f, x + side * w * .08f, y - h * .05f, x - side * w * .06f, y - h * .04f)
                close()
            }
            drawPath(horn, Color.Black.copy(alpha = section))
            drawPath(horn, Red.copy(alpha = section), style = Stroke(3.dp.toPx()))
        }
    }
    // Feathers: white in the verses, black edged with red in the chorus.
    val random = Random(11)
    repeat(20) {
        val speed = .04f + random.nextFloat() * .06f
        val y = ((random.nextFloat() + time * speed) % 1f) * (h + 160f) - 80f
        val x = random.nextFloat() * w + sin(time + it) * 40f
        val length = 50f + random.nextFloat() * 70f
        rotate(sin(time * 1.3f + it) * 45f, Offset(x, y)) {
            val at = Offset(x - length * .14f, y - length / 2)
            drawOval(if (chorus) Color.Black else Color.White.copy(alpha = .75f), at, Size(length * .28f, length))
            if (chorus) drawOval(Red, at, Size(length * .28f, length), style = Stroke(2f))
            drawLine(if (chorus) Red else Color.Gray, Offset(x, y - length / 2), Offset(x, y + length * .65f), 2f)
        }
    }
    // The screen cracks open when the world flips.
    if (section < 1f) {
        val crack = Path().apply {
            moveTo(w * .55f, 0f)
            for (i in 1..10) if (i <= section * 14) lineTo(w * (.5f + if (i % 2 == 0) .12f else -.1f), h * i / 10f)
        }
        drawRect((if (chorus) Red else Color.White).copy(alpha = (1f - section * 2f).coerceAtLeast(0f) * .7f))
        drawPath(crack, if (chorus) Red else Color.White, alpha = 1f - section, style = Stroke(10f))
    }
}
