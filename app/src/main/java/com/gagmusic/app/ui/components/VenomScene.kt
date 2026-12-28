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
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.*
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.gagmusic.app.R
import com.gagmusic.app.data.LyricLine
import com.gagmusic.app.playback.AudioTap
import com.gagmusic.app.ui.theme.LocalEffects
import kotlin.math.*
import kotlin.random.Random

private val Venom = Color(0xFFFF0080)
private val Blood = Color(0xFFFF0030)
private val Deep = Color(0xFF0D0008)

private fun ease(t: Float) = 1f - (1f - t.coerceIn(0f, 1f)).pow(3)

/** A ripped strip of concert poster. */
private fun DrawScope.torn(top: Float, height: Float, color: Color, seed: Int) {
    val random = Random(seed)
    val step = size.width / 20f
    val path = Path().apply {
        moveTo(-step, top)
        for (i in 0..22) lineTo(i * step, top + (random.nextFloat() - .5f) * step)
        for (i in 22 downTo -1) lineTo(i * step, top + height + (random.nextFloat() - .5f) * step)
        close()
    }
    drawPath(path, color)
}

private fun DrawScope.drips(age: Float) {
    val random = Random(4)
    val w = size.width
    drawRect(Venom, size = Size(w, w * .05f))
    repeat(15) {
        val x = it * w / 15f
        val wide = w * (.022f + random.nextFloat() * .03f)
        val long = w * (.04f + random.nextFloat() * .18f) * ease(age / (1f + random.nextFloat()))
        drawRoundRect(Venom, Offset(x, 0f), Size(wide, w * .05f + long), CornerRadius(wide / 2))
        drawCircle(Venom, wide * .65f, Offset(x + wide / 2, w * .05f + long - wide * .3f))
    }
}

/** Night wall of ripped posters; the chorus contaminates it with venom. */
private fun DrawScope.wall(chorus: Boolean, time: Float, energy: Float) {
    val w = size.width
    val h = size.height
    drawRect(Brush.verticalGradient(if (chorus) listOf(Color(0xFF3A0030), Color(0xFF6E0045), Deep) else listOf(Color(0xFF121214), Color(0xFF232327), Color(0xFF0A0A0C))))
    val random = Random(21)
    repeat(14) {
        val left = random.nextFloat() * w * 1.1f - w * .3f
        val top = it * h / 15f + random.nextFloat() * h * .05f
        val tint = if (chorus) Venom.copy(alpha = .05f + random.nextFloat() * .09f) else Color.White.copy(alpha = .025f + random.nextFloat() * .06f)
        rotate(random.nextFloat() * 24f - 12f, Offset(left + w * .3f, top)) {
            clipRect(left, 0f, left + w * (.4f + random.nextFloat() * .5f), h) { torn(top, h * (.05f + random.nextFloat() * .1f), tint, it + 40) }
        }
    }
    // Photocopy grain.
    repeat(700) { drawCircle(Color.White.copy(alpha = random.nextFloat() * .12f), w * .0022f, Offset(random.nextFloat() * w, random.nextFloat() * h)) }
    if (chorus) {
        // Snake scales, then splashes of venom.
        val scale = w / 9f
        val scales = Path()
        var row = 0
        var y = 0f
        while (y < h) {
            var x = if (row % 2 == 0) 0f else scale / 2
            while (x < w + scale) { scales.addArc(androidx.compose.ui.geometry.Rect(x - scale / 2, y - scale / 2, x + scale / 2, y + scale / 2), 0f, 180f); x += scale }
            y += scale / 2; row++
        }
        drawPath(scales, Venom.copy(alpha = .14f), style = Stroke(w * .003f))
        repeat(9) {
            val centre = Offset(random.nextFloat() * w, random.nextFloat() * h)
            repeat(14) { _ ->
                val angle = random.nextFloat() * 6.283f
                val far = random.nextFloat() * w * .09f
                drawCircle(Venom.copy(alpha = .35f), w * .016f * (1f - far / (w * .1f)), centre + Offset(cos(angle) * far, sin(angle) * far))
            }
        }
    }
    // Stage light drifting with the music.
    val centre = Offset(w * (.5f + sin(time * .7f) * .18f), h * (.48f + cos(time * .5f) * .06f))
    val radius = w * (.75f + energy * .35f)
    drawCircle(Brush.radialGradient(listOf((if (chorus) Venom else Color.White).copy(alpha = if (chorus) .34f + energy * .2f else .15f + energy * .1f), Color.Transparent), centre, radius), radius, centre)
}

