@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package com.gagmusic.app.ui.components

import android.graphics.Bitmap
import android.graphics.Canvas as AndroidCanvas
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
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.*
import coil.imageLoader
import coil.request.ImageRequest
import com.gagmusic.app.R
import com.gagmusic.app.data.LyricLine
import com.gagmusic.app.playback.AudioTap
import com.gagmusic.app.ui.theme.LocalEffects
import kotlin.math.*

private val Violet = Color(0xFF9B00FF)
private val Gold = Color(0xFFFFD700)
private val Pink = Color(0xFFFF69B4)
private val Night = Color(0xFF0A0010)

/** One step of the night: a sung line, or a silence (blank text). */
private class Cue(val start: Long, val line: LyricLine?, val text: String, val chorus: Boolean)

private fun smooth(t: Float): Float { val x = t.coerceIn(0f, 1f); return x * x * (3f - 2f * x) }
private fun spring(t: Float): Float = if (t >= 1f) 1f else if (t <= 0f) 0f else 1f - exp(-6f * t) * cos(9f * t)

private fun cuesOf(lines: List<LyricLine>): List<Cue> {
    val cues = mutableListOf(Cue(0L, null, "", false))
    lines.forEachIndexed { i, line ->
        val text = line.text.trim()
        cues += Cue(line.timeMs, line, text, text.isNotEmpty() && isChorus(lines, i))
        val next = lines.getOrNull(i + 1)?.timeMs
        val end = line.endMs ?: min(next ?: (line.timeMs + 5000L), line.timeMs + 6000L)
        if (text.isNotEmpty() && (next == null || next - end > 5000L)) cues += Cue(max(end, line.timeMs + 1500L), null, "", false)
    }
    return cues
}

private const val SIDE = 320

/** The track's cover as pixels; a violet-gold gradient stands in until (or if) it cannot be read. */
@Composable
private fun rememberCover(artwork: String): Bitmap {
    val context = LocalContext.current
    val fallback = remember {
        Bitmap.createBitmap(SIDE, SIDE, Bitmap.Config.ARGB_8888).also {
            val paint = android.graphics.Paint()
            paint.shader = android.graphics.LinearGradient(0f, 0f, SIDE.toFloat(), SIDE.toFloat(),
                intArrayOf(0xFF9B00FF.toInt(), 0xFFFF69B4.toInt(), 0xFFFFD700.toInt()), null, android.graphics.Shader.TileMode.CLAMP)
            AndroidCanvas(it).drawPaint(paint)
        }
    }
    val cover by produceState(fallback, artwork) {
        val drawable = context.imageLoader.execute(ImageRequest.Builder(context).data(artwork).allowHardware(false).size(SIDE).build()).drawable
        if (drawable != null) value = Bitmap.createBitmap(SIDE, SIDE, Bitmap.Config.ARGB_8888).also {
            drawable.setBounds(0, 0, SIDE, SIDE)
            drawable.draw(AndroidCanvas(it))
        }
    }
    return cover
}

