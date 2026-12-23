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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.text.*
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.Typeface
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.*
import coil.compose.AsyncImage
import com.gagmusic.app.playback.AudioTap
import com.gagmusic.app.R
import com.gagmusic.app.data.LyricLine
import com.gagmusic.app.ui.theme.LocalEffects
import kotlin.math.*

private val Night = Color(0xFF120800)
private val Gold = Color(0xFFD4A017)
private val Cream = Color(0xFFFFF3E0)
private val DryInk = Color(0xFF3B1606)
private val WetInk = Color(0xFFB34A00)

private fun DrawScope.art(image: ImageBitmap, x: Float, y: Float, width: Float, alpha: Float = 1f, height: Float = width * image.height / image.width) {
    drawImage(image, dstOffset = IntOffset(x.toInt(), y.toInt()), dstSize = IntSize(width.toInt(), height.toInt()), alpha = alpha.coerceIn(0f, 1f))
}

private fun DrawScope.diamond(c: Offset, r: Float, color: Color) {
    drawPath(Path().apply { moveTo(c.x, c.y - r); lineTo(c.x + r * .65f, c.y); lineTo(c.x, c.y + r); lineTo(c.x - r * .65f, c.y); close() }, color)
}

/** A continuous woven band: two gold threads around touching diamonds. */
private fun DrawScope.frieze(x: Float, r: Float, alpha: Float) {
    repeat(2) { drawRect(Gold.copy(alpha = alpha * .7f), Offset(x + (if (it == 0) -r else r) - 1.5f, 0f), Size(3f, size.height)) }
    var y = 0f
    var i = 0
    while (y < size.height + r) {
        diamond(Offset(x, y), r, (if (i++ % 2 == 0) Gold else Color(0xFF2D5A27)).copy(alpha = alpha))
        y += r * 2f
    }
}

/** Teardrop flame; stacked translucent layers give it soft edges. */
private fun DrawScope.flame(base: Offset, tall: Float, sway: Float) {
    fun drop(scale: Float, color: Color) {
        val height = tall * scale
        val half = height * .3f
        val bottom = base.y + height * .08f
        drawPath(Path().apply {
            moveTo(base.x + sway * scale, bottom - height)
            cubicTo(base.x + half * .3f, bottom - height * .65f, base.x + half, bottom - height * .45f, base.x + half, bottom - height * .25f)
            cubicTo(base.x + half, bottom + height * .08f, base.x - half, bottom + height * .08f, base.x - half, bottom - height * .25f)
            cubicTo(base.x - half, bottom - height * .45f, base.x - half * .3f, bottom - height * .65f, base.x + sway * scale, bottom - height)
            close()
        }, color)
    }
    drop(1.3f, Color(0x22FF6A00))
    drop(1.12f, Color(0x55FF7A10))
    drop(.95f, Color(0xCCFF8C1A))
    drop(.7f, Color(0xDDFFC24A))
    drop(.42f, Cream)
}

