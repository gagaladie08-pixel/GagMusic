@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package com.gagmusic.app.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import android.graphics.drawable.BitmapDrawable
import coil.imageLoader
import coil.request.ImageRequest
import coil.request.SuccessResult
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.*
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.gagmusic.app.data.LyricLine
import com.gagmusic.app.playback.AudioTap
import com.gagmusic.app.ui.theme.LocalEffects
import kotlin.math.*
import kotlin.random.Random

private val Gold = Color(0xFFFFD700)
private val Cream = Color(0xFFFFF8DC)
private val Wine = Color(0xFF8B0000)
private val Red = Color(0xFFFF0044)

/** True while the Bad Angel scene is shown, so the theme's floating overlay stays out of it. */
internal var angelImmersive by androidx.compose.runtime.mutableStateOf(false)

/** A line sung at least twice is treated as the chorus. */
internal fun isChorus(lines: List<LyricLine>, index: Int): Boolean {
    val text = lines.getOrNull(index)?.text?.trim()?.lowercase().orEmpty()
    return text.length > 5 && lines.count { it.text.trim().lowercase() == text } > 1
}

/** Velvet Stage and Bad Angel: verses and chorus live in two different worlds. */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
@Composable
internal fun SignatureScene(velvet: Boolean, title: String, artist: String, lines: List<LyricLine>,
                            active: Int, now: Long, onReveal: () -> Unit,
                            artwork: String = "") {
    val effects = LocalEffects.current
    val line = lines.getOrNull(active)
    val chorus = isChorus(lines, active)
    var first = active
    while (first > 0 && isChorus(lines, first - 1) == chorus) first--
    // 0 when the section starts, 1 once the curtain is open / the crack is complete.
    val section = if (effects) ((now - (lines.getOrNull(first)?.timeMs ?: 0L)) / 1100f).coerceIn(0f, 1f) else 1f
    // No "leaving a chorus" break at the start of a song.
    val cracking = if (!velvet && !chorus && (first <= 0 || !isChorus(lines, first - 1))) 1f else section
    val nextAt = lines.getOrNull(active + 1)?.timeMs ?: line?.endMs ?: ((line?.timeMs ?: 0L) + 4000L)
    val leaving = if (effects && (velvet || active < lines.lastIndex)) (1f - (nextAt - now) / 250f).coerceIn(0f, 1f) else 0f
    val energy = if (effects) AudioTap.energy else 0f
    val time = if (effects) now / 1000f else 0f
    val font = MaterialTheme.typography.titleLarge.fontFamily
    val art = if (velvet) null else rememberAngelArt()
    val stage = if (velvet) rememberVelvetArt() else null
    val context = androidx.compose.ui.platform.LocalContext.current
    val cover by androidx.compose.runtime.produceState<ImageBitmap?>(null, artwork) {
        value = null
        if (!velvet && artwork.isNotEmpty()) {
            val result = context.imageLoader.execute(ImageRequest.Builder(context).data(artwork).size(700).allowHardware(false).build())
            value = ((result as? SuccessResult)?.drawable as? BitmapDrawable)?.bitmap?.asImageBitmap()
        }
    }
    // Where we are in the song: intro, bridge, last chorus or outro.
    val heard = active.coerceIn(0, maxOf(lines.lastIndex, 0))
    val refrains = androidx.compose.runtime.remember(lines) { List(lines.size) { isChorus(lines, it) } }
    val firstAt = lines.firstOrNull()?.timeMs ?: 0L
    val songEnd = lines.lastOrNull()?.let { it.endMs ?: (it.timeMs + 4000L) } ?: 0L
    val intro = !velvet && lines.isNotEmpty() && now < firstAt
    val outro = !velvet && lines.isNotEmpty() && now > songEnd + 1000L
    var block = heard
    while (block > 0 && block <= refrains.lastIndex && refrains[block - 1]) block--
    val finale = !velvet && chorus && (heard..refrains.lastIndex).all { refrains[it] }
    val finaleFrom = lines.getOrNull(block)?.timeMs ?: 0L
    val finaleProgress = if (finale && effects) ((now - finaleFrom).toFloat() / maxOf(songEnd - finaleFrom, 1L)).coerceIn(0f, 1f) else 0f
    // Bad Angel: the screen starts opening 2 s before a chorus.
    val upcoming = (active + 1 until lines.size).firstOrNull { lines[it].text.isNotBlank() }
    val opening = if (velvet || !effects || chorus || upcoming == null || !isChorus(lines, upcoming)) 0f
        else (1f - (lines[upcoming].timeMs - now) / 2000f).coerceIn(0f, 1f)
    // Which verse is playing, and how far into it (0 to 1).
    val here = active.coerceIn(0, maxOf(lines.lastIndex, 0))
    val sung = androidx.compose.runtime.remember(lines) { List(lines.size) { isChorus(lines, it) } }
    val verse = (1..minOf(here, sung.lastIndex)).count { sung[it - 1] && !sung[it] }
    var verseStart = here
    while (verseStart > 0 && verseStart <= sung.lastIndex && !sung[verseStart - 1]) verseStart--
    var verseEnd = here
    while (verseEnd < sung.lastIndex && !sung[verseEnd + 1]) verseEnd++
    val from = lines.getOrNull(verseStart)?.timeMs ?: 0L
    val verseUntil = lines.getOrNull(verseEnd + 1)?.timeMs ?: ((lines.getOrNull(verseEnd)?.timeMs ?: 0L) + 4000L)
    val progress = ((now - from).toFloat() / maxOf(verseUntil - from, 1L)).coerceIn(0f, 1f)
    val bridge = !velvet && !chorus && verse >= 3 && verseEnd < refrains.lastIndex &&
        (verseEnd + 1..refrains.lastIndex).all { refrains[it] }
    androidx.compose.runtime.DisposableEffect(velvet) {
        angelImmersive = true
        onDispose { angelImmersive = false }
    }
    Box(Modifier.fillMaxSize().testTag("immersive_lyrics").clickable(onClick = onReveal)) {
        Canvas(Modifier.fillMaxSize()) {
            when {
                velvet -> velvetStage(stage!!, chorus, section, time, energy)
                intro -> introStage(art!!, if (effects) (now.toFloat() / maxOf(firstAt, 1L)).coerceIn(0f, 1f) else 1f, cover)
                outro -> outroStage(art!!, if (effects) ((now - songEnd - 1000L) / 6000f).coerceIn(0f, 1f) else 0f, time, cover)
                chorus -> {
                    stormStage(art!!, time, energy, cover, finaleProgress)
                    if (finale && effects) embers(time)
                }
                bridge -> vaultStage(art!!, progress, time, cover)
                opening > 0f -> splitStage(art!!, opening, energy, verse, progress, time, cover)
                else -> verseStage(art!!, verse, progress, time, cover)
            }
        }
        Column(Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(top = if (velvet) 66.dp else 8.dp)
            .background(Brush.verticalGradient(if (velvet) listOf(Color(0xFF4A0712), Color(0xFF1A0006)) else listOf(Color.Transparent, Color.Transparent)), RoundedCornerShape(12.dp))
            .border(2.dp, if (velvet) Gold else Color.Transparent, RoundedCornerShape(12.dp))
            .padding(horizontal = 14.dp, vertical = 6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(title, style = MaterialTheme.typography.titleMedium.copy(shadow = Shadow(Color.Black, Offset(0f, 2f), 12f)), color = Cream, maxLines = 1,
                modifier = Modifier.titleMarquee().testTag("immersive_title"))
            Text(artist, style = MaterialTheme.typography.bodySmall, color = if (velvet) Gold else Color(0xFFFF9DB4), maxLines = 1)
        }
        if (intro || outro || line == null || line.text.isBlank()) return@Box
        val words = Regex("\\S+").findAll(line.text).toList()
        val span = ((nextAt - line.timeMs) * .7f).coerceIn(300f, 4000f)
        val base = if (velvet) when { line.text.length <= 18 -> 48; line.text.length <= 32 -> 38; line.text.length <= 50 -> 30; else -> 25 }
            else (if (words.size <= 5) (if (velvet) 50 else 66) else if (words.size <= 11) (if (velvet) 38 else 50) else (if (velvet) 29 else 38)) + if (finale) 14 else if (chorus) 4 else 0
        FlowRow(Modifier.align(if (velvet) Alignment.Center else androidx.compose.ui.BiasAlignment(0f, if (velvet) 0f else .55f)).fillMaxWidth().padding(horizontal = if (velvet) 52.dp else 18.dp)
            .background(Brush.radialGradient(listOf(Color.Black.copy(alpha = if (velvet) 0f else .6f), Color.Transparent)))
            .padding(vertical = 40.dp).graphicsLayer {
            alpha = if (velvet) 1f else 1f - leaving * .6f
            translationY = leaving * (if (velvet) -90f else 120f)
        }, horizontalArrangement = Arrangement.Center) {
            words.forEachIndexed { index, word ->
                val real = line.words.firstOrNull { word.range.first < it.endChar && word.range.last >= it.startChar }
                val start = (real?.startMs ?: (line.timeMs + (span * word.range.first / line.text.length).toLong()))
                    .coerceIn(line.timeMs, line.timeMs + span.toLong())
                val shown = if (chorus) word.value.uppercase() else word.value
                val end = real?.endMs ?: (start + (span * (word.value.length + 1) / line.text.length).toLong())
                val t = if (effects) ((now - start) / 280f).coerceIn(0f, 1f) else 1f
                val singing = now in start until end
                val color = when {
                    velvet -> if (chorus) { if (singing) Color.White else Gold } else { if (singing) Gold else Cream }
                    chorus -> if (index % 2 == 0) Red else Color.White
                    // Flame words in the nave: ash, then fire, then gold turning to embers.
                    verse >= 2 && !bridge -> if (now < start) Color(0xFF8A827C) else if (singing) Color(0xFFFF9A2E)
                        else lerp(Color(0xFFE2BC50), Color(0xFFD9401E), progress)
                    else -> if (singing) Color(0xFFE2BC50) else Color(0xFFFFF8E7)
                }
                // Velvet chorus: the marquee lights the word letter by letter.
                val lit = if (velvet && chorus && effects) (((now - start) / 60).toInt()).coerceIn(0, word.value.length) else word.value.length
                val text = buildAnnotatedString {
                    append(shown.take(lit))
                    withStyle(SpanStyle(color = color.copy(alpha = .15f), shadow = Shadow(Color.Transparent))) { append(shown.drop(lit)) }
                }
                val fit = 6
                val size = if (word.value.length > fit) base * fit / word.value.length.coerceAtMost(16) else base
                Text(text,
                    style = TextStyle(color = color, fontFamily = font, fontSize = size.sp, lineHeight = (size * 1.3f).sp,
                        textAlign = TextAlign.Center,
                        shadow = if (chorus || singing) Shadow(if (velvet) Color(0xFFFF8C00) else if (color == Red) Color.Black else Red, Offset(0f, 0f), 30f)
                            else Shadow(Color.Black, Offset(2f, 4f), 10f)),
                    modifier = Modifier.padding(horizontal = 5.dp).graphicsLayer {
                        val left = 1f - t
                        alpha = if (velvet) t else .55f + .45f * t
                        when {
                            velvet -> {
                                translationY = left * 80f; rotationX = left * 70f
                                scaleX = if (singing) 1.08f else 1f
                                scaleY = scaleX
                            }
                            chorus -> {
                                scaleX = 1f + sin(t * PI.toFloat()) * .25f + if (singing) energy * .1f else 0f
                                scaleY = scaleX
                                translationX = sin(time * 40f + index) * energy * 6f
                            }
                            bridge -> {
                                // Each word falls with the rain once it has been sung.
                                val drop = ((now - end - 300L) / 900f).coerceIn(0f, 1f)
                                translationY = drop * drop * 500f
                                rotationZ = drop * ((index % 3) - 1) * 35f
                                alpha = (.55f + .45f * t) * (1f - drop)
                            }
                            else -> { scaleX = 1f + sin(t * PI.toFloat()) * .15f; scaleY = scaleX }
                        }
                    })
            }
        }
    }
}

