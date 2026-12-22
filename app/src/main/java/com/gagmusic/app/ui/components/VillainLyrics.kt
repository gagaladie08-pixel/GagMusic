@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package com.gagmusic.app.ui.components

import androidx.compose.foundation.background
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
import kotlin.random.Random

private val Blood = Color(0xFFCC0000)
private val Paper = Color(0xFFEDE6D6)
private val Ink = Color(0xFF0A0A0A)

/** Villain Era immersive mode: the current line as cut-out magazine words slamming onto the cover. */
@Composable
internal fun VillainImmersive(title: String, artist: String, lines: List<LyricLine>, active: Int,
                              position: Long, playing: Boolean, onReveal: () -> Unit) {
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
    val line = lines.getOrNull(active)
    val words = remember(line) { line?.text?.let { Regex("\\S+").findAll(it).toList() }.orEmpty() }
    Box(Modifier.fillMaxSize().testTag("villain_immersive").clickable(onClick = onReveal)) {
        Column(Modifier.align(Alignment.TopCenter).padding(top = 8.dp).background(Ink.copy(alpha = .8f))
            .padding(horizontal = 14.dp, vertical = 6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = Color.White, maxLines = 1,
                overflow = TextOverflow.Ellipsis, modifier = Modifier.testTag("immersive_title"))
            Text(artist, style = MaterialTheme.typography.bodySmall, color = Blood, maxLines = 1)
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
                val style = random.nextInt(4)
                val (paper, ink) = when (style) { 0 -> Paper to Ink; 1 -> Blood to Color.White; 2 -> Ink to Color.White; else -> Color.White to Blood }
                val font = when (random.nextInt(3)) { 0 -> MaterialTheme.typography.titleLarge.fontFamily; 1 -> FontFamily.Serif; else -> FontFamily.Monospace }
                val tilt = random.nextInt(-7, 8).toFloat()
                val size = if (word.value.length > 9) base * 9 / word.value.length.coerceAtMost(18) else base
                Text(word.value.uppercase(), fontFamily = font, fontWeight = FontWeight.Black, fontSize = size.sp,
                    lineHeight = (size * 1.15f).sp, color = ink, textAlign = TextAlign.Center,
                    modifier = Modifier.padding(3.dp).graphicsLayer {
                        alpha = if (t > 0f) 1f else 0f
                        scaleX = 1f + (1f - t) * 1.4f
                        scaleY = scaleX
                        rotationZ = tilt + (1f - t) * 18f
                    }.background(paper).padding(horizontal = 8.dp, vertical = 2.dp))
            }
        }
    }
}
