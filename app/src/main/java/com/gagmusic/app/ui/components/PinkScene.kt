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
    val rise = if (!effects || (onPhone(stage) && onPhone(previous))) 1f else 1f - (1f - (since / 700f).coerceIn(0f, 1f)).pow(3)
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
    // One giant bubble swells and pops, only on the way into and out of the chorus.
    val after = parts.getOrNull(index + 1)?.stage
    val swelling = if (effects && after != null && (after == PinkStage.MACHINE) != (stage == PinkStage.MACHINE))
        (1f - (part.endMs - now) / 450f).coerceIn(0f, 1f) else 0f
    val burst = if (effects && previous != null && (previous == PinkStage.MACHINE) != (stage == PinkStage.MACHINE))
        (since / 500f).coerceIn(0f, 1f) else 1f

    BoxWithConstraints(Modifier.fillMaxSize().testTag("immersive_lyrics").clickable(onClick = onReveal)) {
        val wide = maxWidth
        val tall = maxHeight
        Canvas(Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            drawRect(Brush.verticalGradient(listOf(Color(0xCCB9D8FF), Color(0xCCFF9ED0), Color(0xE6FFC9E6))))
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
                PinkStage.MACHINE -> dispenser(machine, h * .34f * (1f + energy * .03f))
                PinkStage.BREAK -> dispenser(empty, h * .55f)
                PinkStage.VERSE3 -> dispenser(machine, h * .2f, w * .84f)
                PinkStage.TOKEN -> {
                    val height = h * .55f
                    dispenser(machine, height)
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
        when (stage) {
            PinkStage.INTRO -> {
                PinkClosedPhone(artwork, wide, tall, rise, if (effects && now % 1600 < 500) sin(now / 18f) * 3f else 0f, 0f)
                Text("Allô ?", fontSize = 34.sp, fontWeight = FontWeight.Black, color = PinkHot,
                    modifier = Modifier.align(BiasAlignment(0f, .75f)))
            }
            PinkStage.SMS, PinkStage.VERSE3, PinkStage.TYPING, PinkStage.BRIDGE ->
                PinkPhone(stage, artwork, lines, active, typed, wide, tall, rise, time)
            PinkStage.TOKEN -> PinkPill(line?.text.orEmpty(), Modifier.align(BiasAlignment(0f, -.6f)))
            PinkStage.MACHINE -> if (line != null) PinkGumballs(line, now, effects, wide, ::startOf)
            PinkStage.DISCMAN -> {
                PinkDiscman(artwork, wide, tall, rise, time)
                PinkPill(line?.text.orEmpty(), Modifier.align(BiasAlignment(0f, .72f)))
            }
            PinkStage.BREAK -> Text("♪  plus de chewing-gums…  ♪", fontSize = 22.sp, fontWeight = FontWeight.Bold, color = PinkPlum,
                modifier = Modifier.align(BiasAlignment(0f, -.4f)).graphicsLayer { rotationZ = sin(time * 2f) * 4f })
            PinkStage.OUTRO -> {
                PinkClosedPhone(artwork, wide, tall, rise, 0f, if (effects) ((since - 700) / 400f).coerceIn(0f, 1f) else 1f)
                Text("Bisous ♡", fontSize = 30.sp, fontWeight = FontWeight.Black, color = PinkHot,
                    modifier = Modifier.align(BiasAlignment(0f, .78f)))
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
