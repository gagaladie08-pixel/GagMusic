@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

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
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.*
import coil.compose.AsyncImage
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

private fun DrawScope.cover(image: ImageBitmap, alpha: Float, zoom: Float) {
    if (alpha <= 0f) return
    val s = max(size.width / image.width, size.height / image.height) * zoom
    drawImage(image, dstOffset = IntOffset(((size.width - image.width * s) / 2).toInt(), ((size.height - image.height * s) / 2).toInt()),
        dstSize = IntSize((image.width * s).toInt(), (image.height * s).toInt()), alpha = alpha.coerceAtMost(1f))
}

private fun DrawScope.sprite(image: ImageBitmap, x: Float, y: Float, width: Float, alpha: Float = 1f) {
    drawImage(image, dstOffset = IntOffset(x.toInt(), y.toInt()), dstSize = IntSize(width.toInt(), (width * image.height / image.width).toInt()), alpha = alpha.coerceIn(0f, 1f))
}

/** Neon Disco: the roller rink by night, in seven moments. */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
@Composable
internal fun DiscoScene(artwork: String, title: String, artist: String, lines: List<LyricLine>, active: Int, now: Long, onReveal: () -> Unit) {
    val room = ImageBitmap.imageResource(R.drawable.disco_room)
    val floor = ImageBitmap.imageResource(R.drawable.disco_floor)
    val ball = ImageBitmap.imageResource(R.drawable.disco_ball)
    val skate = ImageBitmap.imageResource(R.drawable.disco_skate)
    val vinyl = ImageBitmap.imageResource(R.drawable.disco_vinyl)
    DisposableEffect(Unit) { angelImmersive = true; onDispose { angelImmersive = false } }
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
    val sectionAge = if (effects) (now - cues[first].start).toFloat() else 9000f
    val wasChorus = first > 0 && cues[first - 1].chorus
    val choruses = (0..index).count { cues[it].chorus && !cues[it - 1].chorus }
    val laterChorus = cues.drop(index + 1).firstOrNull { it.chorus }
    // Time left before the next chorus begins (drives the ball and the blackout).
    val lead = if (!cue.chorus && laterChorus != null) (laterChorus.start - now).toFloat() else Float.MAX_VALUE
    val intro = cues.take(index + 1).all { it.text.isEmpty() }
    val outro = cue.text.isEmpty() && !intro && index == cues.lastIndex
    val bridge = !cue.chorus && choruses >= 2 && laterChorus != null
    val lastChorus = cue.chorus && cues.drop(index + 1).dropWhile { it.chorus }.none { it.chorus }

    // Every weight below is a continuous function of the song time: no jump between moments.
    val floorMix = when { !effects -> if (cue.chorus) 1f else 0f; cue.chorus -> if (wasChorus) 1f else smooth(sectionAge / 500f); wasChorus -> 1f - smooth(sectionAge / 900f); else -> 0f }
    val drop = when { !effects -> floorMix; cue.chorus -> 1f; wasChorus -> 1f - smooth(sectionAge / 900f); else -> smooth((4200f - lead) / 2600f) }
    val black = when { !effects -> 0f; cue.chorus && !wasChorus -> 1f - smooth(sectionAge / 450f); else -> smooth((500f - lead) / 400f) }
    val silence = cue.text.isEmpty()
    val disc = when {
        !effects -> if (silence) 1f else 0f
        silence -> smooth(age / 700f)
        previous != null && previous.text.isEmpty() -> 1f - smooth(age / 550f)
        else -> 0f
    }
    val lightsOut = if (outro) smooth((age - 4000f) / 5000f) * .7f else 0f

    Box(Modifier.fillMaxSize().testTag("immersive_lyrics").clickable(onClick = onReveal)) {
        Canvas(Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            drawRect(Night)
            val breathe = 1.02f + sin(time * .35f) * .02f + smooth((4200f - lead) / 4200f) * .1f
            cover(room, 1f, breathe)
            cover(floor, floorMix, 1.02f + energy * .03f)
            // Neon tubes of the hall light up one after the other.
            if (intro && effects) repeat(3) {
                val on = smooth((now - 300f - it * 550f) / 300f)
                drawRect(Night.copy(alpha = .8f * (1f - on)), Offset(0f, h * it / 3f), Size(w, h / 3f + 1f))
            }
            drawRect(Night.copy(alpha = if (cue.chorus) .18f else .34f))
            // Where the painted ball used to hang, matched to the cropped picture.
            val s = max(w / room.width, h / room.height)
            val restX = w / 2f
            val restY = (h - room.height * s) / 2f + 232f * s
            val ballW = 280f * s + (w * .56f - 280f * s) * drop
            val cx = restX + sin(time * 1.3f) * w * .012f * (if (outro) 1f - smooth(age / 5000f) else 1f)
            val cy = restY + (h * .2f - restY) * drop
            if (floorMix > 0f) repeat(12) {
                val angle = it * PI.toFloat() / 6f + time * .35f
                val far = h * 1.1f
                drawPath(Path().apply {
                    moveTo(cx, cy)
                    lineTo(cx + cos(angle - .045f) * far, cy + sin(angle - .045f) * far)
                    lineTo(cx + cos(angle + .045f) * far, cy + sin(angle + .045f) * far)
                    close()
                }, listOf(Violet, Gold, Pink)[it % 3], alpha = floorMix * (.08f + energy * .16f), blendMode = BlendMode.Plus)
            }
            val scale = ballW / ball.width
            // The sphere's centre sits 0.70 of the way down the cut-out; the chain reaches upwards.
            val ballY = cy - ball.height * scale * .71f
            drawLine(Color(0xFF9A8FB0), Offset(cx, 0f), Offset(cx, max(0f, ballY + 4f)), w * .008f)
            sprite(ball, cx - ballW / 2f, ballY, ballW)
            drawCircle(Brush.radialGradient(listOf(Color.White.copy(alpha = .18f + energy * .3f), Color.Transparent), Offset(cx, cy), ballW), ballW, Offset(cx, cy), blendMode = BlendMode.Plus)
            repeat(if (cue.chorus) 46 else if (bridge) 30 else 14) {
                val speed = if (bridge) .012f else .035f
                val x = ((it * .618f + sin(time * speed * 3f + it) * .04f) % 1f) * w
                val y = ((it * .377f + time * speed * (1 + it % 3)) % 1f) * h
                val glint = .5f + .5f * sin(time * 3f + it * 2.1f)
                drawCircle(listOf(Color.White, Gold, Pink)[it % 3].copy(alpha = glint * .7f), w * (.003f + (it % 4) * .0014f), Offset(x, y))
            }
            if (lastChorus) repeat(60) {
                val fall = (it * .137f + time * (.1f + it % 5 * .018f)) % 1f
                val x = ((it * .271f) % 1f) * w + sin(time * 2f + it) * w * .03f
                rotate(time * 140f + it * 40f, Offset(x, fall * h)) {
                    drawRect(if (it % 3 == 0) Pink else Gold, Offset(x, fall * h), Size(w * .018f, w * .008f), alpha = floorMix)
                }
            }
            // First verses: a skate crosses the rink along with each line.
            if (!cue.chorus && !silence && choruses == 0 && effects) {
                val length = ((cues.getOrNull(index + 1)?.start ?: (cue.start + 4000L)) - cue.start).coerceIn(1200L, 6000L)
                val p = (age / length).coerceIn(0f, 1f)
                val toRight = index % 2 == 0
                val wide = w * .34f
                val x = -wide + (w + wide) * (if (toRight) p else 1f - p)
                val y = h * .74f + sin(age / 90f) * h * .003f
                repeat(5) { drawLine(Pink.copy(alpha = .35f - it * .06f), Offset(x + wide / 2, y + wide * (.9f + it * .03f)), Offset(x + wide / 2 - (if (toRight) 1 else -1) * w * (.2f + it * .06f), y + wide * (.9f + it * .03f)), w * .006f, StrokeCap.Round) }
                scale(if (toRight) 1f else -1f, 1f, Offset(x + wide / 2, y)) {
                    rotate(sin(age / 260f) * 4f, Offset(x + wide / 2, y + wide)) { sprite(skate, x, y, wide, smooth((now - cue.start) / 200f)) }
                }
            }
        }
        // The record carries the track's cover; it spins in during silences and rolls away when singing starts.
        if (disc > 0f) Box(Modifier.align(BiasAlignment(0f, .28f)).fillMaxWidth(.82f).aspectRatio(1f).graphicsLayer {
            alpha = disc
            scaleX = .55f + .45f * disc
            scaleY = scaleX
            translationX = (1f - disc) * size.width * (if (silence) -.7f else .9f)
            rotationZ = (now % 7200L) / 20f
        }, contentAlignment = Alignment.Center) {
            Canvas(Modifier.fillMaxSize()) { sprite(vinyl, 0f, 0f, size.width) }
            AsyncImage(artwork, null, Modifier.fillMaxSize(.45f).clip(CircleShape).border(3.dp, Gold, CircleShape), contentScale = ContentScale.Crop)
            Canvas(Modifier.size(12.dp)) { drawCircle(Night) }
        }
        val style = when { cue.chorus -> 2; bridge -> 3; choruses == 0 -> 0; else -> 1 }
        // The line that just ended leaves while the new one arrives.
        if (effects && previous != null && previous.text.isNotEmpty() && age < 320f) {
            val gone = smooth(age / 320f)
            DiscoWords(previous, if (previous.chorus) 2 else style, 100000f, 0L, 0f, index - 1, Modifier.align(Alignment.Center).graphicsLayer {
                alpha = 1f - gone
                translationY = -gone * size.height * .5f
                scaleX = 1f - gone * .15f
                scaleY = scaleX
            })
        }
        if (!silence) DiscoWords(cue, style, age, now, energy, index, Modifier.align(Alignment.Center))
        Canvas(Modifier.fillMaxSize()) { drawRect(Color.Black, alpha = max(black, lightsOut)) }
        Column(Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(start = 28.dp, end = 28.dp, bottom = 22.dp)
            .background(Night.copy(alpha = .88f), RoundedCornerShape(24.dp)).border(1.5.dp, Brush.horizontalGradient(listOf(Violet, Gold, Pink)), RoundedCornerShape(24.dp))
            .padding(horizontal = 22.dp, vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = Color.White, maxLines = 1, modifier = Modifier.titleMarquee().testTag("immersive_title"))
            Text(artist, style = MaterialTheme.typography.bodySmall, color = Gold, maxLines = 1)
        }
    }
}

