@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package com.gagmusic.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.gagmusic.app.data.LyricLine
import com.gagmusic.app.ui.theme.LocalEffects
import com.gagmusic.app.ui.theme.LocalUniverse
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.text.TextStyle
import kotlin.math.PI
import kotlin.math.sin
import kotlin.random.Random

private val Blood = Color(0xFFCC0000)
private val Paper = Color(0xFFEDE6D6)
private val Ink = Color(0xFF0A0A0A)

/** Villain Era immersive mode: the current line as cut-out magazine words slamming onto the cover. */
@Composable
internal fun ImmersiveLyrics(title: String, artist: String, lines: List<LyricLine>, active: Int,
                              position: Long, playing: Boolean, artwork: String = "", duration: Long = 0L, onReveal: () -> Unit) {
    // The player only reports twice a second: fill the gap frame by frame.
    var now by remember { mutableLongStateOf(position) }
    LaunchedEffect(position, playing) {
        now = position
        var first = 0L
        while (playing) withFrameNanos { frame ->
            if (first == 0L) first = frame
            now = position + (frame - first) / 1_000_000
        }
    }
    val effects = LocalEffects.current
    val spec = LocalUniverse.current
    val accent = if (spec.id == "villain") Blood else spec.primary
    val line = lines.getOrNull(active)
    if (spec.id == "velvet") {
        VelvetScene(artwork, title, artist, lines, active, now, onReveal)
        return
    }
    if (spec.id == "angel") {
        SignatureScene(false, title, artist, lines, active, now, onReveal, artwork)
        return
    }
    if (spec.id == "solara") {
        SolaraScene(artwork, title, artist, lines, active, now, duration, onReveal)
        return
    }
    if (spec.id == "chaos") {
        ChaosScene(artwork, title, artist, lines, active, now, onReveal)
        return
    }
    if (spec.id == "survivor") {
        SurvivorScene(artwork, title, artist, lines, active, now, onReveal)
        return
    }
    if (spec.id == "cyber") {
        CyberScene(artwork, title, artist, lines, active, now, onReveal)
        return
    }
    if (spec.id == "cloud") {
        CloudScene(artwork, title, artist, lines, active, now, onReveal)
        return
    }
    if (spec.id == "african") {
        AfricanScene(artwork, title, artist, lines, active, now, onReveal)
        return
    }
    if (spec.id == "venom") {
        VenomScene(artwork, title, artist, lines, active, now, duration, onReveal)
        return
    }
    if (spec.id == "villain") {
        VillainScene(artwork, title, artist, lines, active, now, onReveal)
        return
    }
    if (spec.id == "rainbow") {
        RainbowScene(artwork, title, artist, lines, active, now, onReveal)
        return
    }
    if (spec.id == "disco") {
        DiscoScene(artwork, title, artist, lines, active, now, onReveal)
        return
    }
    if (spec.id == "y2k") {
        PinkScene(artwork, title, artist, lines, active, now, onReveal)
        return
    }
    if (spec.id == "revolution") {
        PopScene(artwork, title, artist, lines, active, now, onReveal)
        return
    }
    if (spec.id == "queen") {
        QueenScene(artwork, title, artist, lines, active, now, onReveal)
        return
    }
    val words = remember(line) { line?.text?.let { Regex("\\S+").findAll(it).toList() }.orEmpty() }
    Box(Modifier.fillMaxSize().testTag("immersive_lyrics").clickable(onClick = onReveal)) {
        Column(Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(top = 8.dp).background(Ink.copy(alpha = .8f))
            .padding(horizontal = 14.dp, vertical = 6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = Color.White, maxLines = 1,
                modifier = Modifier.titleMarquee().testTag("immersive_title"))
            Text(artist, style = MaterialTheme.typography.bodySmall, color = if (spec.id == "cloud" || spec.id == "y2k" || spec.id == "chaos") Color.White else accent, maxLines = 1)
        }
        if (line != null) FlowRow(Modifier.align(Alignment.Center).fillMaxWidth().padding(top = 64.dp),
            horizontalArrangement = Arrangement.Center, verticalArrangement = Arrangement.Center) {
            val nextAt = lines.getOrNull(active + 1)?.timeMs ?: line.endMs ?: (line.timeMs + 4_000)
            // Without word timing, spread the words over the first 70 % of the line (at most 4 s).
            val span = ((nextAt - line.timeMs) * .7f).coerceIn(300f, 4_000f)
            val base = if (words.size <= 6) 52 else if (words.size <= 12) 40 else 30
            words.forEachIndexed { index, word ->
                val real = line.words.firstOrNull { word.range.first < it.endChar && word.range.last >= it.startChar }
                val start = real?.startMs ?: (line.timeMs + (span * word.range.first / line.text.length).toLong())
                val t = if (effects) ((now - start) / 160f).coerceIn(0f, 1f) else 1f
                val random = Random(active * 131 + index)
                val id = spec.id
                val tones = listOf(spec.primary, spec.secondary, spec.glow, spec.accent)
                val tone = tones[index % 4]
                // Chip behind the word: paper cut-outs, bubbles, posters. Other themes use a glow.
                val (paper, ink, shape) = when (id) {
                    "villain" -> when (random.nextInt(4)) { 0 -> Triple(Paper, Ink, RectangleShape); 1 -> Triple(Blood, Color.White, RectangleShape); 2 -> Triple(Ink, Color.White, RectangleShape); else -> Triple(Color.White, Blood, RectangleShape) }
                    "y2k" -> Triple(if (index % 2 == 0) spec.primary else spec.secondary, Ink, controlShape(id))
                    "cloud" -> Triple(Color.White.copy(alpha = .9f), Color(0xFF555555), controlShape(id))
                    "revolution" -> Triple(tone, Ink, RectangleShape)
                    "african" -> Triple(Ink.copy(alpha = .85f), spec.text, controlShape(id))
                    "rainbow" -> Triple(Ink.copy(alpha = .75f), Color.White, controlShape(id))
                    else -> Triple(Color.Transparent, Color.White, RectangleShape)
                }
                val gradient = when (id) {
                    "queen" -> Brush.verticalGradient(listOf(Color(0xFFFFF3B0), Color(0xFFFFD700), Color(0xFFB8860B)))
                    "chaos" -> Brush.verticalGradient(listOf(Color.White, Color(0xFF777777), Color(0xFFE8E8E8)))
                    "solara" -> Brush.verticalGradient(listOf(Color(0xFFFFD700), Color(0xFFFF6B35)))
                    "rainbow" -> Brush.horizontalGradient(tones)
                    else -> null
                }
                val glow = when (id) {
                    "cyber" -> Shadow(if (index % 2 == 0) spec.accent else spec.primary, Offset(6f, 0f), 1f)
                    "survivor" -> Shadow(tone, Offset(5f, 5f), 1f)
                    "disco", "venom", "angel", "velvet" -> Shadow(if (id == "angel" || id == "velvet") spec.accent else tone, Offset.Zero, 32f)
                    else -> Shadow(if (paper == Color.Transparent) Color.Black else Color.Transparent, Offset(2f, 3f), 8f)
                }
                val font = if (id == "villain") when (random.nextInt(3)) { 0 -> MaterialTheme.typography.titleLarge.fontFamily; 1 -> FontFamily.Serif; else -> FontFamily.Monospace }
                    else MaterialTheme.typography.titleLarge.fontFamily
                val tilt = when (id) { "villain", "revolution", "y2k" -> random.nextInt(-7, 8).toFloat(); "venom" -> -5f; else -> 0f }
                val size = if (word.value.length > 8) base * 8 / word.value.length.coerceAtMost(18) else base
                val look = TextStyle(fontFamily = font, fontWeight = FontWeight.Black, fontSize = size.sp,
                    lineHeight = (size * 1.2f).sp, textAlign = TextAlign.Center, shadow = glow)
                Text(word.value.uppercase(), style = if (gradient != null) look.copy(brush = gradient) else look.copy(color = ink),
                    modifier = Modifier.padding(3.dp).graphicsLayer {
                        val left = 1f - t
                        val side = if (index % 2 == 0) 1f else -1f
                        val beat = (now - start) / 1000f
                        alpha = if (t > 0f) 1f else 0f
                        rotationZ = tilt
                        when (id) {
                            "cyber" -> { translationX = left * side * 90f * sin(t * 25f); scaleY = .2f + .8f * t }
                            "disco" -> alpha = if (t > 0f && (t > .9f || (t * 9).toInt() % 2 == 0)) 1f else 0f
                            "villain", "revolution" -> { scaleX = 1f + left * 1.4f; scaleY = scaleX; rotationZ = tilt + left * 18f }
                            "queen" -> { alpha = t; rotationY = left * 90f }
                            "y2k" -> { scaleX = t + sin(t * PI.toFloat()) * .35f; scaleY = scaleX }
                            "velvet" -> { alpha = t; scaleX = .85f + .15f * t; scaleY = scaleX }
                            "venom" -> { translationX = left * 260f; translationY = -left * 260f; scaleX = 1f + left }
                            "cloud" -> { alpha = t; translationY = left * 70f + sin(beat * 2f + index) * 7f }
                            "solara" -> { alpha = t; translationY = left * 160f }
                            "chaos" -> { translationX = left * random.nextInt(-400, 400); translationY = left * random.nextInt(-400, 400); rotationZ = left * 220f }
                            "survivor" -> { alpha = t; rotationX = left * 90f }
                            "rainbow" -> { scaleX = t; scaleY = t; rotationZ = left * 180f }
                            "african" -> translationX = left * side * 500f
                            "angel" -> { alpha = t; translationY = -left * 180f; rotationZ = left * side * 14f + sin(beat * 2f + index) * 2f }
                            else -> alpha = t
                        }
                    }.background(paper, shape)
                        .then(if (id == "african") Modifier.border(2.dp, tone, shape) else Modifier)
                        .drawWithContent {
                            drawContent()
                            // Pink Venom: a claw mark crosses the word as it lands.
                            if (id == "venom") repeat(3) {
                                translate(left = it * 14.dp.toPx()) {
                                    drawLine(spec.primary.copy(alpha = .8f), Offset(this.size.width * .3f, 0f), Offset(this.size.width * .15f, this.size.height), 2.dp.toPx())
                                }
                            }
                        }.padding(horizontal = 10.dp, vertical = 2.dp))
            }
        }
    }
}
