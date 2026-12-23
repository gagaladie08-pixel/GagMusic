package com.gagmusic.app.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.gagmusic.app.data.LyricLine
import com.gagmusic.app.playback.AudioTap
import com.gagmusic.app.ui.theme.LocalEffects
import kotlin.math.*

private val Ink = Color(0xFF261208)
private val Red = Color(0xFFB02818)
private val Ochre = Color(0xFFD49617)
private val Green = Color(0xFF2D5A27)
private val Parchment = Color(0xFFECD6A6)
private val Court = Color(0xFF802214)
private val Cream = Color(0xFFFFF3E0)

private fun ease(t: Float) = 1f - (1f - t.coerceIn(0f, 1f)).pow(3)

/** The interlaced band of illuminated manuscripts, growing with [grow]. */
private fun DrawScope.harag(at: Float, vertical: Boolean, grow: Float) {
    val length = (if (vertical) size.height else size.width) * ease(grow)
    if (length < 8f) return
    val amplitude = size.width * .028f
    val period = size.width * .04f
    listOf(Red, Green, Ochre).forEachIndexed { k, color ->
        val path = Path()
        var i = 0f
        while (i <= length) {
            val wave = at + amplitude * sin(i / period + k * 2.094f)
            val x = if (vertical) wave else i
            val y = if (vertical) i else wave
            if (i == 0f) path.moveTo(x, y) else path.lineTo(x, y)
            i += 6f
        }
        drawPath(path, Ink, style = Stroke(size.width * .024f, cap = StrokeCap.Round))
        drawPath(path, color, style = Stroke(size.width * .015f, cap = StrokeCap.Round))
    }
}

/** Almond eye of Ethiopian painting; [open] goes from closed to open. */
private fun DrawScope.eye(center: Offset, width: Float, open: Float, look: Float) {
    val height = width * .34f * open.coerceIn(.05f, 1f)
    fun lid(sign: Float, lift: Float = 0f) = Path().apply {
        moveTo(center.x - width / 2, center.y - lift)
        quadraticBezierTo(center.x, center.y + sign * height * 2f - lift, center.x + width / 2, center.y - lift)
    }
    val almond = lid(-1f).apply { quadraticBezierTo(center.x, center.y + height * 2f, center.x - width / 2, center.y); close() }
    drawPath(almond, Cream)
    drawCircle(Ink, min(width * .17f, height * .95f), Offset(center.x + look, center.y))
    drawPath(almond, Ink, style = Stroke(width * .035f))
    drawPath(lid(-1f, width * .16f), Ink, style = Stroke(width * .04f, cap = StrokeCap.Round))
}

