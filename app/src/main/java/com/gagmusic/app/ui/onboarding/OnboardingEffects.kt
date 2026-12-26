package com.gagmusic.app.ui.onboarding

import android.media.AudioManager
import android.media.ToneGenerator
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.random.Random

internal const val DEMO_COUNT = 1284
private const val VOLUME = 60
private const val TONE_MS = 90
private const val DEPTH = 7

/** Petit son système, silencieux si l'appareil ne peut pas créer le générateur. */
@Composable
internal fun rememberSound(): (Int) -> Unit {
    val generator = remember { runCatching { ToneGenerator(AudioManager.STREAM_MUSIC, VOLUME) }.getOrNull() }
    DisposableEffect(generator) { onDispose { generator?.release() } }
    return { tone -> generator?.startTone(tone, TONE_MS) }
}

@Composable
internal fun Particles() {
    val seeds = remember { List(40) { Offset(Random.nextFloat(), Random.nextFloat()) } }
    val color = MaterialTheme.colorScheme.primary
    val time by rememberInfiniteTransition(label = "particles")
        .animateFloat(0f, 1f, infiniteRepeatable(tween(12000, easing = LinearEasing)), label = "time")
    Canvas(Modifier.fillMaxSize()) {
        seeds.forEach {
            val y = (it.y - time + 1f) % 1f
            drawCircle(color.copy(alpha = .5f), 3f + it.x * 4f, Offset(it.x * size.width, y * size.height))
        }
    }
}

@Composable
internal fun Flash(key: Any?) {
    val alpha = remember { Animatable(0f) }
    LaunchedEffect(key) {
        if (key == null) return@LaunchedEffect
        alpha.snapTo(1f)
        alpha.animateTo(0f, tween(600))
    }
    if (alpha.value > 0f) Box(Modifier.fillMaxSize().background(Color.White.copy(alpha = alpha.value)))
}

/** Pierre grise en relief avec un contour doré. */
@Composable
internal fun StoneTitle(gold: Brush) {
    val base = TextStyle(fontSize = 60.sp, fontWeight = FontWeight.Black)
    Box {
        for (i in DEPTH downTo 1) Text("GagMusic", Modifier.offset(i.dp, i.dp), style = base.copy(color = Color(0xFF3A3A3A)))
        Text("GagMusic", style = base.copy(brush = Brush.verticalGradient(listOf(Color(0xFFD8D8D8), Color(0xFF6E6E6E)))))
        Text("GagMusic", style = base.copy(brush = gold, drawStyle = Stroke(4f)))
    }
}

@Composable
internal fun DemoGalaxy() {
    val colors = MaterialTheme.colorScheme
    Canvas(Modifier.fillMaxSize()) {
        repeat(40) {
            val radius = 60f + it * 11f
            val center = Offset(size.width / 2 + kotlin.math.cos(it * 2.4f) * radius, size.height * .35f + kotlin.math.sin(it * 2.4f) * radius)
            drawCircle(if (it % 2 == 0) colors.primary else colors.secondary, 24f, center)
        }
    }
}