/** Two jaws with long canines; [closed] goes from off screen to biting. */
private fun DrawScope.jaws(closed: Float) {
    val w = size.width
    val h = size.height
    repeat(2) { jaw ->
        val upper = jaw == 0
        val edge = -w * .62f + closed * (h / 2f + w * .37f)
        fun y(v: Float) = if (upper) v else h - v
        fun gum(x: Float) = edge - w * .07f + w * .075f * sin(PI.toFloat() * x / w)
        fun tooth(x: Float, half: Float, long: Float) {
            val g = gum(x * w) - w * .012f
            drawPath(Path().apply {
                moveTo((x - half) * w, y(g))
                lineTo((x - half * .45f) * w, y(g + long * w * .55f))
                lineTo(x * w, y(g + long * w))
                lineTo((x + half * .45f) * w, y(g + long * w * .55f))
                lineTo((x + half) * w, y(g))
                close()
            }, Color(0xFFF8F0F0))
        }
        val canines = if (upper) listOf(.17f, .83f) else listOf(.3f, .7f)
        canines.forEach { tooth(it, .08f, if (upper) .42f else .33f) }
        repeat(if (upper) 4 else 3) { tooth((if (upper) .365f else .41f) + it * .09f, .044f, .11f) }
        val line = Path().apply { moveTo(0f, y(gum(0f))); for (i in 1..30) lineTo(i * w / 30, y(gum(i * w / 30))) }
        drawPath(Path().apply { addPath(line); lineTo(w, y(-h)); lineTo(0f, y(-h)); close() }, Color(0xFF3C001C))
        drawPath(line, Venom, style = Stroke(w * .018f))
    }
}

