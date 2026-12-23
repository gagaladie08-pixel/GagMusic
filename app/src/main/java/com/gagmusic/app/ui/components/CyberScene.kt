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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.gagmusic.app.data.LyricLine
import com.gagmusic.app.playback.AudioTap
import com.gagmusic.app.ui.theme.LocalEffects
import kotlin.math.*
import kotlin.random.Random

// Cyber Nova palette (conception fiche 21).
private val Pink = Color(0xFFFF006E)
private val Blue = Color(0xFF00B4FF)
private val Purple = Color(0xFFBD00FF)
private val Night = Color(0xFF050510)
private val Panel = Color(0xFF0D0D2B)
private val Frost = Color(0xFFF0F0FF)
private val Cyan = Color(0xFF00FFF0)

private const val GLYPHS = "01<>/#%&*+=?"

/**
 * A word being decoded: the first letters are already clear, the others are still machine noise.
 * Punctuation is never scrambled, and the length never changes.
 */
internal fun decodeWord(word: String, progress: Float, seed: Int): String {
    if (progress >= 1f) return word
    val clear = (word.length * progress.coerceAtLeast(0f)).toInt()
    val random = Random(seed)
    return buildString {
        word.forEachIndexed { i, c ->
            append(if (i < clear || !c.isLetterOrDigit()) c else GLYPHS[random.nextInt(GLYPHS.length)])
        }
    }
}

