package com.gagmusic.app.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.*
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.gagmusic.app.data.LyricLine
import com.gagmusic.app.playback.AudioTap
import com.gagmusic.app.ui.theme.LocalEffects
import kotlin.math.*

private val Night = Color(0xFF1A0A00)
private val Terracotta = Color(0xFFC4622D)
private val Orange = Color(0xFFFF6B35)
private val Cream = Color(0xFFFFF3E0)
private val Gold = Color(0xFFFFD700)
private val DeepGold = Color(0xFF7A4A00)

/** Background, plain word colour, strong word colour. */
private data class Tone(val back: Color, val ink: Color, val strong: Color)

private val tones = listOf(
    Tone(Night, Cream, Gold),
    Tone(Terracotta, Cream, Night),
    Tone(Cream, Night, Terracotta),
    Tone(Orange, Night, Cream),
)

/** The chorus always stays on the dark background so the gold necklace shines. */
private fun toneAt(lines: List<LyricLine>, index: Int): Tone =
    if (isChorus(lines, index)) tones[0] else tones[(index.coerceAtLeast(0) / 3) % tones.size]

/** Short rows of words, as in kinetic typography; long lines get wider rows. */
private fun rows(words: List<MatchResult>): List<List<MatchResult>> {
    var limit = 8
    while (true) {
        val result = mutableListOf<MutableList<MatchResult>>()
        words.forEach { word ->
            val row = result.lastOrNull()
            if (row != null && row.sumOf { it.value.length + 1 } + word.value.length <= limit) row.add(word)
            else result.add(mutableListOf(word))
        }
        if (result.size <= 5 || limit >= 40) return result
        limit += 3
    }
}

private val fillers = setOf("the", "this", "that", "and", "but", "you", "your", "are", "with", "for", "what", "how",
    "whoa", "yeah", "les", "des", "une", "est", "que", "qui", "pas", "sur", "dans", "pour", "avec", "mais", "moi", "toi")

private fun bare(word: String) = word.lowercase().filter { it.isLetterOrDigit() }

/** The word to celebrate: one from the title, else one repeated in the line, else the longest meaningful one. */
private fun star(words: List<MatchResult>, title: String): MatchResult {
    val named = Regex("\\S+").findAll(title).map { bare(it.value) }.filter { it.length >= 3 && it !in fillers }.toSet()
    val counts = words.groupingBy { bare(it.value) }.eachCount()
    val useful = words.filter { bare(it.value).length >= 3 && bare(it.value) !in fillers }
    return useful.firstOrNull { bare(it.value) in named }
        ?: useful.filter { counts.getValue(bare(it.value)) > 1 }.maxByOrNull { it.value.length }
        ?: useful.maxByOrNull { it.value.length }
        ?: words.maxBy { it.value.length }
}

