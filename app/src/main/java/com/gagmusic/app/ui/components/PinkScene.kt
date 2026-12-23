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
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.text.TextStyle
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

private val Hot = Color(0xFFD6107A)
private val Plum = Color(0xFF5A0A3C)

private fun DrawScope.sticker(image: ImageBitmap, centre: Offset, width: Float, alpha: Float = 1f) {
    val height = width * image.height / image.width
    drawImage(image, dstOffset = IntOffset((centre.x - width / 2).toInt(), (centre.y - height / 2).toInt()),
        dstSize = IntSize(width.toInt(), height.toInt()), alpha = alpha.coerceIn(0f, 1f))
}

/** Pink Y2K: verses arrive as texts on a flip phone, the chorus pops out of a gumball machine. */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
@Composable
internal fun PinkScene(title: String, artist: String, lines: List<LyricLine>, active: Int, now: Long, onReveal: () -> Unit) {
    val phone = ImageBitmap.imageResource(R.drawable.y2k_phone)
    val machine = ImageBitmap.imageResource(R.drawable.y2k_machine)
    val bubble = ImageBitmap.imageResource(R.drawable.y2k_bubble)
    val lolli = ImageBitmap.imageResource(R.drawable.y2k_lolli)
    val star = ImageBitmap.imageResource(R.drawable.y2k_star)
    DisposableEffect(Unit) { angelImmersive = true; onDispose { angelImmersive = false } }
    val effects = LocalEffects.current
    val line = lines.getOrNull(active)
    val chorus = isChorus(lines, active)
    var first = active
    while (first > 0 && isChorus(lines, first - 1) == chorus) first--
    val section = if (effects) ((now - (lines.getOrNull(first)?.timeMs ?: 0L)) / 800f).coerceIn(0f, 1f) else 1f
    val eased = 1f - (1f - section).pow(3)
    val following = lines.getOrNull(active + 1)
    val swelling = if (effects && following != null && isChorus(lines, active + 1) != chorus)
        (1f - (following.timeMs - now) / 450f).coerceIn(0f, 1f) else 0f
    val burst = if (effects && line != null && active > 0 && first == active) ((now - line.timeMs) / 500f).coerceIn(0f, 1f) else 1f
    val energy = if (effects) AudioTap.energy else 0f
    val time = if (effects) now / 1000f else 0f
    val font = MaterialTheme.typography.titleLarge.fontFamily
    val text = line?.text.orEmpty()
    val words = Regex("\\S+").findAll(text).toList()
    val next = following?.timeMs ?: line?.endMs ?: ((line?.timeMs ?: 0L) + 4000L)
    val span = ((next - (line?.timeMs ?: 0L)) * .7f).coerceIn(300f, 4000f)
    fun startOf(i: Int): Long {
        val word = words[i]
        val l = line ?: return 0L
        val real = l.words.firstOrNull { word.range.first < it.endChar && word.range.last >= it.startChar }
        return (real?.startMs ?: (l.timeMs + (span * word.range.first / text.length).toLong())).coerceIn(l.timeMs, l.timeMs + span.toLong())
    }
    BoxWithConstraints(Modifier.fillMaxSize().testTag("immersive_lyrics").clickable(onClick = onReveal)) {
        val wide = maxWidth
        val tall = maxHeight
        Canvas(Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            drawRect(Brush.verticalGradient(listOf(Color(0xCCB9D8FF), Color(0xCCFF9ED0), Color(0xE6FFC9E6))))
            // Stickers drifting at the sides.
            repeat(6) {
                val x = if (it % 2 == 0) w * .07f else w * .93f
                val y = h * (.16f + .15f * it) + sin(time * 1.3f + it) * h * .015f
                rotate(sin(time + it) * 18f, Offset(x, y)) {
                    sticker(if (it % 3 == 0) lolli else star, Offset(x, y), w * (.17f + .02f * (it % 3)) * (1f + energy * .2f))
                }
            }
            val random = Random(4)
            repeat(9) {
                val s = w * (.07f + random.nextFloat() * .12f)
                val y = h * 1.1f - ((random.nextFloat() + time * (.04f + random.nextFloat() * .06f)) % 1f) * h * 1.2f
                sticker(bubble, Offset(random.nextFloat() * w + sin(time + it) * w * .04f, y), s, .8f)
            }
            // The phone rises for a verse, snaps shut and drops away for the chorus.
            val phoneHeight = w * phone.height / phone.width
            val drop = if (chorus) eased * h * 1.3f else (1f - eased) * h
            val squash = if (chorus) 1f - .5f * sin((section * 3f).coerceAtMost(1f) * PI.toFloat()) else 1f
            if (!chorus || section < 1f) scale(1f, squash, Offset(w / 2, h * .2f + phoneHeight * .36f + drop)) {
                sticker(phone, Offset(w / 2, h * .2f - phoneHeight * .09f + phoneHeight / 2 + drop), w)
            }
            if (chorus) {
                val height = h * .36f * (1f + energy * .04f)
                val centre = Offset(w / 2, h - height * .5f + (1f - eased) * h * .5f)
                rotate(sin(time * 14f) * energy * 5f, centre) { sticker(machine, centre, height * machine.width / machine.height) }
                // Gumballs jumping out of the chute.
                repeat(12) {
                    val p = (time * .7f + it / 12f) % 1f
                    val side = if (it % 2 == 0) 1f else -1f
                    val at = Offset(w / 2 + side * p * w * (.2f + .025f * it), h * .94f - sin(p * PI.toFloat()) * h * (.08f + energy * .1f))
                    val colour = listOf(Color(0xFFFF4FA8), Color(0xFF8FD0FF), Color.White)[it % 3]
                    drawCircle(colour, w * .025f, at, alpha = eased * (1f - p * p))
                    drawCircle(Color.White, w * .006f, at - Offset(w * .008f, w * .008f), alpha = eased * (1f - p * p))
                }
            }
        }
        if (!chorus && line != null && text.isNotBlank()) {
            // Exactly over the phone screen.
            val phoneHeight = wide * (phone.height.toFloat() / phone.width)
            Column(Modifier.offset(x = wide * .15f, y = tall * .2f + tall * (1f - eased))
                .size(wide * .71f, phoneHeight * .33f).padding(10.dp), verticalArrangement = Arrangement.Center) {
                lines.getOrNull(active - 1)?.text?.takeIf { it.isNotBlank() }?.let {
                    Text(it, fontSize = 13.sp, color = Plum, maxLines = 2, modifier = Modifier
                        .background(Color(0xFFEFE6F5), RoundedCornerShape(14.dp, 14.dp, 14.dp, 2.dp)).padding(10.dp))
                    Spacer(Modifier.height(10.dp))
                }
                val typed = if (!effects) text.length else {
                    var count = 0
                    words.forEachIndexed { i, word ->
                        val t = ((now - startOf(i)) / (span * (word.value.length + 1) / text.length).coerceAtLeast(120f)).coerceIn(0f, 1f)
                        if (t > 0f) count = word.range.first + ceil(t * word.value.length).toInt()
                    }
                    count
                }
                val size = when { text.length <= 20 -> 32; text.length <= 40 -> 26; else -> 20 }
                Text(text.take(typed) + if (typed < text.length && (now / 250) % 2 == 0L) "|" else "", fontFamily = font,
                    fontWeight = FontWeight.Bold, fontSize = size.sp, lineHeight = (size * 1.25f).sp, color = Color.White,
                    modifier = Modifier.align(Alignment.End).graphicsLayer {
                        val pop = .6f + .4f * ((now - line.timeMs) / 180f).coerceIn(0f, 1f)
                        scaleX = pop
                        scaleY = pop
                    }.background(Hot, RoundedCornerShape(18.dp, 18.dp, 3.dp, 18.dp)).padding(horizontal = 14.dp, vertical = 10.dp))
            }
        }
        if (chorus && line != null) FlowRow(Modifier.align(BiasAlignment(0f, -.2f)).fillMaxWidth().padding(horizontal = 36.dp),
            horizontalArrangement = Arrangement.Center) {
            val base = when { text.length <= 18 -> 52; text.length <= 32 -> 42; text.length <= 50 -> 33; else -> 27 }
            words.forEachIndexed { i, word ->
                val age = if (effects) (now - startOf(i)).toFloat() else 2000f
                val t = (age / 320f).coerceIn(0f, 1f)
                val popped = ((age - 260f) / 300f).coerceIn(0f, 1f)
                val size = if (word.value.length > 7) base * 7 / word.value.length.coerceAtMost(15) else base
                val style = TextStyle(fontFamily = font, fontWeight = FontWeight.Black, fontSize = size.sp,
                    lineHeight = (size * 1.6f).sp, textAlign = TextAlign.Center)
                Box(Modifier.padding(horizontal = 6.dp).graphicsLayer {
                    // Each word shoots up from the machine inside its bubble.
                    alpha = if (age > 0f) 1f else 0f
                    translationY = (1f - t) * (1f - t) * 700f + sin(time * 2f + i) * 5f
                    scaleX = .25f + .75f * t + sin(t * PI.toFloat()) * .2f
                    scaleY = scaleX
                }.drawBehind {
                    if (popped < 1f) sticker(bubble, center, max(this.size.width, this.size.height) * (1.25f + popped * .6f), 1f - popped)
                }) {
                    Text(word.value.uppercase(), style = style.copy(color = Hot, drawStyle = Stroke(15f, join = StrokeJoin.Round)))
                    Text(word.value.uppercase(), style = style.copy(color = Color.White))
                }
            }
        }
        // One giant bubble swells and pops, only between verse and chorus.
        Canvas(Modifier.fillMaxSize()) {
            if (burst < 1f) {
                sticker(bubble, center, size.width * (1.1f + burst * .9f), 1f - burst * 2f)
                repeat(14) {
                    val angle = it * 2f * PI.toFloat() / 14f
                    val far = size.width * (.3f + burst * (.4f + (it % 3) * .12f))
                    sticker(if (it % 2 == 0) star else bubble, center + Offset(cos(angle), sin(angle)) * far,
                        size.width * (.05f + (it % 3) * .02f), 1f - burst)
                }
            }
            if (swelling > 0f) sticker(bubble, center, size.width * (.15f + .95f * swelling), .95f)
        }
        Column(Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(top = 8.dp)
            .background(Color.White.copy(alpha = .9f), RoundedCornerShape(50)).padding(horizontal = 22.dp, vertical = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = Hot, maxLines = 1,
                modifier = Modifier.testTag("immersive_title"))
            Text(artist, style = MaterialTheme.typography.bodySmall, color = Plum, fontWeight = FontWeight.Bold, maxLines = 1)
        }
    }
}