/** Cyber Nova, "Protocole Nova": verses are decoded in a viewfinder, the chorus overloads the system. */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
@Composable
internal fun CyberScene(title: String, artist: String, lines: List<LyricLine>, active: Int, now: Long, onReveal: () -> Unit) {
    DisposableEffect(Unit) { angelImmersive = true; onDispose { angelImmersive = false } }
    val effects = LocalEffects.current
    val line = lines.getOrNull(active)
    val chorus = isChorus(lines, active)
    var first = active
    while (first > 0 && isChorus(lines, first - 1) == chorus) first--
    val section = if (effects) ((now - (lines.getOrNull(first)?.timeMs ?: 0L)) / 900f).coerceIn(0f, 1f) else 1f
    val eased = 1f - (1f - section).pow(3)
    // Short glitch, only when passing between verse and chorus.
    val glitch = if (effects && line != null && active > 0 && first == active) ((now - line.timeMs) / 280f).coerceIn(0f, 1f) else 1f
    val energy = if (effects) AudioTap.energy else 0f
    val time = if (effects) now / 1000f else 0f
    val font = MaterialTheme.typography.titleLarge.fontFamily

    val text = line?.text.orEmpty()
    val words = Regex("\\S+").findAll(text).toList()
    val nextAt = lines.getOrNull(active + 1)?.timeMs ?: line?.endMs ?: ((line?.timeMs ?: 0L) + 4000L)
    val span = ((nextAt - (line?.timeMs ?: 0L)) * .7f).coerceIn(300f, 4000f)
    val starts = words.map { word ->
        val l = line ?: return@map 0L
        val real = l.words.firstOrNull { word.range.first < it.endChar && word.range.last >= it.startChar }
        (real?.startMs ?: (l.timeMs + (span * word.range.first / text.length).toLong())).coerceIn(l.timeMs, l.timeMs + span.toLong())
    }
    // The line is sliced away during its last 220 ms.
    val leaving = if (effects && line != null) (1f - (nextAt - now) / 220f).coerceIn(0f, 1f) else 0f

    BoxWithConstraints(Modifier.fillMaxSize().testTag("immersive_lyrics").clickable(onClick = onReveal)) {
        val screen = maxWidth.value
        Canvas(Modifier.fillMaxSize()) {
            sky(time, chorus, energy)
            city(time, chorus, energy)
            grid(time, chorus)
            if (chorus) {
                dataRain(time, eased)
                rings(time, energy, eased, Offset(size.width / 2, size.height * .5f))
            } else if (text.isBlank()) {
                // Instrumental: the core waits, breathing with the real sound only.
                rings(time, energy, .6f, Offset(size.width / 2, size.height * .5f))
            }
            scanlines(time)
        }
        if (text.isNotBlank()) {
            val longest = words.maxOfOrNull { it.value.length } ?: 1
            val base = when { text.length <= 20 -> 38f; text.length <= 40 -> 31f; text.length <= 70 -> 25f; else -> 20f } + if (chorus) 4f else 0f
            // Orbitron is wide: the longest word must fit, whatever the system font size.
            val points = minOf(base, (screen - 76f) / (longest * .9f) / LocalDensity.current.fontScale)
            val style = TextStyle(fontFamily = font, fontWeight = FontWeight.Black, fontSize = points.sp,
                lineHeight = (points * 1.45f).sp, textAlign = TextAlign.Center)
            val shown = starts.count { now >= it }
            val progress = if (!effects || words.isEmpty()) 1f else shown.toFloat() / words.size
            Column(Modifier.align(BiasAlignment(0f, .05f)).fillMaxWidth().padding(horizontal = 18.dp)
                .drawBehind { if (!chorus) viewfinder(progress) }
                .background(Brush.radialGradient(listOf(Night.copy(alpha = .8f), Color.Transparent)))
                .padding(horizontal = 16.dp, vertical = 22.dp),
                horizontalAlignment = Alignment.CenterHorizontally) {
                Text(if (chorus) "// SURCHARGE //" else "// DÉCODAGE //",
                    style = TextStyle(fontFamily = font, fontSize = 10.sp, letterSpacing = 3.sp, color = if (chorus) Pink else Cyan))
                Spacer(Modifier.height(14.dp))
                FlowRow(Modifier.fillMaxWidth().drawWithContent {
                    if (leaving <= 0f) drawContent() else {
                        val slices = 8
                        val tall = size.height / slices
                        repeat(slices) { i ->
                            val side = if (i % 2 == 0) 1f else -1f
                            clipRect(left = -size.width, top = i * tall, right = size.width * 2, bottom = (i + 1) * tall) {
                                translate(left = side * leaving * leaving * size.width) { this@drawWithContent.drawContent() }
                            }
                        }
                    }
                }, horizontalArrangement = Arrangement.Center) {
                    words.forEachIndexed { i, word ->
                        val t = if (effects) ((now - starts[i]) / 260f).coerceIn(0f, 1f) else 1f
                        val value = if (chorus) word.value.uppercase() else word.value
                        val singing = effects && t > 0f && i == shown - 1
                        Box(Modifier.padding(horizontal = 6.dp).graphicsLayer {
                            alpha = if (t > 0f) 1f else .12f
                            if (chorus) {
                                scaleX = 1f + (1f - t) * .6f + if (singing) energy * .08f else 0f
                                scaleY = scaleX
                            }
                        }) {
                            if (chorus) {
                                // Split hologram: fuchsia and cyan ghosts drift apart with the sound.
                                val split = if (effects) 2f + energy * 5f + (1f - t) * 14f else 2f
                                Text(value, style = style.copy(color = Pink.copy(alpha = .85f)), maxLines = 1, softWrap = false,
                                    modifier = Modifier.graphicsLayer { translationX = -split * density })
                                Text(value, style = style.copy(color = Cyan.copy(alpha = .85f)), maxLines = 1, softWrap = false,
                                    modifier = Modifier.graphicsLayer { translationX = split * density })
                                Text(value, style = style.copy(color = Frost, shadow = Shadow(Purple, Offset.Zero, 24f)), maxLines = 1, softWrap = false)
                            } else {
                                // The invisible final word keeps the line still while the glyphs change.
                                Text(value, style = style.copy(color = Color.Transparent), maxLines = 1, softWrap = false)
                                Text(decodeWord(value, t, i * 97 + (now / 60).toInt()),
                                    style = style.copy(color = if (t < 1f || singing) Cyan else Frost,
                                        shadow = Shadow(if (singing) Cyan else Blue, Offset.Zero, if (singing) 26f else 10f)),
                                    maxLines = 1, softWrap = false, overflow = TextOverflow.Visible,
                                    modifier = Modifier.matchParentSize())
                            }
                        }
                    }
                }
            }
        }
        if (glitch < 1f) Canvas(Modifier.fillMaxSize()) { glitchBands(glitch) }
        val hud = CutCornerShape(topStart = 16.dp, bottomEnd = 16.dp)
        Column(Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(top = 8.dp, start = 24.dp, end = 24.dp)
            .background(Panel.copy(alpha = .9f), hud).border(1.5.dp, Brush.horizontalGradient(listOf(Cyan, Pink)), hud)
            .padding(horizontal = 22.dp, vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = Frost, maxLines = 1,
                overflow = TextOverflow.Ellipsis, modifier = Modifier.testTag("immersive_title"))
            Text(artist, style = MaterialTheme.typography.bodySmall, color = Cyan, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

private fun DrawScope.sky(time: Float, chorus: Boolean, energy: Float) {
    val w = size.width
    val h = size.height
    drawRect(Brush.verticalGradient(listOf(Night, Panel, if (chorus) Color(0xFF3A0840) else Color(0xFF07224A), Night)))
    val glow = Offset(w / 2, h * .7f)
    drawCircle(Brush.radialGradient(listOf((if (chorus) Pink else Blue).copy(alpha = .3f + energy * .25f), Color.Transparent), glow, w * .8f), w * .8f, glow)
    val random = Random(21)
    repeat(45) {
        val at = Offset(random.nextFloat() * w, random.nextFloat() * h * .55f)
        drawCircle(Frost, w * .003f, at, alpha = .2f + .4f * abs(sin(time * 1.5f + it)))
    }
}

/** A virtual skyline standing on the horizon; a few windows blink. */
private fun DrawScope.city(time: Float, chorus: Boolean, energy: Float) {
    val w = size.width
    val horizon = size.height * .72f
    val random = Random(7)
    var x = 0f
    while (x < w) {
        val width = w * (.07f + random.nextFloat() * .08f)
        val height = size.height * (.04f + random.nextFloat() * .13f) * (1f + energy * .06f)
        drawRect(Night, Offset(x, horizon - height), Size(width, height))
        drawLine(if (chorus) Pink else Cyan, Offset(x, horizon - height), Offset(x + width, horizon - height), 2f, alpha = .7f)
        val window = width / 7f
        for (column in 0..2) for (row in 0..5) {
            val y = horizon - height + window * (1f + row * 2f)
            val lit = random.nextFloat()
            if (lit < .3f && y < horizon - window) drawRect(if (lit < .1f) Pink else Blue,
                Offset(x + window * (1f + column * 2f), y), Size(window, window * .7f),
                alpha = .3f + .5f * abs(sin(time * .7f + lit * 40f)))
        }
        x += width + w * .008f
    }
}

/** Perspective floor scrolling towards the viewer, twice as fast during the chorus. */
private fun DrawScope.grid(time: Float, chorus: Boolean) {
    val w = size.width
    val h = size.height
    val horizon = h * .72f
    val color = if (chorus) Pink else Cyan
    drawRect(Night, Offset(0f, horizon), Size(w, h - horizon))
    drawLine(color, Offset(0f, horizon), Offset(w, horizon), 3f)
    for (i in -8..8) drawLine(color.copy(alpha = .35f), Offset(w / 2 + i * w * .04f, horizon), Offset(w / 2 + i * w * .3f, h), 2f)
    val speed = if (chorus) .5f else .25f
    repeat(10) {
        val p = (it / 10f + time * speed) % 1f
        val y = horizon + (h - horizon) * p * p
        drawLine(color, Offset(0f, y), Offset(w, y), 2f, alpha = .1f + .5f * p)
    }
}

private fun DrawScope.dataRain(time: Float, strength: Float) {
    val w = size.width
    val h = size.height
    val random = Random(33)
    repeat(26) {
        val x = random.nextFloat() * w
        val length = h * (.04f + random.nextFloat() * .1f)
        val y = ((random.nextFloat() + time * (.12f + random.nextFloat() * .2f)) % 1f) * (h + length) - length
        val color = if (it % 3 == 0) Pink else Cyan
        drawLine(Brush.verticalGradient(listOf(Color.Transparent, color), y, y + length),
            Offset(x, y), Offset(x, y + length), 3f, alpha = .55f * strength)
    }
}

/** Holographic HUD rings turning in opposite directions; their size follows the sound. */
private fun DrawScope.rings(time: Float, energy: Float, strength: Float, center: Offset) {
    val colors = listOf(Cyan, Pink, Purple)
    colors.forEachIndexed { i, color ->
        val radius = size.width * (.3f + .11f * i) * (.7f + .3f * strength) * (1f + energy * .12f)
        val turn = time * (30f + 14f * i) * if (i % 2 == 0) 1f else -1f
        repeat(3) { part ->
            drawArc(color, turn + part * 120f, 70f - 12f * i, false, center - Offset(radius, radius), Size(radius * 2, radius * 2),
                alpha = .6f * strength, style = Stroke((5f - i) * density))
        }
    }
}

/** Fixed scanlines plus one slow scanning beam. */
private fun DrawScope.scanlines(time: Float) {
    val step = 4.dp.toPx()
    var y = 0f
    while (y < size.height) {
        drawLine(Color.Black, Offset(0f, y), Offset(size.width, y), 1.dp.toPx(), alpha = .22f)
        y += step
    }
    if (time > 0f) {
        val tall = size.height * .12f
        val top = ((time / 4f) % 1f) * (size.height + tall) - tall
        drawRect(Brush.verticalGradient(listOf(Color.Transparent, Cyan.copy(alpha = .1f)), top, top + tall), Offset(0f, top), Size(size.width, tall))
    }
}

/** Four corner brackets around the verse, and the decoding progress underneath. */
private fun DrawScope.viewfinder(progress: Float) {
    val arm = 26.dp.toPx()
    val stroke = 2.5.dp.toPx()
    for (x in listOf(0f, size.width)) for (y in listOf(0f, size.height)) {
        val dx = if (x == 0f) arm else -arm
        val dy = if (y == 0f) arm else -arm
        drawLine(Cyan, Offset(x, y), Offset(x + dx, y), stroke)
        drawLine(Cyan, Offset(x, y), Offset(x, y + dy), stroke)
    }
    val width = size.width * .5f
    val at = Offset((size.width - width) / 2, size.height - stroke)
    drawRect(Cyan.copy(alpha = .2f), at, Size(width, stroke))
    drawRect(Pink, at, Size(width * progress, stroke))
}

/** Thin coloured bands, never a full-screen flash. */
private fun DrawScope.glitchBands(progress: Float) {
    val random = Random((progress * 4).toInt() + 5)
    repeat(9) {
        val y = random.nextFloat() * size.height
        val tall = size.height * (.004f + random.nextFloat() * .025f)
        val shift = (random.nextFloat() - .5f) * size.width * .5f
        drawRect(if (it % 2 == 0) Cyan else Pink, Offset(shift, y), Size(size.width, tall), alpha = .6f * (1f - progress))
    }
}
