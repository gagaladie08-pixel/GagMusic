@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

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
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.text.*
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.gagmusic.app.R
import com.gagmusic.app.data.LyricLine
import com.gagmusic.app.playback.AudioTap
import com.gagmusic.app.ui.theme.LocalEffects
import kotlin.math.*
import kotlin.random.Random

private val Ink = Color(0xFF8E1650)

private fun DrawScope.picture(image: ImageBitmap, x: Float, y: Float, width: Float, alpha: Float = 1f) {
    drawImage(image, dstOffset = IntOffset(x.toInt(), y.toInt()),
        dstSize = IntSize(width.toInt(), (width * image.height / image.width).toInt()), alpha = alpha.coerceIn(0f, 1f))
}

/** Cloud Nine: verses are written in a fluffy diary, the chorus happens above the clouds. */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
@Composable
internal fun CloudScene(title: String, artist: String, lines: List<LyricLine>, active: Int, now: Long, onReveal: () -> Unit) {
    val book = ImageBitmap.imageResource(R.drawable.cloud_book)
    val puff = ImageBitmap.imageResource(R.drawable.cloud_puff)
    val heart = ImageBitmap.imageResource(R.drawable.cloud_heart)
    val butterfly = ImageBitmap.imageResource(R.drawable.cloud_butterfly)
    val gloss = ImageBitmap.imageResource(R.drawable.cloud_gloss)
    DisposableEffect(Unit) { angelImmersive = true; onDispose { angelImmersive = false } }
    val effects = LocalEffects.current
    val line = lines.getOrNull(active)
    val chorus = isChorus(lines, active)
    var first = active
    while (first > 0 && isChorus(lines, first - 1) == chorus) first--
    val section = if (effects) ((now - (lines.getOrNull(first)?.timeMs ?: 0L)) / 900f).coerceIn(0f, 1f) else 1f
    val turn = if (effects && line != null) ((now - line.timeMs) / 350f).coerceIn(0f, 1f) else 1f
    val energy = if (effects) AudioTap.energy else 0f
    val time = if (effects) now / 1000f else 0f
    var pen by remember(active) { mutableStateOf<Offset?>(null) }
    val width = LocalConfiguration.current.screenWidthDp
    Box(Modifier.fillMaxSize().testTag("immersive_lyrics").clickable(onClick = onReveal)) {
        Canvas(Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            val eased = 1f - (1f - section).pow(3)
            val sky = if (chorus) eased else 1f - eased
            drawRect(Brush.verticalGradient(listOf(Color(0x66B9A7E8), Color(0x77F4A9C8), Color(0x99FBD3E2))))
            val drift = sin(time * .35f) * w * .05f
            picture(puff, -w * .5f + drift, h * .08f, w * 1.1f, .75f)
            picture(puff, w * .4f - drift, h * .02f, w * .9f, .6f)
            // In the verses the diary floats down; for the chorus it takes off.
            val bookWidth = w * .96f
            val lift = if (chorus) eased * h * 1.1f else (1f - eased) * h
            val top = h * .22f - lift + sin(time * 1.3f) * h * .006f
            picture(book, w * .02f, top, bookWidth)
            if (!chorus && turn < 1f) {
                val page = bookWidth * .74f * (1f - turn)
                val tall = bookWidth * book.height / book.width * .9f
                drawRect(Color(0xFFFBF0DA), Offset(w * .02f + bookWidth * .13f, top + tall * .06f), Size(page, tall))
                drawRect(Color(0x33000000), Offset(w * .02f + bookWidth * .13f + page, top + tall * .06f), Size(w * .02f, tall))
            }
            // Cloud floor, rising higher in the chorus.
            picture(puff, -w * .25f - drift, h * (.86f - .14f * sky), w * 1.5f)
            picture(puff, -w * .1f + drift * 1.5f, h * (.93f - .1f * sky), w * 1.35f)
            if (chorus) {
                val random = Random(8)
                repeat(9) {
                    val s = w * (.09f + random.nextFloat() * .13f) * (1f + energy * .25f)
                    val y = h * 1.1f - ((random.nextFloat() + time * (.05f + random.nextFloat() * .07f)) % 1f) * h * 1.2f
                    val x = random.nextFloat() * (w - s) + sin(time + it) * w * .05f
                    rotate(sin(time * 1.6f + it) * 14f, Offset(x + s / 2, y + s / 2)) { picture(heart, x, y, s, eased) }
                }
                repeat(5) {
                    val s = w * (.15f + .025f * it)
                    val cx = w / 2 + cos(time * (.5f + it * .09f) + it * 1.3f) * w * .4f
                    val cy = h * (.2f + .15f * it) + sin(time * 1.4f + it) * h * .04f
                    // Both wings fold toward the body.
                    val beat = .35f + .65f * abs(cos(time * (6f + it) + it))
                    rotate(sin(time + it) * 18f, Offset(cx, cy)) {
                        scale(beat, 1f, Offset(cx, cy)) { picture(butterfly, cx - s / 2, cy - s / 3, s, eased) }
                    }
                }
            }
        }
        Column(Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(top = 8.dp)
            .background(Color.White.copy(alpha = .85f), RoundedCornerShape(50)).padding(horizontal = 22.dp, vertical = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = Ink, maxLines = 1,
                modifier = Modifier.testTag("immersive_title"))
            Text(artist, style = MaterialTheme.typography.bodySmall, color = Ink.copy(alpha = .75f), maxLines = 1)
        }
        if (line == null || line.text.isBlank()) return@Box
        val words = Regex("\\S+").findAll(line.text).toList()
        val next = lines.getOrNull(active + 1)?.timeMs ?: line.endMs ?: (line.timeMs + 4000L)
        val span = ((next - line.timeMs) * .7f).coerceIn(300f, 4000f)
        val base = when { line.text.length <= 18 -> 50; line.text.length <= 32 -> 40; line.text.length <= 50 -> 33; else -> 27 }
        FlowRow(Modifier.align(Alignment.Center).fillMaxWidth()
            .padding(start = (width * if (chorus) .06f else .19f).dp, end = (width * if (chorus) .06f else .14f).dp),
            horizontalArrangement = Arrangement.Center) {
            words.forEachIndexed { index, word ->
                val real = line.words.firstOrNull { word.range.first < it.endChar && word.range.last >= it.startChar }
                val start = (real?.startMs ?: (line.timeMs + (span * word.range.first / line.text.length).toLong()))
                    .coerceIn(line.timeMs, line.timeMs + span.toLong())
                val length = (span * (word.value.length + 1) / line.text.length).coerceAtLeast(120f)
                val written = if (effects) ((now - start) / length).coerceIn(0f, 1f) else 1f
                val size = if (word.value.length > 7) base * 7 / word.value.length.coerceAtMost(15) else base
                val style = TextStyle(fontFamily = if (chorus) MaterialTheme.typography.titleLarge.fontFamily else FontFamily.Cursive,
                    fontWeight = FontWeight.Black, fontSize = size.sp, lineHeight = (size * 1.3f).sp, textAlign = TextAlign.Center)
                if (!chorus) {
                    // Handwriting: letters appear one after the other and the gloss follows.
                    val count = ceil(written * word.value.length).toInt()
                    val ink = buildAnnotatedString {
                        append(word.value.take(count))
                        withStyle(SpanStyle(color = Ink.copy(alpha = .12f))) { append(word.value.drop(count)) }
                    }
                    Text(ink, style = style.copy(color = Ink), modifier = Modifier.padding(horizontal = 4.dp)
                        .onGloballyPositioned {
                            if (written > 0f && written < 1f) {
                                pen = it.positionInRoot() + Offset(it.size.width * written, it.size.height * .7f)
                            }
                        })
                } else {
                    val shown = word.value.uppercase()
                    Box(Modifier.padding(horizontal = 5.dp).graphicsLayer {
                        alpha = if (written > 0f) 1f else .25f
                        val pop = 1f + sin((written * 2f).coerceAtMost(1f) * PI.toFloat()) * .25f + energy * .06f
                        scaleX = pop
                        scaleY = pop
                        translationY = sin(time * 2f + index) * 6f
                    }) {
                        Text(shown, style = style.copy(color = Ink, drawStyle = Stroke(14f, join = StrokeJoin.Round)))
                        Text(shown, style = style.copy(color = Color.White))
                    }
                }
            }
        }
        val tip = pen
        if (!chorus && tip != null) Canvas(Modifier.fillMaxSize()) {
            val glossWidth = size.width * .13f
            val glossHeight = glossWidth * gloss.height / gloss.width
            picture(gloss, tip.x - glossWidth * .1f, tip.y - glossHeight * .96f, glossWidth)
        }
    }
}
