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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.gagmusic.app.data.LyricLine
import com.gagmusic.app.playback.AudioTap
import com.gagmusic.app.ui.theme.LocalEffects
import kotlin.math.*
import kotlin.random.Random

private val Ink = Color(0xFF12071C)
private val TransBlue = Color(0xFF5BCEFA)
private val TransPink = Color(0xFFF5A9B8)

private fun flagOf(vararg hex: Long) = hex.map { Color(0xFF000000 or it) }

private val Rainbow = flagOf(0xE40303, 0xFF8C00, 0xFFED00, 0x008026, 0x004DFF, 0x750787)
private val Lesbian = flagOf(0xD52D00, 0xFF9A56, 0xFFFFFF, 0xD362A4, 0xA30262)
private val Gay = flagOf(0x078D70, 0x98E8C1, 0xFFFFFF, 0x7BADE2, 0x3D1A78)
private val Bi = flagOf(0xD60270, 0xD60270, 0x9B4F96, 0x0038A8, 0x0038A8)
private val Trans = flagOf(0x5BCEFA, 0xF5A9B8, 0xFFFFFF, 0xF5A9B8, 0x5BCEFA)
private val Queer = flagOf(0xB57EDC, 0xFFFFFF, 0x4A8123)
private val Pan = flagOf(0xFF218C, 0xFFD800, 0x21B1FF)
private val NonBinary = flagOf(0xFCF434, 0xFFFFFF, 0x9C59D1, 0x2C2C2C)
private val Ace = flagOf(0x000000, 0xA3A3A3, 0xFFFFFF, 0x800080)

/** A flag, with the Progress chevron when [chevron] is set. */
private class Pride(val stripes: List<Color>, val chevron: Boolean = false)

/** The letter each flag raised by the crowd stands for, from left to right. */
internal val prideLetters = listOf("L", "G", "B", "T", "Q", "+")
private val letterFlags = listOf(Pride(Lesbian), Pride(Gay), Pride(Bi), Pride(Trans), Pride(Queer), Pride(Rainbow, chevron = true))
private val garlandFlags = listOf(Pride(Rainbow), Pride(Trans), Pride(Bi), Pride(Pan), Pride(Lesbian),
    Pride(NonBinary), Pride(Ace), Pride(Gay), Pride(Rainbow, chevron = true))
// Text colours taken from the flags, bright enough to stay readable on the night floor.
private val wordColors = listOf(
    flagOf(0xFF5A5A, 0xFF9A2E, 0xFFED00, 0x3BE06B, 0x5C8CFF, 0xC46BE0), flagOf(0x5BCEFA, 0xF5A9B8, 0xFFFFFF),
    flagOf(0xFF4DA6, 0xC07BC8, 0x6C8CFF), flagOf(0xFF4DA8, 0xFFD800, 0x21B1FF), flagOf(0xFF7A4D, 0xFFFFFF, 0xE884C0))