/** A turning mirror ball wrapped in the cover. [wrap] holds the cover four times side by side. */
private fun DrawScope.mirrorBall(wrap: Bitmap, c: Offset, r: Float, time: Float, energy: Float, alpha: Float, colors: List<Color>) {
    if (alpha <= 0f) return
    val columns = 96
    val rows = 24
    val turn = (time * 24f) % 360f
    val points = FloatArray((columns + 1) * (rows + 1) * 2)
    var k = 0
    for (i in 0..rows) {
        val lat = (i.toFloat() / rows - .5f) * PI.toFloat()
        for (j in 0..columns) {
            val lon = (j * 720f / columns - 450f + turn).coerceIn(-90f, 90f) * PI.toFloat() / 180f
            points[k++] = c.x + r * cos(lat) * sin(lon)
            points[k++] = c.y + r * sin(lat)
        }
    }
    drawCircle(Brush.radialGradient(listOf(colors[0].copy(alpha = (.5f + energy * .4f) * alpha), Color.Transparent), c, r * 1.6f), r * 1.6f, c)
    val paint = android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG)
    paint.alpha = (alpha * 255).toInt()
    drawContext.canvas.nativeCanvas.drawBitmapMesh(wrap, columns, rows, points, 0, null, 0, paint)
    // Mirror facets: joints, colour reflections and glints.
    val joint = Color(0xFF12001E).copy(alpha = .6f * alpha)
    for (i in 1 until rows) {
        val lat = (i.toFloat() / rows - .5f) * PI.toFloat()
        drawLine(joint, Offset(c.x - r * cos(lat), c.y + r * sin(lat)), Offset(c.x + r * cos(lat), c.y + r * sin(lat)), r * .007f)
    }
    for (m in 0 until 48) {
        val lon = ((m * 7.5f + turn) % 360f - 180f) * PI.toFloat() / 180f
        if (abs(lon) < PI.toFloat() / 2) drawArc(joint, if (lon < 0) 90f else -90f, 180f, false,
            Offset(c.x - r * abs(sin(lon)), c.y - r), Size(2 * r * abs(sin(lon)), 2 * r), style = Stroke(r * .007f))
    }
    repeat(26) {
        val lat = ((it * .618f) % 1f - .5f) * 2.4f
        val lon = ((it * 53f + turn) % 360f - 180f) * PI.toFloat() / 180f
        if (abs(lon) < 1.3f) {
            val p = Offset(c.x + r * cos(lat) * sin(lon), c.y + r * sin(lat))
            val tile = r * .085f
            val flash = (.5f + .5f * sin(time * 4f + it * 1.7f)) * (.5f + energy)
            drawRect(colors[it % 4], p - Offset(tile / 2, tile / 2), Size(tile * cos(lon), tile), alpha = (flash * .8f * alpha).coerceIn(0f, 1f), blendMode = BlendMode.Plus)
            if (flash > .85f) {
                drawLine(Color.White.copy(alpha = alpha), p - Offset(tile, 0f), p + Offset(tile, 0f), r * .012f)
                drawLine(Color.White.copy(alpha = alpha), p - Offset(0f, tile), p + Offset(0f, tile), r * .012f)
            }
        }
    }
    drawCircle(Brush.radialGradient(listOf(Color.Transparent, Color.Black.copy(alpha = .6f * alpha)), c + Offset(r * .3f, -r * .35f), r * 1.55f), r, c)
}

/** Four vivid colours of the cover, or silver tones for a grey one. */
private fun paletteOf(cover: Bitmap): List<Color> {
    val weight = FloatArray(8)
    val hue = FloatArray(8)
    val hsv = FloatArray(3)
    for (x in 0 until 24) for (y in 0 until 24) {
        android.graphics.Color.colorToHSV(cover.getPixel(x * cover.width / 24, y * cover.height / 24), hsv)
        val bucket = (hsv[0] / 45f).toInt().coerceIn(0, 7)
        val vivid = if (hsv[1] > .25f && hsv[2] > .2f) hsv[1] * hsv[2] else 0f
        weight[bucket] += vivid
        hue[bucket] += hsv[0] * vivid
    }
    val strong = weight.indices.filter { weight[it] > 3f }.sortedByDescending { weight[it] }.take(4)
    if (strong.isEmpty()) return listOf(Color.White, Color(0xFFC0C8D8), Color(0xFFE8E0F0), Color(0xFF98A0B8))
    val colors = strong.map { Color.hsv((hue[it] / weight[it]).coerceIn(0f, 359f), .75f, 1f) }
    return List(4) { if (it < colors.size) colors[it] else lerp(colors[it % colors.size], Color.White, .45f) }
}

/** The whole square cover bent into a disc, so that rings of it can turn. */
private fun discOf(cover: Bitmap): ImageBitmap {
    val size = 720
    val steps = 40
    val points = FloatArray((steps + 1) * (steps + 1) * 2)
    var k = 0
    for (row in 0..steps) for (col in 0..steps) {
        val x = col * 2f / steps - 1f
        val y = row * 2f / steps - 1f
        val far = max(abs(x), abs(y))
        val long = hypot(x, y)
        val pull = if (long == 0f) 0f else far / long
        points[k++] = size / 2f * (1f + x * pull)
        points[k++] = size / 2f * (1f + y * pull)
    }
    val out = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
    AndroidCanvas(out).drawBitmapMesh(cover, steps, steps, points, 0, null, 0, android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG))
    return out.asImageBitmap()
}

private val Rings = floatArrayOf(0f, .13f, .25f, .38f, .52f, .67f, .83f, 1f)

