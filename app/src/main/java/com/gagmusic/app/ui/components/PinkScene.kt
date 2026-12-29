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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.unit.Dp

/** Pink Y2K « Allô, bubblegum »: the song travels from a flip phone to a gumball machine and a CD player. */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
@Composable
internal fun PinkScene(artwork: String, title: String, artist: String, lines: List<LyricLine>, active: Int, now: Long, onReveal: () -> Unit) {
    val machine = ImageBitmap.imageResource(R.drawable.y2k_machine)
    val empty = ImageBitmap.imageResource(R.drawable.y2k_machine_empty)
    val token = ImageBitmap.imageResource(R.drawable.y2k_token)
    val bubble = ImageBitmap.imageResource(R.drawable.y2k_bubble)
    val lolli = ImageBitmap.imageResource(R.drawable.y2k_lolli)
    val star = ImageBitmap.imageResource(R.drawable.y2k_star)
    DisposableEffect(Unit) { angelImmersive = true; onDispose { angelImmersive = false } }
    val effects = LocalEffects.current
    val parts = remember(lines) { pinkPlan(lines) }
    val index = pinkPartAt(parts, now)
    val part = parts[index]
    val stage = part.stage
    // Typing keeps the phone on screen: it must not rise again, before or after.
    fun onPhone(s: PinkStage?) = s == PinkStage.SMS || s == PinkStage.VERSE3 || s == PinkStage.TYPING
    val previous = parts.getOrNull(index - 1)?.stage
    val since = now - part.startMs
    val flipped = previous == PinkStage.INTRO && onPhone(stage)
    val rise = if (!effects || flipped || (onPhone(stage) && onPhone(previous))) 1f else 1f - (1f - (since / 700f).coerceIn(0f, 1f)).pow(3)
    val time = if (effects) now / 1000f else 0f
    val energy = if (effects) AudioTap.energy else 0f
    val line = lines.getOrNull(active)?.takeIf { it.text.isNotBlank() }
    val following = lines.getOrNull(active + 1)
    val next = following?.timeMs ?: line?.endMs ?: ((line?.timeMs ?: 0L) + 4000L)
    val span = ((next - (line?.timeMs ?: 0L)) * .7f).coerceIn(300f, 4000f)
    val words = Regex("\\S+").findAll(line?.text.orEmpty()).toList()
    fun startOf(i: Int): Long {
        val word = words[i]
        val l = line ?: return 0L
        val real = l.words.firstOrNull { word.range.first < it.endChar && word.range.last >= it.startChar }
        return (real?.startMs ?: (l.timeMs + (span * word.range.first / l.text.length).toLong())).coerceIn(l.timeMs, l.timeMs + span.toLong())
    }
    val typed = if (line == null) 0 else if (!effects) line.text.length else {
        var count = 0
        words.forEachIndexed { i, word ->
            val t = ((now - startOf(i)) / (span * (word.value.length + 1) / line.text.length).coerceAtLeast(120f)).coerceIn(0f, 1f)
            if (t > 0f) count = word.range.first + ceil(t * word.value.length).toInt()
        }
        count
    }
    val after = parts.getOrNull(index + 1)?.stage
    // [leaving] runs over the last moments of a part, [entering] over its first ones.
    val leaving = if (effects && after != null) (1f - (part.endMs - now) / 500f).coerceIn(0f, 1f) else 0f
    val entering = if (effects && previous != null) (since / 500f).coerceIn(0f, 1f) else 1f
    // One giant bubble gum bubble swells over the end of the chorus and pops.
    val swelling = if (stage == PinkStage.MACHINE && after != PinkStage.MACHINE) leaving else 0f
    val burst = if (previous == PinkStage.MACHINE && stage != PinkStage.MACHINE) entering else 1f
    // Words already sung in this chorus pile up as gumballs.
    val heap = if (stage != PinkStage.MACHINE) 0 else lines.filter { it.timeMs in part.startMs..now }
        .sumOf { l -> l.text.split(' ').count { it.isNotBlank() } }.coerceAtMost(48)

    BoxWithConstraints(Modifier.fillMaxSize().testTag("immersive_lyrics").clickable(onClick = onReveal)) {
        val wide = maxWidth
        val tall = maxHeight
        Canvas(Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            drawRect(Brush.verticalGradient(listOf(Color(0xF2B9D8FF), Color(0xF2FF9ED0), Color(0xF7FFC9E6))))
            listOf(Triple(.06f, .17f, .25f), Triple(.95f, .36f, .12f), Triple(.04f, .63f, .15f), Triple(.94f, .8f, .22f))
                .forEachIndexed { i, (fx, fy, s) ->
                    val at = Offset(w * fx, h * fy + sin(time * 1.3f + i) * h * .015f)
                    rotate(sin(time + i) * 18f, at) { pinkSticker(if (i % 2 == 0) lolli else star, at, w * s * (1f + energy * .15f)) }
                }
            val random = Random(4)
            repeat(9) {
                val s = w * (.07f + random.nextFloat() * .12f)
                val y = h * 1.1f - ((random.nextFloat() + time * (.04f + random.nextFloat() * .06f)) % 1f) * h * 1.2f
                val x = (if (it % 2 == 0) .06f else .94f) * w + (random.nextFloat() - .5f) * w * .06f + sin(time + it) * w * .02f
                pinkSticker(bubble, Offset(x, y), s * .8f, .8f)
            }
            // The bridge happens at night, as the battery dies.
            if (stage == PinkStage.BRIDGE) drawRect(Color(0xFF1C0318), alpha = .55f * rise)

            fun dispenser(image: ImageBitmap, height: Float, x: Float = w / 2) {
                val centre = Offset(x, h - height * .58f + (1f - rise) * h * .5f)
                rotate(sin(time * 14f) * energy * 4f, centre) { pinkSticker(image, centre, height * image.width / image.height) }
            }
            when (stage) {
                PinkStage.MACHINE -> {
                    dispenser(machine, h * .34f * (1f + energy * .03f))
                    pinkHeap(heap)
                }
                PinkStage.BREAK -> dispenser(empty, h * .55f)
                PinkStage.VERSE3 -> dispenser(machine, h * .2f, w * .84f)
                PinkStage.TOKEN -> {
                    val height = h * .55f
                    // The machine shakes as the crank turns, just before the chorus.
                    rotate(sin(time * 45f) * leaving * 3f) { dispenser(machine, height) }
                    // The token falls and reaches the slot as the chorus starts.
                    val length = (part.endMs - part.startMs).coerceAtLeast(1L)
                    val p = if (effects) (since.toFloat() / length).coerceIn(0f, 1f) else .5f
                    val slot = h - height * .58f + height * .22f
                    val at = Offset(w / 2, h * .3f + (slot - h * .3f) * p * p)
                    rotate(p * 720f, at) { pinkSticker(token, at, w * (.24f - .14f * p)) }
                }
                else -> Unit
            }
        }
        // The clapet flips over to open after the intro, and claps shut for the outro.
        Box(Modifier.fillMaxSize().graphicsLayer {
            cameraDistance = 16f * density
            if (stage == PinkStage.INTRO && after != null && onPhone(after)) rotationX = -90f * leaving
            if (flipped) rotationX = 90f * (1f - entering)
            if (stage == PinkStage.OUTRO) {
                scaleY = 1f + sin(entering * PI.toFloat() * 3f) * (1f - entering) * .25f
                scaleX = 2f - scaleY
            }
        }) {
            when (stage) {
                PinkStage.INTRO -> {
                    val ringing = effects && now % 1600 < 500
                    PinkClosedPhone(artwork, wide, tall, rise, if (ringing) sin(now / 18f) * 3f else 0f, 0f)
                    Text("Allô ?", fontFamily = PinkBubble, fontSize = 40.sp, color = PinkHot,
                        modifier = Modifier.align(BiasAlignment(0f, .8f)).graphicsLayer {
                            scaleX = if (ringing) 1f + sin(now % 1600 / 500f * PI.toFloat()) * .35f else 1f
                            scaleY = scaleX
                        })
                }
                PinkStage.SMS, PinkStage.VERSE3, PinkStage.TYPING, PinkStage.BRIDGE ->
                    PinkPhone(stage, artwork, title, lines, active, typed, wide, tall, rise, time)
                PinkStage.TOKEN -> if (line != null) PinkBounceWords(line.text, time, Modifier.align(BiasAlignment(0f, -.62f)))
                PinkStage.MACHINE -> if (line != null) PinkGumballs(line, now, effects, wide, ::startOf)
                PinkStage.DISCMAN -> {
                    PinkDiscman(artwork, wide, tall, rise, time, now, if (after == PinkStage.TOKEN) leaving else 0f)
                    if (line != null) PinkHandwriting(line.text, typed, Modifier.align(BiasAlignment(0f, .38f)))
                }
                PinkStage.BREAK -> Text("♪  plus de chewing-gums…  ♪", fontFamily = PinkBubble, fontSize = 22.sp, color = PinkPlum,
                    modifier = Modifier.align(BiasAlignment(0f, -.4f)).graphicsLayer { rotationZ = sin(time * 2f) * 4f })
                PinkStage.OUTRO -> {
                    PinkClosedPhone(artwork, wide, tall, rise, 0f, if (effects) ((since - 700) / 400f).coerceIn(0f, 1f) else 1f)
                    PinkHandwriting("Bisous ♡", if (effects) ((since - 1200) / 130).toInt().coerceIn(0, 8) else 8,
                        Modifier.align(BiasAlignment(0f, .84f)))
                }
            }
        }
        Canvas(Modifier.fillMaxSize()) {
            if (burst < 1f) {
                pinkSticker(bubble, center, size.width * (1.1f + burst * .9f), 1f - burst * 2f)
                repeat(14) {
                    val angle = it * 2f * PI.toFloat() / 14f
                    val far = size.width * (.3f + burst * (.4f + (it % 3) * .12f))
                    pinkSticker(if (it % 2 == 0) star else bubble, center + Offset(cos(angle), sin(angle)) * far,
                        size.width * (.05f + (it % 3) * .02f), 1f - burst)
                }
            }
            if (burst < 1f) pinkStrands(burst)
            // The verse on the phone leaves as an envelope that turns into the token.
            if (onPhone(stage) && after == PinkStage.TOKEN && leaving > 0f) {
                val p = leaving
                val at = Offset(size.width / 2 + sin(p * PI.toFloat()) * size.width * .25f, size.height * (.42f - .12f * p))
                if (p < .7f) pinkEnvelope(at, size.width * (.28f - .12f * p), -20f * p)
                else pinkSticker(token, at, size.width * .24f * ((p - .7f) / .3f))
            }
            if (stage == PinkStage.BRIDGE) pinkScreenOff(((leaving - .3f) / .7f).coerceIn(0f, 1f))
            if (previous == PinkStage.BRIDGE) pinkScreenOff(1f - entering)
            if (stage == PinkStage.OUTRO && effects) {
                if (since > 2300) pinkKiss(Offset(size.width * .73f, size.height * .77f), size.width * .17f,
                    ((since - 2300) / 250f).coerceIn(0f, 1f))
                pinkSparkles(time, size)
            }
            if (swelling > 0f) pinkSticker(bubble, center, size.width * (.15f + .95f * swelling), .95f)
        }
        Column(Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(top = 8.dp)
            .background(Color.White.copy(alpha = .9f), RoundedCornerShape(50)).padding(horizontal = 22.dp, vertical = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = PinkHot, maxLines = 1,
                modifier = Modifier.titleMarquee().testTag("immersive_title"))
            Text(artist, style = MaterialTheme.typography.bodySmall, color = PinkPlum, fontWeight = FontWeight.Bold, maxLines = 1)
        }
    }
}