/** Survivor, "Fières et fiers": the ball in the verses, the pride march in the chorus. */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
@Composable
internal fun SurvivorScene(title: String, artist: String, lines: List<LyricLine>, active: Int, now: Long, onReveal: () -> Unit) {
    DisposableEffect(Unit) { angelImmersive = true; onDispose { angelImmersive = false } }
    val effects = LocalEffects.current
    val line = lines.getOrNull(active)
    val chorus = isChorus(lines, active)
    var first = active
    while (first > 0 && isChorus(lines, first - 1) == chorus) first--
    // The rainbow ribbon opens the new world, from bottom to top.
    val ribbon = if (effects && line != null && first > 0) ((now - lines[first].timeMs) / 700f).coerceIn(0f, 1f) else 1f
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
    // During its last 300 ms the line flies away as little hearts.
    val leaving = if (effects && line != null) (1f - (nextAt - now) / 300f).coerceIn(0f, 1f) else 0f
    // The judges show their "10" on the last line of each chorus.
    val lastOfChorus = chorus && !isChorus(lines, active + 1)
    val paddles = if (!lastOfChorus || line == null) 0f else if (effects) ((now - line.timeMs) / 500f).coerceIn(0f, 1f) else 1f

    BoxWithConstraints(Modifier.fillMaxSize().testTag("immersive_lyrics").clickable(onClick = onReveal)) {
        val screen = maxWidth.value
        Canvas(Modifier.fillMaxSize()) {
            if (chorus) march(time, energy, paddles) else ball(time, energy)
            if (ribbon < 1f) {
                val band = size.height * .12f
                val top = size.height - ribbon * (size.height + band)
                // Above the ribbon the previous world is still there.
                clipRect(bottom = top + band / 2) { if (chorus) ball(time, energy) else march(time, energy, 0f) }
                val stripe = band / Rainbow.size
                Rainbow.forEachIndexed { i, color -> drawRect(color, Offset(0f, top + i * stripe), Size(size.width, stripe + 1f)) }
            }
        }
        if (text.isNotBlank()) {
            val longest = words.maxOfOrNull { it.value.length } ?: 1
            val base = when { text.length <= 20 -> 42f; text.length <= 40 -> 34f; text.length <= 70 -> 27f; else -> 21f } + if (chorus) 6f else 0f
            val points = minOf(base, (screen - 60f) / (longest * .72f) / LocalDensity.current.fontScale)
            val style = TextStyle(fontFamily = font, fontSize = points.sp, lineHeight = (points * 1.4f).sp, textAlign = TextAlign.Center)
            val shownCount = starts.count { now >= it }
            FlowRow(Modifier.align(BiasAlignment(0f, if (chorus) -.14f else .02f)).fillMaxWidth().padding(horizontal = 18.dp)
                .background(Brush.radialGradient(listOf(Ink.copy(alpha = .7f), Color.Transparent))).padding(vertical = 26.dp),
                horizontalArrangement = Arrangement.Center) {
                words.forEachIndexed { i, word ->
                    val t = if (effects) ((now - starts[i]) / 300f).coerceIn(0f, 1f) else 1f
                    val value = if (chorus) word.value.uppercase() else word.value
                    val singing = effects && t > 0f && i == shownCount - 1
                    Box(Modifier.padding(horizontal = 6.dp).drawBehind { if (leaving > 0f) hearts(leaving, i) }) {
                        Box(Modifier.graphicsLayer {
                            alpha = (if (t > 0f) t else 0f) * (1f - leaving)
                            val pop = 1f + sin(t * PI.toFloat()) * .2f + if (singing && chorus) energy * .08f else 0f
                            scaleX = pop
                            scaleY = pop
                            translationY = (1f - t) * 30f - leaving * 60f
                        }) {
                            Text(value, style = style.copy(color = Ink, drawStyle = Stroke(10f, join = StrokeJoin.Round)),
                                maxLines = 1, softWrap = false)
                            val fill = when {
                                chorus -> style.copy(brush = Brush.verticalGradient(listOf(TransPink, Color.White, TransBlue)))
                                singing -> style.copy(brush = Brush.horizontalGradient(wordColors[i % wordColors.size]))
                                else -> style.copy(color = Color.White)
                            }
                            Text(value, style = fill, maxLines = 1, softWrap = false)
                        }
                    }
                }
            }
        }
        val card = RoundedCornerShape(16.dp)
        Column(Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(top = 8.dp, start = 24.dp, end = 24.dp)
            .background(Ink.copy(alpha = .88f), card).border(2.dp, Brush.horizontalGradient(Rainbow), card)
            .padding(horizontal = 22.dp, vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = Color.White, maxLines = 1,
                overflow = TextOverflow.Ellipsis, modifier = Modifier.testTag("immersive_title"))
            Text(artist, style = MaterialTheme.typography.bodySmall, color = TransPink, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** The verse world: a warm ballroom under flag garlands, one spotlight and a mirror floor. */
private fun DrawScope.ball(time: Float, energy: Float) {
    val w = size.width
    val h = size.height
    val floor = h * .7f
    drawRect(Brush.verticalGradient(listOf(Color(0xFF160826), Color(0xFF3B1240), Color(0xFF5A1C4A)), 0f, floor))
    // Aurora veil in the trans colours.
    listOf(TransPink, TransBlue, Color(0xFF9B4F96)).forEachIndexed { i, color ->
        val center = Offset(w * (.2f + .3f * i) + sin(time * .4f + i * 2f) * w * .12f, h * (.3f + .05f * i))
        drawCircle(Brush.radialGradient(listOf(color.copy(alpha = .22f), Color.Transparent), center, w * .6f), w * .6f, center)
    }
    // Arched windows of the ballroom.
    for (i in 0..2) {
        val at = Offset(w * (.07f + i * .33f), h * .36f)
        val arch = Size(w * .2f, floor - at.y)
        drawRoundRect(Color(0xFF12061F), at, arch, CornerRadius(arch.width / 2), alpha = .65f)
        drawRoundRect(Color(0xFFFFD9A0), at, arch, CornerRadius(arch.width / 2), alpha = .3f, style = Stroke(2f * density))
    }
    // Spotlight.
    val sway = sin(time * .5f) * w * .06f
    val beam = Path().apply {
        moveTo(w * .46f, 0f); lineTo(w * .54f, 0f); lineTo(w * .92f + sway, floor); lineTo(w * .08f + sway, floor); close()
    }
    drawPath(beam, Brush.verticalGradient(listOf(Color.White.copy(alpha = .2f), Color.White.copy(alpha = .03f)), 0f, floor))
    // Mirror floor.
    drawRect(Brush.verticalGradient(listOf(Color(0xFF2A0E33), Color(0xFF07030D)), floor, h), Offset(0f, floor), Size(w, h - floor))
    drawOval(Color.White, Offset(w * .1f + sway, floor - h * .02f), Size(w * .8f, h * .045f), alpha = .13f + energy * .1f)
    Rainbow.forEachIndexed { i, color ->
        val x = w * (.1f + i * .16f) + sin(time + i) * w * .02f
        drawRect(Brush.verticalGradient(listOf(color.copy(alpha = .35f + energy * .2f), Color.Transparent), floor, h),
            Offset(x - w * .02f, floor), Size(w * .04f, h - floor))
    }
    garland(time, h * .15f, 0)
    garland(time, h * .225f, 4)
    // A few sparks floating in the light.
    val random = Random(12)
    repeat(30) {
        val at = Offset(random.nextFloat() * w, ((random.nextFloat() - time * .02f).mod(1f)) * floor)
        drawCircle(Color(0xFFFFE9C4), w * .004f, at, alpha = .2f + .5f * abs(sin(time * 2f + it)))
    }
}

/** A sagging string of small flags and fairy lights. */
private fun DrawScope.garland(time: Float, y: Float, offset: Int) {
    val w = size.width
    val sag = size.height * .03f
    fun at(p: Float) = Offset(p * w, y + sin(p * PI.toFloat()) * sag)
    var last = at(0f)
    for (i in 1..20) {
        val point = at(i / 20f)
        drawLine(Color(0xFFD9B98C), last, point, 1.5f * density, alpha = .6f)
        last = point
    }
    repeat(6) {
        val p = (it + .5f) / 6f
        val small = Size(w * .11f, w * .075f)
        val top = at(p) - Offset(small.width / 2, 0f)
        rotate(sin(time * 1.3f + it + offset) * 5f, at(p)) { flag(garlandFlags[(it + offset) % garlandFlags.size], top, small, time, it.toFloat(), small.height * .05f) }
    }
    repeat(13) {
        val lamp = at(it / 12f)
        val glow = .5f + .5f * sin(time * 2.5f + it * 1.7f + offset)
        drawCircle(Color(0xFFFFE9A8), w * .016f, lamp, alpha = .2f * glow)
        drawCircle(Color(0xFFFFF6D5), w * .006f, lamp, alpha = .5f + .5f * glow)
    }
}

/** The chorus world: the march, a huge rainbow flag, the LGBTQ+ flags, hearts and confetti. */
private fun DrawScope.march(time: Float, energy: Float, paddles: Float) {
    val w = size.width
    val h = size.height
    drawRect(Brush.verticalGradient(listOf(Color(0xFF2E1A6E), Color(0xFF9B3C8F), Color(0xFFFF8A7A), Color(0xFF3A1240))))
    // Sun rays behind the march.
    val sun = Offset(w / 2, h * .7f)
    repeat(12) {
        val angle = it * PI.toFloat() / 6f + time * .1f
        val ray = Path().apply {
            moveTo(sun.x, sun.y)
            lineTo(sun.x + cos(angle - .1f) * h, sun.y + sin(angle - .1f) * h)
            lineTo(sun.x + cos(angle + .1f) * h, sun.y + sin(angle + .1f) * h)
            close()
        }
        drawPath(ray, Color(0xFFFFE9A8), alpha = .08f + energy * .06f)
    }
    flag(Pride(Rainbow), Offset(-w * .04f, h * .15f), Size(w * 1.08f, h * .19f), time * .6f, 0f, h * .025f)
    // Hearts rising above the crowd.
    val random = Random(4)
    repeat(14) {
        val x = random.nextFloat() * w + sin(time + it) * w * .03f
        val y = h * .86f - ((random.nextFloat() + time * (.05f + random.nextFloat() * .06f)) % 1f) * h * .72f
        heart(Offset(x, y), w * (.025f + random.nextFloat() * .025f) * (1f + energy * .4f), Rainbow[it % Rainbow.size], .8f)
    }
    if (paddles > 0f) repeat(3) {
        val center = Offset(w * (.24f + .26f * it), h * .63f + (1f - paddles) * h * .12f)
        rotate((it - 1) * 9f, center) {
            drawLine(Color(0xFF3A2414), center, center + Offset(0f, w * .17f), w * .018f, alpha = paddles)
            drawCircle(Color.White, w * .072f, center, alpha = paddles)
            drawCircle(Color(0xFFD60270), w * .072f, center, alpha = paddles, style = Stroke(3f * density))
            label("10", center, w * .075f, Ink.copy(alpha = paddles))
        }
    }
    // The six flags of LGBTQ+, held high in order.
    letterFlags.forEachIndexed { i, pride ->
        val cell = w / letterFlags.size
        val held = Size(cell * .9f, cell * .62f)
        val lift = sin(time * 4f + i * 1.4f) * h * .008f + energy * h * .018f
        val top = Offset(cell * i + cell * .05f, h * (if (i % 2 == 0) .69f else .725f) - lift)
        drawLine(Color(0xFFEADFCB), top, top + Offset(0f, h * .2f), w * .009f)
        flag(pride, top, held, time, i * 1.3f, held.height * .1f)
        val letter = top + Offset(held.width * .55f, held.height * .5f)
        drawCircle(Ink, held.height * .34f, letter, alpha = .82f)
        label(prideLetters[i], letter, held.height * .5f, Color.White)
    }
    // The crowd, two rows bouncing with the sound.
    for (row in 0..1) repeat(11) {
        val head = w * (.042f + random.nextFloat() * .014f)
        val x = w * (it / 10f) + (random.nextFloat() - .5f) * w * .05f + row * w * .045f
        val bounce = abs(sin(time * 4f + it * .9f + row)) * (h * .006f + energy * h * .014f)
        val y = h * (.875f + row * .055f) - bounce
        val color = if (row == 0) Color(0xFF3B1650) else Color(0xFF160820)
        drawCircle(color, head, Offset(x, y))
        drawRoundRect(color, Offset(x - head * 1.6f, y + head * .8f), Size(head * 3.2f, h - y), CornerRadius(head * 1.4f))
    }
    // Confetti over everything.
    repeat(60) {
        val x = random.nextFloat() * w + sin(time * 2f + it) * w * .02f
        val y = ((random.nextFloat() + time * (.08f + random.nextFloat() * .1f)) % 1f) * h
        rotate(time * 180f + it * 40f, Offset(x, y)) {
            drawRect(Rainbow[it % Rainbow.size], Offset(x - w * .006f, y - w * .011f), Size(w * .012f, w * .022f), alpha = .85f)
        }
    }
}

/** A waving flag drawn in vertical slices; the pole side barely moves. */
private fun DrawScope.flag(pride: Pride, at: Offset, area: Size, time: Float, phase: Float, wave: Float) {
    val slices = 18
    val slice = area.width / slices
    val stripe = area.height / pride.stripes.size
    fun dy(i: Float) = sin(i * .55f - time * 5f + phase) * wave * (i / slices)
    for (i in 0 until slices) pride.stripes.forEachIndexed { j, color ->
        drawRect(color, Offset(at.x + i * slice, at.y + dy(i.toFloat()) + j * stripe), Size(slice + 1f, stripe + 1f))
    }
    if (pride.chevron) flagOf(0x000000, 0x613915, 0x5BCEFA, 0xF5A9B8, 0xFFFFFF).forEachIndexed { i, color ->
        val reach = area.width * (.42f - i * .075f)
        val triangle = Path().apply {
            moveTo(at.x, at.y); lineTo(at.x + reach, at.y + area.height / 2); lineTo(at.x, at.y + area.height); close()
        }
        drawPath(triangle, color)
    }
}

private fun DrawScope.heart(center: Offset, radius: Float, color: Color, alpha: Float) {
    val path = Path().apply {
        moveTo(center.x, center.y + radius)
        cubicTo(center.x - radius * 1.7f, center.y - radius * .2f, center.x - radius * .7f, center.y - radius * 1.3f, center.x, center.y - radius * .4f)
        cubicTo(center.x + radius * .7f, center.y - radius * 1.3f, center.x + radius * 1.7f, center.y - radius * .2f, center.x, center.y + radius)
        close()
    }
    drawPath(path, color, alpha.coerceIn(0f, 1f))
}

/** The little hearts a leaving word turns into. */
private fun DrawScope.hearts(progress: Float, seed: Int) {
    val random = Random(seed + 40)
    repeat(6) {
        val start = Offset(random.nextFloat() * size.width, random.nextFloat() * size.height)
        val drift = Offset((random.nextFloat() - .5f) * size.height, -size.height * (.8f + random.nextFloat() * 1.6f))
        heart(start + drift * progress, size.height * .14f, Rainbow[(seed + it) % Rainbow.size], sin(progress * PI.toFloat() * .85f))
    }
}

private fun DrawScope.label(text: String, center: Offset, height: Float, ink: Color) {
    val paint = android.graphics.Paint().apply {
        isAntiAlias = true
        isFakeBoldText = true
        textAlign = android.graphics.Paint.Align.CENTER
        textSize = height
        color = ink.toArgb()
    }
    drawContext.canvas.nativeCanvas.drawText(text, center.x, center.y + height * .35f, paint)
}