/**
 * The cover as a tunnel of interlocking curved pieces. [spin] runs from 0 to 1: the rings leave the
 * assembled cover, turn against each other in a wide tunnel and lock back into place.
 */
private fun DrawScope.tunnel(disc: ImageBitmap, spin: Float, energy: Float, alpha: Float) {
    if (alpha <= 0f) return
    val centre = Offset(size.width / 2, size.height * .47f)
    val open = sin(PI.toFloat() * spin)
    val radius = size.width * .49f * (1f + open * (1.1f + energy * .1f))
    val turn = smooth(spin)
    for (ring in Rings.size - 2 downTo 0) {
        val inner = max(1f, Rings[ring] * radius)
        val outer = Rings[ring + 1] * radius
        val pieces = 5 + ring * 2
        val sweep = 360f / pieces
        val direction = if (ring % 2 == 0) 1f else -1f
        for (piece in 0 until pieces) {
            val start = piece * sweep
            // A whole number of turns, so every ring ends exactly where it began.
            val angle = direction * (360f * (1 + ring % 2) * turn + open * (if (piece % 2 == 0) 9f else -9f))
            val middle = (start + sweep / 2) * PI.toFloat() / 180f
            val gap = open * size.width * (.006f + .012f * (piece % 3))
            val path = Path().apply {
                arcTo(Rect(centre, outer), start, sweep, true)
                arcTo(Rect(centre, inner), start + sweep, -sweep, false)
                close()
            }
            rotate(angle, centre) {
                translate(cos(middle) * gap, sin(middle) * gap) {
                    clipPath(path) {
                        drawImage(disc, dstOffset = IntOffset((centre.x - radius).toInt(), (centre.y - radius).toInt()),
                            dstSize = IntSize((radius * 2).toInt(), (radius * 2).toInt()), alpha = alpha)
                    }
                    drawPath(path, Color.White, alpha = (.12f + open * .35f) * alpha, style = Stroke(2f))
                }
            }
        }
    }
    // Depth: the far end of the tunnel stays a little darker.
    drawCircle(Brush.radialGradient(listOf(Night.copy(alpha = .45f * alpha), Color.Transparent), centre, radius * .6f), radius * .6f, centre)
}

private fun DrawScope.club(time: Float, energy: Float, source: Offset, alpha: Float, colors: List<Color>) {
    if (alpha <= 0f) return
    val w = size.width
    val h = size.height
    val horizon = h * .62f
    drawRect(Brush.verticalGradient(listOf(Night, Color(0xFF300454), Night)), alpha = alpha)
    listOf(Violet, Pink, Gold).forEachIndexed { i, color ->
        val r = w * (.36f - i * .055f)
        for (glow in listOf(26f to .2f, 8f to .9f)) drawArc(color, 180f, 180f, false, Offset(w / 2 - r, horizon - r), Size(2 * r, 2 * r), alpha = glow.second * alpha, style = Stroke(glow.first))
    }
    // The dance floor in perspective, tiles answering the music.
    fun depth(k: Float) = horizon + (h - horizon) * ((1f / (1f + k * .32f) - .172f) / .828f)
    for (row in 0..14) for (col in -7..6) {
        val y0 = depth(row + 1f)
        val y1 = depth(row.toFloat())
        fun x(c: Int, y: Float) = w / 2 + c * w * .24f * (.172f + .828f * (y - horizon) / (h - horizon))
        val pick = (row * 7 + col * 3 + (time * 2f).toInt()).mod(5)
        val color = listOf(colors[0], colors[1], Color(0xFF3C006E), Color(0xFF28005A), colors[2])[pick]
        drawPath(Path().apply { moveTo(x(col, y1), y1); lineTo(x(col + 1, y1), y1); lineTo(x(col + 1, y0), y0); lineTo(x(col, y0), y0); close() },
            color, alpha = (.3f + energy * .35f) * alpha)
    }
    // Reflections of the ball sweeping the walls, and two beams.
    repeat(80) {
        val x = ((it * .618f + time * .025f * (1 + it % 3)) % 1f) * w
        val y = ((it * .377f) % 1f) * horizon
        drawCircle(colors[it % 4], w * (.004f + it % 3 * .003f), Offset(x, y), alpha = (.35f + .3f * sin(time * 3f + it)) * alpha)
    }
    repeat(3) {
        val x = w * (.5f + sin(time * (.6f + it * .25f) + it * 2f) * .45f)
        drawPath(Path().apply { moveTo(source.x, source.y); lineTo(x - w * .12f, h); lineTo(x + w * .12f, h); close() },
            colors[it], alpha = (.14f + energy * .2f) * alpha, blendMode = BlendMode.Plus)
    }
}