/** African Confessions: the queen confides in verses on a scroll; the chorus is the coronation. */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
@Composable
internal fun AfricanScene(artwork: String, title: String, artist: String, lines: List<LyricLine>, active: Int, now: Long, onReveal: () -> Unit) {
    val scroll = ImageBitmap.imageResource(R.drawable.african_scroll)
    val pen = ImageBitmap.imageResource(R.drawable.african_pen)
    val lamp = ImageBitmap.imageResource(R.drawable.african_lamp)
    val seal = ImageBitmap.imageResource(R.drawable.african_seal)
    val crown = ImageBitmap.imageResource(R.drawable.african_crown)
    val throne = ImageBitmap.imageResource(R.drawable.african_throne)
    val column = ImageBitmap.imageResource(R.drawable.african_column)
    val door = ImageBitmap.imageResource(R.drawable.african_door)
    DisposableEffect(Unit) { angelImmersive = true; onDispose { angelImmersive = false } }
    val effects = LocalEffects.current
    val line = lines.getOrNull(active)
    val text = line?.text?.trim().orEmpty()
    val chorus = isChorus(lines, active)
    var first = active
    while (first > 0 && isChorus(lines, first - 1) == chorus) first--
    val elapsed = if (effects) (now - (lines.getOrNull(first)?.timeMs ?: 0L)).toFloat() else 5000f
    val energy = if (effects) AudioTap.energy else 0f
    val time = if (effects) now / 1000f else 0f
    val following = lines.getOrNull(active + 1)
    // The wax seal is stamped just before the chorus, then splits open.
    val stamp = if (effects && !chorus && following != null && isChorus(lines, active + 1)) (1f - (following.timeMs - now) / 700f).coerceIn(0f, 1f) else 0f
    val split = if (chorus) (elapsed / 550f).coerceIn(0f, 1f) else 1f
    val opening = if (chorus) ((elapsed - 400f) / 1000f).coerceIn(0f, 1f) else 1f
    val back = if (!chorus && first > 0) (elapsed / 800f).coerceIn(0f, 1f) else 1f

    // Word timing: real word stamps when present, otherwise spread over the line.
    val nextAt = following?.timeMs ?: line?.endMs ?: ((line?.timeMs ?: 0L) + 4000L)
    val span = ((nextAt - (line?.timeMs ?: 0L)) * .7f).coerceIn(300f, 4000f)
    val words = Regex("\\S+").findAll(text).toList()
    val offset = line?.text?.indexOf(text) ?: 0
    val timing = words.map { word ->
        val real = line?.words?.firstOrNull { word.range.first + offset < it.endChar && word.range.last + offset >= it.startChar }
        val start = (real?.startMs ?: ((line?.timeMs ?: 0L) + (span * word.range.first / text.length).toLong()))
        start to (span * (word.value.length + 1) / text.length).coerceAtLeast(120f)
    }
    val measurer = rememberTextMeasurer()
    val font = MaterialTheme.typography.titleLarge.fontFamily
    val context = LocalContext.current
    val hand = remember { FontFamily(Typeface(android.graphics.Typeface.createFromAsset(context.assets, "scene-fonts/kalam.ttf"))) }
    val inkSize = when { text.length <= 18 -> 40; text.length <= 32 -> 34; text.length <= 55 -> 28; else -> 23 }

    Box(Modifier.fillMaxSize().testTag("immersive_lyrics").clickable(onClick = onReveal)) {
        Canvas(Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            drawRect(Brush.verticalGradient(listOf(Night, Color(0xFF3A1606), Night)))
            if (chorus) {
                val glow = w * (.75f + energy * .2f)
                drawCircle(Brush.radialGradient(listOf(Gold.copy(alpha = .55f), Color.Transparent), Offset(w / 2, h * .45f), glow), glow, Offset(w / 2, h * .45f))
                art(throne, w * .17f, h - w * .66f * throne.height / throne.width, w * .66f, .9f)
                // Columns light up one after the other: left, then right.
                repeat(2) {
                    val lit = ((elapsed - 800f - it * 350f) / 400f).coerceIn(.25f, 1f)
                    art(column, if (it == 0) -w * .03f else w * .85f, h * .12f, w * .18f, lit, h * .86f)
                }
                val down = 1f - (1f - opening).pow(3)
                art(crown, w * .25f, -h * .2f + down * h * .37f + sin(time * 1.6f) * h * .005f, w * .5f, down)
                repeat(28) {
                    val y = h - ((it * .137f + time * (.03f + it % 4 * .012f)) % 1f) * h
                    diamond(Offset((it * .381f % 1f) * w, y), w * (.006f + it % 3 * .004f) * (1f + energy), Gold.copy(alpha = .7f))
                }
                // Palace doors swing apart (the right leaf is a mirror of the left one).
                if (opening < 1f) {
                    val slide = opening * opening * (3f - 2f * opening) * w * .52f
                    art(door, -slide, 0f, w / 2 + 1f, 1f, h)
                    scale(-1f, 1f, Offset(w / 2, h / 2)) { art(door, -slide, 0f, w / 2 + 1f, 1f, h) }
                }
            } else {
                repeat(2) { frieze(if (it == 0) w * .03f else w * .97f, w * .018f, .75f + energy * .25f) }
                if (text.isNotEmpty()) {
                    val paperW = w * .96f
                    val paperH = min(h * .72f, paperW * scroll.height / scroll.width)
                    val top = h * .15f
                    art(scroll, w * .02f, top, paperW, 1f, paperH)
                    val layout = measurer.measure(AnnotatedString(text),
                        TextStyle(fontFamily = hand, fontSize = inkSize.sp, lineHeight = (inkSize * 1.55f).sp, textAlign = TextAlign.Center),
                        constraints = Constraints.fixedWidth((paperW * .58f).toInt()))
                    val at = Offset(w * .02f + paperW * .21f, top + (paperH - layout.size.height) / 2)
                    var written = 0f
                    var current = -1
                    words.forEachIndexed { i, word ->
                        val t = if (effects) ((now - timing[i].first) / timing[i].second).coerceIn(0f, 1f) else 1f
                        if (t > 0f) { written = word.range.first + t * word.value.length; current = if (t < 1f) i else -1 }
                    }
                    val index = written.toInt().coerceIn(0, text.length)
                    val row = layout.getLineForOffset(index)
                    val from = layout.getHorizontalPosition(index, true)
                    val to = if (index < text.length && layout.getLineForOffset(index + 1) == row) layout.getHorizontalPosition(index + 1, true) else from
                    val x = from + (to - from) * (written - index)
                    fun ink(left: Float, up: Float, right: Float, down: Float, color: Color) {
                        clipRect(at.x + left, at.y + up, at.x + right, at.y + down) { drawText(layout, color, at) }
                    }
                    if (written > 0f) {
                        val up = layout.getLineTop(row)
                        val down = layout.getLineBottom(row)
                        ink(0f, 0f, layout.size.width.toFloat(), up, DryInk)
                        ink(0f, up, x, down, DryInk)
                        // The word being sung is still wet.
                        if (current >= 0 && layout.getLineForOffset(words[current].range.first) == row)
                            ink(layout.getHorizontalPosition(words[current].range.first, true), up, x, down, WetInk)
                        val penW = w * .24f
                        if (effects && current >= 0) art(pen, at.x + x, at.y + down - (down - up) * .3f - penW * pen.height / pen.width, penW)
                    }
                }
                // Oil lamp, its flame breathing with the music.
                val lampW = w * .32f
                val lampY = h - lampW * lamp.height / lamp.width - h * .025f
                art(lamp, w * .04f, lampY, lampW)
                val wick = Offset(w * .04f + lampW * .97f, lampY + lampW * lamp.height / lamp.width * .12f)
                val tall = w * .07f * (1f + energy * .3f + sin(time * 11f) * .05f)
                drawCircle(Brush.radialGradient(listOf(Color(0x55FFB347), Color.Transparent), wick, w * .3f), w * .3f, wick)
                flame(wick, tall, sin(time * 7f) * tall * .08f)
            }
            // Return to the verse: a diagonal wave of diamonds folds away.
            if (back < 1f) repeat(8) { col ->
                repeat(16) { r ->
                    val cell = w / 7f
                    val gone = (back * 1.8f - (col + r) / 26f).coerceIn(0f, 1f)
                    diamond(Offset(col * cell, r * cell), cell * .9f * (1f - gone), if ((col + r) % 2 == 0) Color(0xFFC4622D) else Color(0xFF2D5A27))
                }
            }
            val sealW = w * .6f
            if (stamp > 0f) {
                val s = sealW * (1.6f - .6f * stamp)
                art(seal, (w - s) / 2, (h - s) / 2, s, stamp * 2f)
            }
            if (chorus && split < 1f) repeat(2) { half ->
                val side = if (half == 0) -1f else 1f
                translate(side * split * w * .6f, side * split * h * .25f) {
                    clipPath(Path().apply {
                        val x = if (half == 0) 0f else w
                        val y = if (half == 0) 0f else h
                        moveTo(x, y); lineTo(w * .8f, h * .3f); lineTo(w * .2f, h * .7f); close()
                    }) { art(seal, (w - sealW) / 2, (h - sealW) / 2, sealW) }
                }
            }
        }
        // No words to sing: the whole seal turns slowly, the cover sits below it.
        if (text.isEmpty()) {
            Canvas(Modifier.align(BiasAlignment(0f, -.35f)).fillMaxWidth(.98f).aspectRatio(1f)) { rotate(time * 8f) { art(seal, 0f, 0f, size.width) } }
            AsyncImage(artwork, null, Modifier.align(BiasAlignment(0f, .55f)).fillMaxWidth(.42f).aspectRatio(1f)
                .clip(CircleShape).border(3.dp, Gold, CircleShape), contentScale = ContentScale.Crop)
        }
        if (chorus && text.isNotEmpty()) {
            val base = when { text.length <= 18 -> 58; text.length <= 32 -> 48; text.length <= 55 -> 37; else -> 29 }
            FlowRow(Modifier.align(Alignment.Center).fillMaxWidth().padding(horizontal = 44.dp)
                .background(Brush.radialGradient(listOf(Night.copy(alpha = .8f), Color.Transparent))).padding(vertical = 30.dp),
                horizontalArrangement = Arrangement.Center) {
                words.forEachIndexed { i, word ->
                    val t = if (effects) ((now - timing[i].first) / 260f).coerceIn(0f, 1f) else 1f
                    val size = if (word.value.length > 7) base * 7 / word.value.length.coerceAtMost(15) else base
                    Text(word.value.uppercase(), style = TextStyle(brush = Brush.verticalGradient(listOf(Cream, Color(0xFFFFD770), Gold)),
                        fontFamily = font, fontSize = size.sp, lineHeight = (size * 1.35f).sp,
                        shadow = Shadow(Color.Black, Offset(3f, 5f), 8f)),
                        modifier = Modifier.padding(horizontal = 5.dp).graphicsLayer {
                            alpha = t * opening.coerceAtLeast(0f)
                            scaleX = 1f + (1f - t) * .5f + energy * .05f
                            scaleY = scaleX
                        })
                }
            }
        }
        Column(Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(top = 8.dp, start = 16.dp, end = 16.dp)
            .background(Night.copy(alpha = .9f), RoundedCornerShape(8.dp)).border(1.5.dp, Gold, RoundedCornerShape(8.dp))
            .padding(horizontal = 18.dp, vertical = 6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = Cream, maxLines = 1, modifier = Modifier.testTag("immersive_title"))
            Text(artist, style = MaterialTheme.typography.bodySmall, color = Gold, maxLines = 1)
        }
    }
}
