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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.text.style.TextOverflow
import coil.compose.AsyncImage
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
internal fun PinkScene(artwork: String, title: String, artist: String, lines: List<LyricLine>, active: Int, now: Long, onReveal: () -> Unit) {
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
    // Where each chorus word sits, so its gumball knows where to fly.
    val places = remember(active) { mutableStateMapOf<Int, Offset>() }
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
            listOf(Triple(.06f, .17f, .25f), Triple(.95f, .36f, .12f), Triple(.04f, .63f, .15f), Triple(.94f, .8f, .22f))
                .forEachIndexed { i, (fx, fy, size) ->
                    val at = Offset(w * fx, h * fy + sin(time * 1.3f + i) * h * .015f)
                    rotate(sin(time + i) * 18f, at) { sticker(if (i % 2 == 0) lolli else star, at, w * size * (1f + energy * .15f)) }
                }
            val random = Random(4)
            repeat(9) {
                val s = w * (.07f + random.nextFloat() * .12f)
                val y = h * 1.1f - ((random.nextFloat() + time * (.04f + random.nextFloat() * .06f)) % 1f) * h * 1.2f
                val x = (if (it % 2 == 0) .06f else .94f) * w + (random.nextFloat() - .5f) * w * .06f + sin(time + it) * w * .02f
                sticker(bubble, Offset(x, y), s * .8f, .8f)
            }
            // The phone rises for a verse, snaps shut and drops away for the chorus.
            val phoneWidth = w * .76f
            val phoneHeight = phoneWidth * phone.height / phone.width
            val drop = if (chorus) eased * h * 1.3f else (1f - eased) * h
            val squash = if (chorus) 1f - .5f * sin((section * 3f).coerceAtMost(1f) * PI.toFloat()) else 1f
            val top = h * .135f + drop
            if (!chorus || section < 1f) scale(1f, squash, Offset(w / 2, top + phoneHeight * .45f)) {
                sticker(phone, Offset(w / 2, top + phoneHeight / 2), phoneWidth)
                val typing = line != null && !chorus && now - line.timeMs < span
                if (typing) {
                    val key = ((now / 110) % 12).toInt()
                    val at = Offset((w - phoneWidth) / 2 + phoneWidth * listOf(.24f, .5f, .77f)[(key * 5 % 12) % 3],
                        top + phoneHeight * (.717f + .05f * ((key * 5 % 12) / 3)))
                    drawCircle(Brush.radialGradient(listOf(Color.White, Color(0x99FF9ED0), Color.Transparent), at, phoneWidth * .14f),
                        phoneWidth * .14f, at)
                }
            }
            if (chorus) {
                val height = h * .34f * (1f + energy * .03f)
                val centre = Offset(w / 2, h - height * .58f + (1f - eased) * h * .5f)
                rotate(sin(time * 14f) * energy * 4f, centre) { sticker(machine, centre, height * machine.width / machine.height) }
            }
        }
        if (!chorus && line != null) {
            val phoneHeight = wide * .76f * (phone.height.toFloat() / phone.width)
            Box(Modifier.offset(x = wide * .228f, y = tall * .135f + phoneHeight * .092f + tall * (1f - eased))
                .size(wide * .545f, phoneHeight * .33f).clip(RoundedCornerShape(4.dp)).background(Plum)) {
                AsyncImage(artwork, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = .3f)))
                Column(Modifier.fillMaxSize()) {
                    Row(Modifier.fillMaxWidth().background(Plum).padding(horizontal = 6.dp, vertical = 2.dp),
                        horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("▂▄▆", fontSize = 10.sp, color = Color.White)
                        Text("✉ 1 nouveau message", fontSize = 10.sp, color = Color.White, maxLines = 1)
                        Text("▮▮▯", fontSize = 10.sp, color = Color.White)
                    }
                    Column(Modifier.weight(1f).fillMaxWidth().padding(8.dp), verticalArrangement = Arrangement.Bottom) {
                        lines.take(active.coerceAtLeast(0)).filter { it.text.isNotBlank() }.takeLast(2).forEach {
                            Text(it.text, fontSize = 12.sp, lineHeight = 15.sp, color = Plum, maxLines = 2, modifier = Modifier
                                .padding(bottom = 6.dp).background(Color.White.copy(alpha = .9f), RoundedCornerShape(12.dp, 12.dp, 12.dp, 2.dp))
                                .padding(horizontal = 9.dp, vertical = 5.dp))
                        }
                        val typed = if (!effects) text.length else {
                            var count = 0
                            words.forEachIndexed { i, word ->
                                val t = ((now - startOf(i)) / (span * (word.value.length + 1) / text.length).coerceAtLeast(120f)).coerceIn(0f, 1f)
                                if (t > 0f) count = word.range.first + ceil(t * word.value.length).toInt()
                            }
                            count
                        }
                        val size = if (text.length <= 40) 20 else 16
                        if (typed > 0) Text(text.take(typed), fontFamily = font, fontWeight = FontWeight.Bold, fontSize = size.sp,
                            lineHeight = (size * 1.25f).sp, color = Color.White, modifier = Modifier.align(Alignment.End)
                                .background(Hot, RoundedCornerShape(14.dp, 14.dp, 2.dp, 14.dp)).padding(horizontal = 11.dp, vertical = 8.dp))
                    }
                }
            }
        }
        if (chorus && line != null) {
            val longest = words.maxOfOrNull { it.value.length } ?: 1
            val size = minOf(36f, (wide.value - 60f) / (longest * .72f))
            val style = TextStyle(fontFamily = font, fontWeight = FontWeight.Black, fontSize = size.sp,
                lineHeight = (size * 1.6f).sp, textAlign = TextAlign.Center)
            FlowRow(Modifier.align(BiasAlignment(0f, -.05f)).fillMaxWidth().padding(horizontal = 30.dp),
                horizontalArrangement = Arrangement.Center) {
                words.forEachIndexed { i, word ->
                    Box(Modifier.padding(horizontal = 6.dp)
                        .onGloballyPositioned { places[i] = it.positionInRoot() + Offset(it.size.width / 2f, it.size.height / 2f) }
                        .graphicsLayer {
                            val t = if (effects) ((now - startOf(i) - 260) / 220f).coerceIn(0f, 1f) else 1f
                            alpha = if (t > 0f) 1f else 0f
                            scaleX = .4f + .6f * t + sin(t * PI.toFloat()) * .2f
                            scaleY = scaleX
                        }) {
                        Text(word.value.uppercase(), style = style.copy(color = Hot, drawStyle = Stroke(15f, join = StrokeJoin.Round)))
                        Text(word.value.uppercase(), style = style.copy(color = Color.White))
                    }
                }
            }
            if (effects) Canvas(Modifier.fillMaxSize()) {
                val height = this.size.height * .34f
                val mouth = Offset(this.size.width / 2, this.size.height - height * .18f)
                val radius = this.size.width * .055f
                words.indices.forEach { i ->
                    val to = places[i] ?: return@forEach
                    val age = (now - startOf(i)).toFloat()
                    val colour = listOf(Color(0xFFFF2F92), Color(0xFF5FB8FF), Color(0xFFFF8CC6))[i % 3]
                    if (age >= 0f && age < 260f) {
                        // The gumball leaves the chute and arcs up to its word.
                        val p = age / 260f
                        val at = mouth + (to - mouth) * p + Offset(sin(p * PI.toFloat()) * this.size.width * .18f * if (i % 2 == 0) 1 else -1, 0f)
                        val r = radius * (.6f + .4f * p)
                        drawCircle(Brush.radialGradient(listOf(Color.White, colour, lerp(colour, Color.Black, .35f)),
                            at - Offset(r * .35f, r * .35f), r * 1.5f), r, at)
                    } else if (age >= 260f && age < 560f) {
                        val p = (age - 260f) / 300f
                        drawCircle(colour, radius * (1f + p * 1.6f), to, alpha = 1f - p, style = Stroke(radius * .3f * (1f - p)))
                        repeat(9) {
                            val angle = it * 2f * PI.toFloat() / 9f
                            drawCircle(colour, radius * .3f * (1f - p), to + Offset(cos(angle), sin(angle)) * (radius * (1f + p * 2.2f)), alpha = 1f - p)
                        }
                    }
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
            Text(title, style = MaterialTheme.typography.titleMedium, color = Hot, maxLines = 1, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.testTag("immersive_title"))
            Text(artist, style = MaterialTheme.typography.bodySmall, color = Plum, fontWeight = FontWeight.Bold, maxLines = 1)
        }
    }
}