/** Solara: huge golden-hour words, a sun that swallows the screen between verses, a name necklace for the chorus. */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
@Composable
internal fun SolaraScene(title: String, artist: String, lines: List<LyricLine>, active: Int, now: Long, onReveal: () -> Unit) {
    DisposableEffect(Unit) { angelImmersive = true; onDispose { angelImmersive = false } }
    val effects = LocalEffects.current
    val line = lines.getOrNull(active)
    val chorus = isChorus(lines, active)
    val tone = toneAt(lines, active)
    var first = active.coerceAtLeast(0)
    while (first > 0 && toneAt(lines, first - 1) == tone) first--
    val before = if (first > 0) toneAt(lines, first - 1) else tones[0]
    val arrival = if (effects) ((now - (lines.getOrNull(first)?.timeMs ?: 0L)) / 650f).coerceIn(0f, 1f) else 1f
    val time = if (effects) now / 1000f else 0f
    val energy = if (effects) AudioTap.energy else 0f
    val measurer = rememberTextMeasurer()
    val family = MaterialTheme.typography.titleLarge.fontFamily
    Box(Modifier.fillMaxSize().testTag("immersive_lyrics").clickable(onClick = onReveal)) {
        Canvas(Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            // The next background rises like a sun.
            drawRect(before.back)
            val eased = 1f - (1f - arrival).pow(3)
            val origin = Offset(w / 2, h * 1.05f)
            val radius = hypot(w / 2, h * 1.05f) * eased
            drawCircle(tone.back, radius, origin)
            if (arrival < 1f) drawCircle(Gold.copy(alpha = 1f - arrival), radius, origin, style = Stroke(10.dp.toPx()))
            // A real sun disc that climbs as the track goes on.
            val journey = if (effects) (now.toFloat() / (lines.lastOrNull()?.timeMs ?: 1L).coerceAtLeast(1L)).coerceIn(0f, 1f) else .5f
            val sun = Offset(w / 2, h * (1.02f - .2f * journey))
            val disc = w * (.2f + .008f * sin(time * 1.6f) + .03f * energy)
            val heart = if (tone.back == Orange) Cream else Gold
            drawCircle(Brush.radialGradient(listOf(heart.copy(alpha = .4f), Color.Transparent), sun, disc * 2.2f), disc * 2.2f, sun)
            repeat(16) { i ->
                val angle = i * PI.toFloat() / 8 + time * .12f
                val ray = Offset(cos(angle), sin(angle))
                drawLine(heart.copy(alpha = .55f), sun + ray * (disc * 1.15f), sun + ray * (disc * (1.4f + .25f * energy)),
                    4.dp.toPx(), StrokeCap.Round)
            }
            drawCircle(Brush.verticalGradient(listOf(heart, Orange), sun.y - disc, sun.y + disc), disc, sun)

            val words = line?.text?.let { Regex("\\S+").findAll(it).toList() }.orEmpty()
            if (line == null || words.isEmpty()) return@Canvas
            val next = lines.getOrNull(active + 1)?.timeMs ?: line.endMs ?: (line.timeMs + 4_000L)
            val span = ((next - line.timeMs) * .7f).coerceIn(300f, 4_000f)
            fun appeared(word: MatchResult): Float {
                if (!effects) return 1f
                val real = line.words.firstOrNull { word.range.first < it.endChar && word.range.last >= it.startChar }
                val start = real?.startMs ?: (line.timeMs + (span * word.range.first / line.text.length).toLong())
                return ((now - start) / 260f).coerceIn(0f, 1f)
            }
            val strong = star(words, title)

            fun style(px: Float, color: Color) = TextStyle(fontFamily = family, fontSize = (px / density / fontScale).sp, color = color)
            /** A size at which the text is exactly this wide, within the height limit. */
            fun fit(text: String, width: Float, tallest: Float): Float {
                val measured = measurer.measure(text, style(100f, tone.ink), maxLines = 1, softWrap = false).size.width
                return (100f * width / measured.coerceAtLeast(1)).coerceAtMost(tallest)
            }

            if (chorus) {
                // The strongest word hangs from the chain like a name necklace.
                val name = strong.value.trim(',', '.', '!', '?').lowercase().replaceFirstChar { it.uppercase() }
                val px = fit(name, w * .76f, h * .17f)
                val gold = Brush.linearGradient(listOf(DeepGold, Gold, Cream, Gold, DeepGold),
                    Offset(w * ((time * .45f) % 2f - .5f), 0f), Offset(w * ((time * .45f) % 2f + .2f), h * .2f), TileMode.Mirror)
                val look = measurer.measure(name, style(px, Gold).copy(fontStyle = FontStyle.Italic), maxLines = 1, softWrap = false)
                val left = (w - look.size.width) / 2
                val top = h * .48f - look.size.height / 2
                val rest = words.filter { it !== strong }.joinToString(" ") { it.value }
                if (rest.isNotEmpty()) {
                    val small = measurer.measure(rest, style(w * .07f, Cream).copy(textAlign = androidx.compose.ui.text.style.TextAlign.Center),
                        constraints = androidx.compose.ui.unit.Constraints.fixedWidth((w * .84f).toInt()))
                    drawText(small, topLeft = Offset(w * .08f, top + look.size.height + h * .04f))
                }
                rotate(sin(time * 2.2f) * 2.5f, Offset(w / 2, 0f)) {
                    val hang = top + look.size.height * .52f
                    val gap = 7.dp.toPx()
                    // Two sagging runs of interlocked links, each ending on a ring at the edge of the name.
                    listOf(-.04f * w to left - gap, 1.04f * w to left + look.size.width + gap).forEach { (from, to) ->
                        val start = Offset(from, h * .2f)
                        val end = Offset(to, hang)
                        val bend = Offset(from + (to - from) * .35f, hang + h * .055f)
                        fun at(t: Float) = start * ((1 - t) * (1 - t)) + bend * (2 * (1 - t) * t) + end * (t * t)
                        repeat(32) { i ->
                            val point = at((i + .5f) / 33f)
                            val ahead = at((i + 1f) / 33f) - point
                            val angle = atan2(ahead.y, ahead.x) * 180f / PI.toFloat()
                            val link = androidx.compose.ui.geometry.Size(13.dp.toPx(), if (i % 2 == 0) 8.dp.toPx() else 3.dp.toPx())
                            rotate(angle, point) {
                                drawOval(if (i % 2 == 0) Gold else DeepGold, point - Offset(link.width / 2, link.height / 2), link, style = Stroke(2.5.dp.toPx()))
                            }
                        }
                        drawCircle(Gold, gap, end, style = Stroke(3.dp.toPx()))
                    }
                    val pop = 1f + .35f * (1f - appeared(strong)) + .04f * energy
                    scale(pop, pop, Offset(w / 2, hang)) {
                        drawText(look, topLeft = Offset(left + 3.dp.toPx(), top + 4.dp.toPx()), color = Color.Black.copy(alpha = .5f))
                        drawText(look, brush = gold, topLeft = Offset(left, top))
                    }
                }
            } else if (words.size <= 6 && active % 3 == 2) {
                // One word at a time, bursting past the edges before it settles.
                val word = words.lastOrNull { appeared(it) > 0f } ?: words.first()
                val t = appeared(word)
                val text = word.value.uppercase()
                val look = measurer.measure(text, style(fit(text, w * .94f, h * .3f), if (word === strong) tone.strong else tone.ink),
                    maxLines = 1, softWrap = false)
                val zoom = 1f + 1.2f * (1f - t).pow(3)
                scale(zoom, zoom, Offset(w / 2, h * .46f)) {
                    drawText(look, topLeft = Offset((w - look.size.width) / 2, h * .46f - look.size.height / 2))
                }
            } else {
                val flush = active % 3 == 1
                val lined = rows(words)
                val texts = lined.map { row -> row.joinToString(" ") { it.value }.uppercase() }
                val sizes = texts.map { fit(it, w * .88f, if (flush) h * .2f else h * .15f) }
                val shrink = (h * .6f / sizes.sumOf { (it * 1.2f).toDouble() }.toFloat()).coerceAtMost(1f)
                // Centre what is already visible, so the block glides up as words arrive.
                val shown = lined.indices.sumOf { (sizes[it] * shrink * 1.2f * appeared(lined[it].first())).toDouble() }.toFloat()
                var y = h * .45f - shown / 2
                lined.forEachIndexed { index, row ->
                    val px = sizes[index] * shrink
                    val t = appeared(row.first())
                    val left = 1f - (1f - (1f - t).pow(3))
                    val coloured = buildAnnotatedString {
                        row.forEachIndexed { i, word ->
                            if (i > 0) append(" ")
                            val color = if (word === strong) tone.strong else tone.ink
                            withStyle(SpanStyle(color = color.copy(alpha = appeared(word)))) { append(word.value.uppercase()) }
                        }
                    }
                    val look = measurer.measure(coloured, style(px, tone.ink), maxLines = 1, softWrap = false)
                    val x = if (flush) w * .06f else (w - look.size.width) / 2
                    val centre = Offset(w / 2, y + look.size.height / 2)
                    // First row bursts in huge, the others glide in from alternating sides.
                    val zoom = if (index == 0) 1f + left * 2.2f else 1f
                    val slide = if (index == 0) 0f else left * w * (if (index % 2 == 0) -1f else 1f)
                    if (t > 0f) translate(left = slide) {
                        scale(zoom, zoom, centre) { drawText(look, topLeft = Offset(x, y)) }
                    }
                    y += px * 1.2f
                }
            }
        }
        Column(Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(top = 8.dp, start = 16.dp, end = 16.dp)
            .background(Night.copy(alpha = .85f), RoundedCornerShape(50)).padding(horizontal = 22.dp, vertical = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = Cream, maxLines = 1,
                modifier = Modifier.titleMarquee().testTag("immersive_title"))
            Text(artist, style = MaterialTheme.typography.bodySmall, color = Gold, maxLines = 1)
        }
    }
}
