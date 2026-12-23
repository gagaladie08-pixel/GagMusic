@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package com.gagmusic.app.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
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

/** True while the Bad Angel scene is shown, so the theme's floating overlay stays out of it. */
internal var angelImmersive by androidx.compose.runtime.mutableStateOf(false)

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
    val art = if (velvet) null else rememberAngelArt()
    androidx.compose.runtime.DisposableEffect(velvet) {
        angelImmersive = !velvet
        onDispose { angelImmersive = false }
    }
    Box(Modifier.fillMaxSize().testTag("immersive_lyrics").clickable(onClick = onReveal)) {
        Canvas(Modifier.fillMaxSize()) {
            if (velvet) velvetStage(chorus, section, time, energy) else angelStage(art!!, chorus, section, time, energy)
        }
        Column(Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(top = 8.dp).background(Color.Black.copy(alpha = if (velvet) .7f else 0f))
            .padding(horizontal = 14.dp, vertical = 6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(title, style = MaterialTheme.typography.titleMedium.copy(shadow = Shadow(Color.Black, Offset(0f, 2f), 12f)), color = Cream, maxLines = 1,
                modifier = Modifier.testTag("immersive_title"))
            Text(artist, style = MaterialTheme.typography.bodySmall, color = if (velvet) Gold else Red, maxLines = 1)
        }
        if (line == null || line.text.isBlank()) return@Box
        val words = Regex("\\S+").findAll(line.text).toList()
        val span = ((nextAt - line.timeMs) * .7f).coerceIn(300f, 4000f)
        val base = (if (words.size <= 5) (if (velvet) 50 else 66) else if (words.size <= 11) (if (velvet) 38 else 50) else (if (velvet) 29 else 38)) + if (chorus) 4 else 0
        FlowRow(Modifier.align(if (velvet) Alignment.Center else androidx.compose.ui.BiasAlignment(0f, 0f)).fillMaxWidth().padding(horizontal = 18.dp)
            .background(Brush.radialGradient(listOf(Color.Black.copy(alpha = if (velvet) 0f else .6f), Color.Transparent)))
            .padding(vertical = 40.dp).graphicsLayer {
            alpha = 1f - leaving * .6f
            translationY = leaving * (if (velvet) -90f else 120f)
        }, horizontalArrangement = Arrangement.Center) {
            words.forEachIndexed { index, word ->
                val real = line.words.firstOrNull { word.range.first < it.endChar && word.range.last >= it.startChar }
                val start = (real?.startMs ?: (line.timeMs + (span * word.range.first / line.text.length).toLong()))
                    .coerceIn(line.timeMs, line.timeMs + span.toLong())
                val shown = if (chorus) word.value.uppercase() else word.value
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
                    append(shown.take(lit))
                    withStyle(SpanStyle(color = color.copy(alpha = .15f), shadow = Shadow(Color.Transparent))) { append(shown.drop(lit)) }
                }
                val fit = if (velvet) 8 else 6
                val size = if (word.value.length > fit) base * fit / word.value.length.coerceAtMost(16) else base
                Text(text,
                    style = TextStyle(color = color, fontFamily = font, fontSize = size.sp, lineHeight = (size * 1.3f).sp,
                        textAlign = TextAlign.Center,
                        shadow = if (chorus || singing) Shadow(if (velvet) Color(0xFFFF8C00) else if (color == Red) Color.Black else Red, Offset(0f, 0f), 30f)
                            else Shadow(Color.Black, Offset(2f, 4f), 10f)),
                    modifier = Modifier.padding(horizontal = 5.dp).graphicsLayer {
                        val left = 1f - t
                        alpha = if (velvet) t else .3f + .7f * t
                        when {
                            velvet -> { translationY = left * 80f; rotationX = left * 70f }
                            chorus -> {
                                scaleX = 1f + sin(t * PI.toFloat()) * .25f + if (singing) energy * .1f else 0f
                                scaleY = scaleX
                                translationX = sin(time * 40f + index) * energy * 6f
                            }
                            else -> { scaleX = 1f + sin(t * PI.toFloat()) * .15f; scaleY = scaleX }
                        }
                    })
            }
        }
    }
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