/** Pink Venom: a black and white poster, a bite, then colour, venom and claws. */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
@Composable
internal fun VenomScene(artwork: String, title: String, artist: String, lines: List<LyricLine>, active: Int, now: Long, onReveal: () -> Unit) {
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
    val following = lines.getOrNull(active + 1)
    val bite = when {
        !effects -> 0f
        chorus -> 1f - ease(section / .5f)
        following != null && isChorus(lines, active + 1) -> (1f - (following.timeMs - now) / 700f).coerceIn(0f, 1f).pow(2)
        else -> 0f
    }
    val words = Regex("\\S+").findAll(text).toList()
    val next = following?.timeMs ?: line?.endMs ?: ((line?.timeMs ?: 0L) + 4000L)
    val span = ((next - (line?.timeMs ?: 0L)) * .7f).coerceIn(300f, 4000f)
    val offset = line?.text?.indexOf(text) ?: 0
    val starts = words.map { word ->
        line?.words?.firstOrNull { word.range.first + offset < it.endChar && word.range.last + offset >= it.startChar }?.startMs
            ?: ((line?.timeMs ?: 0L) + (span * word.range.first / text.length).toLong())
    }
    val limit = if (text.length > 40) 15 else 10
    val rows = mutableListOf<MutableList<Int>>()
    var used = 0
    words.indices.forEach { i ->
        val length = words[i].value.length
        if (rows.isEmpty() || used + length > limit) { rows.add(mutableListOf()); used = 0 }
        rows.last().add(i)
        used += length + 1
    }
    val measurer = rememberTextMeasurer()
    val anton = remember { FontFamily(Font(R.font.anton)) }

    val time = if (effects) now / 1000f else 0f
    Box(Modifier.fillMaxSize().testTag("immersive_lyrics").clickable(onClick = onReveal)) {
        Canvas(Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            wall(chorus, time, energy)
            if (chorus || text.isEmpty()) drips(if (chorus) section else 9f)
            if (text.isNotEmpty()) {
                fun measure(value: String, px: Float) = measurer.measure(AnnotatedString(value),
                    TextStyle(fontFamily = anton, fontSize = px.toSp()), softWrap = false, maxLines = 1)
                val labels = rows.map { row -> row.joinToString(" ") { words[it].value }.uppercase() }
                // Every row fills the width, then the whole stack is fitted to the height.
                val wanted = labels.map { min(w * .34f, w * .2f * w * .82f / measure(it, w * .2f).size.width) }
                val fit = min(1f, h * .6f / (wanted.sum() * 1.32f))
                var y = h * .22f + (h * .6f - wanted.sum() * 1.32f * fit) / 2f
                rows.forEachIndexed { r, row ->
                    val px = wanted[r] * fit
                    val rowHeight = px * 1.32f
                    val t = if (effects) ((now - starts[row.first()]) / 180f).coerceIn(0f, 1f) else 1f
                    if (t > 0f) {
                        // Only the words already sung are shown; the others keep their place.
                        val full = labels[r]
                        val shown = row.count { !effects || now >= starts[it] }
                        val visible = row.take(shown).joinToString(" ") { words[it].value }.uppercase().length
                        val paper = listOf(Color(0xFFEBEBEB), Color(0xFF282828), Color(0xFFC8C8C8))[r % 3]
                        val ink = if (chorus) listOf(Color.White, Venom, Blood)[r % 3] else if (r % 3 == 1) Color.White else Color.Black
                        val styled = buildAnnotatedString {
                            append(full)
                            addStyle(SpanStyle(color = ink), 0, visible)
                            addStyle(SpanStyle(color = Color.Transparent), visible, full.length)
                        }
                        val layout = measurer.measure(styled, TextStyle(fontFamily = anton, fontSize = px.toSp()), softWrap = false, maxLines = 1)
                        val corner = Offset((w - layout.size.width) / 2f, y + (rowHeight - layout.size.height) / 2f)
                        val centre = Offset(w / 2f, y + rowHeight / 2f)
                        val slam = 1f + (1f - ease(t)) * .7f + if (chorus) energy * .05f else 0f
                        val claw = if (chorus && effects) ((age - 1.3f - r * .12f) / .15f).coerceIn(0f, 1f) else 0f
                        rotate(listOf(3f, -2.5f, 2f)[r % 3], centre) {
                            if (!chorus) torn(y + rowHeight * .03f, rowHeight * .94f, paper, r + 11)
                            scale(slam, centre) {
                                if (claw == 0f) drawText(layout, topLeft = corner) else {
                                    // The claws shift the two halves of the word apart.
                                    clipRect(bottom = centre.y) { drawText(layout, topLeft = corner + Offset(w * .012f * claw, -w * .004f * claw)) }
                                    clipRect(top = centre.y) { drawText(layout, topLeft = corner + Offset(-w * .012f * claw, w * .004f * claw)) }
                                }
                            }
                        }
                    }
                    y += rowHeight
                }
                if (chorus && effects && age > 1.2f && age < 2.4f) repeat(3) {
                    val p = ease((age - 1.2f - it * .07f) / .25f)
                    val start = Offset(w * (.9f - it * .11f), h * (.24f + it * .025f))
                    val end = start + Offset(-w * .8f * p, h * .5f * p)
                    drawPath(Path().apply {
                        moveTo(start.x, start.y)
                        lineTo((start.x + end.x) / 2 + w * .03f, (start.y + end.y) / 2 + w * .016f)
                        lineTo(end.x, end.y)
                        lineTo((start.x + end.x) / 2 - w * .008f, (start.y + end.y) / 2 - w * .006f)
                        close()
                    }, Color.White, alpha = ((2.4f - age) / .4f).coerceIn(0f, 1f))
                }
            }
            if (bite > 0f) jaws(bite)
        }
        // No words: the cover in black and white, cut at the corners.
        if (text.isEmpty()) {
            val cut = CutCornerShape(topStart = 28.dp, bottomEnd = 28.dp)
            val grey = ColorFilter.colorMatrix(ColorMatrix().apply { setToSaturation(0f) })
            AsyncImage(artwork, null, Modifier.fillMaxSize().blur(28.dp), contentScale = ContentScale.Crop, colorFilter = grey, alpha = .3f)
            AsyncImage(artwork, null, Modifier.align(Alignment.Center).fillMaxWidth(.76f).aspectRatio(1f).clip(cut).border(4.dp, Venom, cut),
                contentScale = ContentScale.Crop, colorFilter = grey)
        }
        Column(Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(start = 24.dp, end = 24.dp, bottom = 24.dp)
            .background(Color.Black, CutCornerShape(12.dp)).border(2.dp, Venom, CutCornerShape(12.dp))
            .padding(horizontal = 22.dp, vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = Color.White, maxLines = 1, modifier = Modifier.titleMarquee().testTag("immersive_title"))
            Text(artist, style = MaterialTheme.typography.bodySmall, color = Venom, maxLines = 1)
        }
    }
}