/** style: 0 skating words, 1 stacked neon signs, 2 chrome chorus, 3 slow dance. */
@Composable
private fun DiscoWords(cue: Cue, style: Int, age: Float, now: Long, energy: Float, index: Int, modifier: Modifier) {
    val words = remember(cue) { Regex("\\S+").findAll(cue.text).toList() }
    val font = remember { FontFamily(Font(R.font.audiowide)) }
    val line = cue.line ?: return
    val span = (((line.endMs ?: (line.timeMs + 3500L)) - line.timeMs) * .7f).coerceIn(300f, 3500f)
    val offset = line.text.indexOf(cue.text)
    val base = when { cue.text.length <= 18 -> 46; cue.text.length <= 32 -> 37; cue.text.length <= 55 -> 29; else -> 23 } + if (style == 2) 6 else 0
    // The longest word must fit on one row.
    val longest = words.maxOfOrNull { it.value.length } ?: 1
    val px = min(base.toFloat(), (LocalConfiguration.current.screenWidthDp - 56) / (longest * .86f))
    FlowRow(modifier.fillMaxWidth().padding(horizontal = 24.dp), horizontalArrangement = Arrangement.Center) {
        words.forEachIndexed { i, word ->
            val start = line.words.firstOrNull { word.range.first + offset < it.endChar && word.range.last + offset >= it.startChar }?.startMs
                ?: (line.timeMs + (span * word.range.first / cue.text.length).toLong())
            val since = if (age > 90000f || now == 0L) 90000f else (now - start).toFloat()
            val t = (since / 420f).coerceIn(0f, 1f)
            val hue = listOf(Pink, Violet, Gold)[(index + i).mod(3)]
            val text = if (style == 2) word.value.uppercase() else word.value
            val look = TextStyle(fontFamily = font, fontSize = px.sp, lineHeight = (px * 1.45f).sp)
            Box(Modifier.padding(horizontal = 6.dp, vertical = if (style == 1) 3.dp else 0.dp).graphicsLayer {
                val bounce = spring(t)
                val side = if ((index + i) % 2 == 0) -1f else 1f
                alpha = when (style) {
                    1 -> if (since < 0f) 0f else if (since < 260f && (since / 55f).toInt() % 2 == 1) .25f else 1f
                    3 -> smooth(since / 800f)
                    else -> smooth(since / 160f)
                }
                when (style) {
                    0 -> { translationX = (1f - bounce) * side * 420f; rotationZ = (1f - bounce) * side * -14f }
                    2 -> { scaleX = 1f + (1f - bounce) * .9f + energy * .06f; scaleY = scaleX; rotationZ = (1f - bounce) * side * 8f }
                    3 -> { translationY = (1f - smooth(since / 900f)) * 46f + sin((now + i * 300) / 700f) * 5f }
                }
            }) {
                when (style) {
                    2 -> {
                        Text(text, style = look.copy(color = Night, drawStyle = Stroke(width = 14f, join = StrokeJoin.Round), shadow = Shadow(hue, Offset.Zero, 34f)))
                        val shine = (now % 2400L) / 2400f * 900f - 200f
                        Text(text, style = look.copy(brush = Brush.linearGradient(listOf(Gold, Color.White, Pink, Color(0xFFD8D8F0), Gold),
                            start = Offset(shine - 220f, 0f), end = Offset(shine + 220f, 160f), tileMode = TileMode.Mirror)))
                    }
                    1 -> Text(text, style = look.copy(color = Color.White, shadow = Shadow(hue, Offset.Zero, 26f)),
                        modifier = Modifier.background(Night.copy(alpha = .72f), RoundedCornerShape(14.dp)).border(2.dp, hue, RoundedCornerShape(14.dp)).padding(horizontal = 10.dp, vertical = 2.dp))
                    else -> {
                        Text(text, style = look.copy(color = hue, drawStyle = Stroke(width = 9f, join = StrokeJoin.Round), shadow = Shadow(hue, Offset.Zero, 30f)))
                        Text(text, style = look.copy(color = Color.White))
                    }
                }
            }
        }
    }
}