/** Neon Disco, "everything comes from the ball". */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
@Composable
internal fun DiscoScene(artwork: String, title: String, artist: String, lines: List<LyricLine>, active: Int, now: Long, onReveal: () -> Unit) {
    DisposableEffect(Unit) { angelImmersive = true; onDispose { angelImmersive = false } }
    val bitmap = rememberCover(artwork)
    val disc = remember(bitmap) { discOf(bitmap) }
    val colors = remember(bitmap) { paletteOf(bitmap) }
    val wrap = remember(bitmap) {
        Bitmap.createBitmap(SIDE * 4, SIDE, Bitmap.Config.ARGB_8888).also { out -> repeat(4) { AndroidCanvas(out).drawBitmap(bitmap, it * SIDE.toFloat(), 0f, null) } }
    }
    val effects = LocalEffects.current
    val cues = remember(lines) { cuesOf(lines) }
    val index = cues.indexOfLast { it.start <= now }.coerceAtLeast(0)
    val cue = cues[index]
    val previous = cues.getOrNull(index - 1)
    val age = if (effects) (now - cue.start).toFloat() else 9000f
    val energy = if (effects) AudioTap.energy else 0f
    val time = if (effects) now / 1000f else 0f
    var first = index
    while (first > 0 && cues[first - 1].chorus == cue.chorus && cues[first - 1].text.isNotEmpty() == cue.text.isNotEmpty()) first--
    val section = if (effects) (now - cues[first].start).toFloat() else 9000f
    val wasChorus = first > 0 && cues[first - 1].chorus
    val lead = if (cue.chorus) Float.MAX_VALUE else cues.drop(index + 1).firstOrNull { it.chorus }?.let { (it.start - now).toFloat() } ?: Float.MAX_VALUE
    val silence = cue.text.isEmpty()
    // 0 in the club, 1 inside the ball; the camera dives in before the chorus and pulls out after it.
    val inside = when { cue.chorus -> if (wasChorus) 1f else smooth(section / 450f); wasChorus -> 1f - smooth(section / 700f); else -> 0f }
    val dive = when { !effects -> inside; cue.chorus -> 1f; wasChorus -> 1f - smooth(section / 700f); else -> smooth((1400f - lead) / 1400f) }
    // On the tunnel screen: 4 s of rotation, then 2 s of assembled cover, again and again.
    val clock = when { !effects -> 4500f; cue.chorus -> section; silence -> age; else -> 0f }
    val cycle = clock % 6000f
    val spin = if (effects && cycle < 4000f) cycle / 4000f else 0f
    // How locked the cover is: it fades to half behind the words, then comes back.
    val locked = when { !effects -> 1f; cycle >= 3600f -> smooth((cycle - 3600f) / 400f); clock >= 6000f -> 1f - smooth(cycle / 400f); else -> 0f }
    val mix = if (silence) max(inside, smooth(age / 700f)) else max(inside, if (previous?.text?.isEmpty() == true) 1f - smooth(age / 600f) else 0f)

    Box(Modifier.fillMaxSize().testTag("immersive_lyrics").clickable(onClick = onReveal)) {
        Canvas(Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            drawRect(Night)
            val radius = w * (.3f + dive * dive * .9f)
            val centre = Offset(w / 2 + sin(time * 1.2f) * w * .012f * (1f - dive), h * (.25f + dive * .25f))
            club(time, energy, centre, 1f - mix, colors)
            if (mix < 1f) drawLine(Color(0xFFA096B4), Offset(centre.x, 0f), Offset(centre.x, centre.y - radius), 6f, alpha = 1f - mix)
            mirrorBall(wrap, centre, radius, time, energy, 1f - mix, colors)
            tunnel(disc, spin, energy, mix * (if (silence) 1f else 1f - .5f * locked))
            // The tunnel is darkened behind the words so they stay readable.
            if (!silence && locked < 1f) drawRect(Brush.radialGradient(listOf(Night.copy(alpha = .75f * mix * (1f - locked)), Color.Transparent), Offset(w / 2, h / 2), w * .85f))
            // The finished line breaks into little mirrors that fly back to the ball.
            if (effects && inside == 0f && previous != null && previous.text.isNotEmpty() && age < 550f) repeat(36) {
                val t = smooth(age / 550f)
                val start = Offset(w * (.15f + (it * .618f % 1f) * .7f), h * (.53f + (it * .377f % 1f) * .14f))
                val at = start + (centre - start) * t
                rotate(t * 300f + it * 25f, at) { drawRect(listOf(Color.White, Pink, Gold)[it % 3], at, Size(w * .025f * (1f - t), w * .025f * (1f - t)), alpha = 1f - t * .5f) }
            }
        }
        if (!silence) DiscoWords(cue, inside > .5f, if (effects) now else Long.MAX_VALUE, energy,
            Modifier.align(BiasAlignment(0f, if (inside > .5f) -.05f else .22f)))
        Column(Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(start = 28.dp, end = 28.dp, bottom = 22.dp)
            .background(Night.copy(alpha = .9f), RoundedCornerShape(24.dp)).border(1.5.dp, Brush.horizontalGradient(listOf(Violet, Gold, Pink)), RoundedCornerShape(24.dp))
            .padding(horizontal = 22.dp, vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = Color.White, maxLines = 1, modifier = Modifier.titleMarquee().testTag("immersive_title"))
            Text(artist, style = MaterialTheme.typography.bodySmall, color = Gold, maxLines = 1)
        }
    }
}