/** African Confessions: the lyrics compose a living illuminated manuscript. */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
@Composable
internal fun AfricanScene(artwork: String, title: String, artist: String, lines: List<LyricLine>, active: Int, now: Long, onReveal: () -> Unit) {
    DisposableEffect(Unit) { angelImmersive = true; onDispose { angelImmersive = false } }
    val effects = LocalEffects.current
    val line = lines.getOrNull(active)
    val text = line?.text?.trim().orEmpty()
    val chorus = isChorus(lines, active)
    var first = active
    while (first > 0 && isChorus(lines, first - 1) == chorus) first--
    val section = if (effects) (now - (lines.getOrNull(first)?.timeMs ?: 0L)) / 1000f else 9f
    val age = if (effects) (now - (line?.timeMs ?: 0L)) / 1000f else 9f
    val energy = if (effects) AudioTap.energy else 0f
    val time = if (effects) now / 1000f else 0f
    // Verses alternate between a written page and horizontal registers.
    val registers = !chorus && active % 2 == 1

    val words = Regex("\\S+").findAll(text).toList()
    val next = lines.getOrNull(active + 1)?.timeMs ?: line?.endMs ?: ((line?.timeMs ?: 0L) + 4000L)
    val span = ((next - (line?.timeMs ?: 0L)) * .7f).coerceIn(300f, 4000f)
    val offset = line?.text?.indexOf(text) ?: 0
    val starts = words.map { word ->
        line?.words?.firstOrNull { word.range.first + offset < it.endChar && word.range.last + offset >= it.startChar }?.startMs
            ?: ((line?.timeMs ?: 0L) + (span * word.range.first / text.length).toLong())
    }
    // The longest word gets its own row, bigger and in colour; short words share rows.
    val key = words.indices.maxByOrNull { words[it].value.count(Char::isLetter) } ?: -1
    val limit = if (text.length > 40) 14 else 9
    val rows = mutableListOf<MutableList<Int>>()
    var used = 0
    words.indices.forEach { i ->
        val length = words[i].value.length
        if (rows.isEmpty() || i == key || rows.last().contains(key) || used + length > limit) { rows.add(mutableListOf()); used = 0 }
        rows.last().add(i)
        used += length + 1
    }
    val measurer = rememberTextMeasurer()
    val font = MaterialTheme.typography.titleLarge.fontFamily

    Box(Modifier.fillMaxSize().testTag("immersive_lyrics").clickable(onClick = onReveal)) {
        Canvas(Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            drawRect(if (chorus) Court else Parchment)
            if (chorus) {
                harag(w * .06f, true, section); harag(w * .94f, true, section)
                harag(h * .985f, false, section)
            } else if (!registers) {
                harag(w * .06f, true, section / 2f); harag(w * .94f, true, section / 2f)
            }
            if (text.isNotEmpty()) {
                val top = h * if (chorus) .23f else .2f
                val room = h * if (chorus) .57f else .64f
                val wanted = rows.map { row -> w * if (key in row) (if (chorus) .25f else .2f) else (if (chorus) .19f else .11f) }
                val rowScale = min(1f, room / (wanted.sum() * 1.25f))
                var y = top + (room - wanted.sum() * 1.25f * rowScale) / 2f
                rows.forEachIndexed { r, row ->
                    val base = wanted[r] * rowScale
                    fun measure(i: Int, px: Float) = measurer.measure(AnnotatedString(if (chorus) words[i].value.uppercase() else words[i].value),
                        TextStyle(fontFamily = font, fontWeight = FontWeight.Black, fontSize = px.toSp()), softWrap = false, maxLines = 1)
                    var layouts = row.map { measure(it, base) }
                    val wide = layouts.sumOf { it.size.width } + base * .25f * (row.size - 1)
                    if (wide > w * .76f) layouts = row.map { measure(it, base * w * .76f / wide) }
                    val gap = base * .25f
                    var x = (w - layouts.sumOf { it.size.width } - gap * (row.size - 1)) / 2f
                    val rowHeight = base * 1.25f
                    row.forEachIndexed { n, i ->
                        val layout = layouts[n]
                        val t = if (effects) ease((now - starts[i]) / 300f) else 1f
                        val color = when {
                            chorus -> if (i == key) Ochre else Cream
                            else -> if (i == key) Red else Ink
                        }
                        if (t > 0f) {
                            val slide = if (registers) (1f - t) * w * (if (r % 2 == 0) -1f else 1f) else 0f
                            val rise = if (!registers && !chorus) (1f - t) * base * .4f else 0f
                            val pop = if (chorus) 1f + (1f - t) * .5f + energy * .04f else 1f
                            val corner = Offset(x + slide, y + (rowHeight - layout.size.height) / 2f + rise)
                            scale(pop, Offset(corner.x + layout.size.width / 2f, corner.y + layout.size.height / 2f)) {
                                drawText(layout, color, corner, alpha = t)
                            }
                        }
                        x += layout.size.width + gap
                    }
                    y += rowHeight
                    if (registers && r < rows.lastIndex) harag(y, false, age / 1.2f)
                    // Manuscript word separators between the rows of the written page.
                    if (!registers && !chorus && r < rows.lastIndex) repeat(2) {
                        drawCircle(Red, w * .008f, Offset(w * .85f, y - rowHeight * .5f + (it * 2 - 1) * w * .017f))
                    }
                }
                val look = sin(time * 2.6f) * w * .025f
                val blink = if (effects && time % 3.5f < .15f) .05f else 1f
                if (chorus) repeat(3) {
                    val open = ease((section - .6f - it * .2f) / .4f) * blink
                    val x = w * (.27f + it * .23f)
                    eye(Offset(x, h * .18f), w * .17f, open, 0f)
                    eye(Offset(x, h * .88f), w * .17f, open, 0f)
                } else if (registers) eye(Offset(w / 2f, h * .9f), w * .38f, ease((age - .5f) / .4f) * blink, look)
            }
        }
        // No words: the court watches the cover.
        if (text.isEmpty()) {
            AsyncImage(artwork, null, Modifier.align(Alignment.Center).fillMaxWidth(.66f).aspectRatio(1f)
                .clip(CircleShape).border(6.dp, Ochre, CircleShape), contentScale = ContentScale.Crop)
            Canvas(Modifier.fillMaxSize()) {
                repeat(2) { eye(Offset(size.width * (.3f + it * .4f), size.height * .8f), size.width * .28f, 1f, sin(time * 1.5f) * size.width * .02f) }
            }
        }
        Column(Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(top = 8.dp, start = 40.dp, end = 40.dp)
            .background(Ink, RoundedCornerShape(8.dp)).border(1.5.dp, Ochre, RoundedCornerShape(8.dp))
            .padding(horizontal = 18.dp, vertical = 6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = Cream, maxLines = 1, modifier = Modifier.titleMarquee().testTag("immersive_title"))
            Text(artist, style = MaterialTheme.typography.bodySmall, color = Ochre, maxLines = 1)
        }
    }
}