/** Verses: neon words that stay dark until the light reaches them. Chorus: giant chrome. */
@Composable
private fun DiscoWords(cue: Cue, chrome: Boolean, now: Long, energy: Float, modifier: Modifier) {
    val words = remember(cue) { Regex("\\S+").findAll(cue.text).toList() }
    val font = remember { FontFamily(Font(R.font.audiowide)) }
    val line = cue.line ?: return
    val span = (((line.endMs ?: (line.timeMs + 3500L)) - line.timeMs) * .7f).coerceIn(300f, 3500f)
    val offset = line.text.indexOf(cue.text)
    val base = when { cue.text.length <= 18 -> 46; cue.text.length <= 32 -> 37; cue.text.length <= 55 -> 29; else -> 23 } * (if (chrome) 1.25f else 1f)
    val longest = words.maxOfOrNull { it.value.length } ?: 1
    val px = min(base, (LocalConfiguration.current.screenWidthDp - 56) / (longest * .86f))
    FlowRow(modifier.fillMaxWidth().padding(horizontal = 22.dp), horizontalArrangement = Arrangement.Center) {
        words.forEachIndexed { i, word ->
            val start = line.words.firstOrNull { word.range.first + offset < it.endChar && word.range.last + offset >= it.startChar }?.startMs
                ?: (line.timeMs + (span * word.range.first / cue.text.length).toLong())
            val since = if (now == Long.MAX_VALUE) 90000f else (now - start).toFloat()
            val hue = listOf(Pink, Violet, Gold)[i % 3]
            val look = TextStyle(fontFamily = font, fontSize = px.sp, lineHeight = (px * 1.45f).sp)
            Box(Modifier.padding(horizontal = 6.dp).graphicsLayer {
                val pop = 1f - smooth(since / 280f)
                if (chrome) { alpha = smooth(since / 160f); scaleX = 1f + pop * .8f + energy * .05f; scaleY = scaleX }
                else { scaleX = 1f + (if (since >= 0f) pop * .15f else 0f); scaleY = scaleX }
            }) {
                val value = if (chrome) word.value.uppercase() else word.value
                if (chrome) {
                    Text(value, style = look.copy(color = Night, drawStyle = Stroke(width = 16f, join = StrokeJoin.Round), shadow = Shadow(hue, Offset.Zero, 36f)))
                    Text(value, style = look.copy(brush = Brush.verticalGradient(listOf(Color.White, Color(0xFFFFBEEB), Color(0xFF7828BE), Color(0xFFFFDC6E), Color(0xFFE6A028)))))
                } else if (since < 0f) {
                    Text(value, style = look.copy(color = Color(0xFF64468C)))
                } else {
                    Text(value, style = look.copy(color = hue, drawStyle = Stroke(width = 9f, join = StrokeJoin.Round), shadow = Shadow(hue, Offset.Zero, 34f)))
                    Text(value, style = look.copy(color = Color.White))
                }
            }
        }
    }
}
