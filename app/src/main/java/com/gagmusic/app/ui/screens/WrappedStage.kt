package com.gagmusic.app.ui.screens

import android.content.Context
import android.media.AudioManager
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.gagmusic.app.data.Track
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** Two decks: the next song rises while the previous one leaves, so there is never a hole between them. */
internal class WrappedMixer(context: Context, private val scope: CoroutineScope) {
    private val decks = List(2) { ExoPlayer.Builder(context).build().apply { repeatMode = Player.REPEAT_MODE_ONE; volume = 0f } }
    private val audio = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private var active = 0
    private var fade: Job? = null
    var current by mutableStateOf<Track?>(null)
        private set

    init {
        @Suppress("DEPRECATION")
        audio.requestAudioFocus(null, AudioManager.STREAM_MUSIC, AudioManager.AUDIOFOCUS_GAIN)
    }

    fun play(track: Track) {
        // A song that is only known to Nova Stats has no file: the music simply carries on.
        if (track.id.startsWith("nova:") || track.id == current?.id) return
        current = track
        fade?.cancel()
        val leaving = decks[active]
        active = 1 - active
        val coming = decks[active]
        coming.volume = 0f
        coming.setMediaItem(MediaItem.fromUri(track.id), track.durationMs / 3)
        coming.prepare(); coming.play()
        fade = scope.launch {
            var waited = 0
            while (coming.playbackState != Player.STATE_READY && waited++ < 40) delay(25)
            val from = leaving.volume
            for (step in 1..STEPS) {
                val x = step / STEPS.toFloat() * (PI / 2).toFloat()
                // Equal power: the loudness stays level across the change.
                coming.volume = sin(x); leaving.volume = from * cos(x)
                delay(FADE_MS / STEPS)
            }
            leaving.stop()
        }
    }

    fun fadeOut() {
        fade?.cancel()
        current = null
        fade = scope.launch {
            val from = decks.map { it.volume }
            for (step in STEPS - 1 downTo 0) {
                decks.forEachIndexed { i, deck -> deck.volume = from[i] * step / STEPS }
                delay(20)
            }
            decks.forEach { it.stop() }
        }
    }

    fun release() {
        fade?.cancel()
        decks.forEach { it.release() }
        @Suppress("DEPRECATION")
        audio.abandonAudioFocus(null)
    }

    private companion object { const val STEPS = 48; const val FADE_MS = 2_400L }
}

/**
 * Behind every chapter: the current cover spread over the whole screen, out of focus and slowly moving,
 * tinted with the colours of the lot, and the lot's own light effect over it.
 */
@Composable
internal fun Backdrop(track: Track?, colors: List<Color>, chapter: Int) {
    val motion = rememberInfiniteTransition(label = "fond")
    val drift by motion.animateFloat(0f, 1f, infiniteRepeatable(tween(14_000, easing = LinearEasing), RepeatMode.Reverse), label = "dérive")
    val turn by motion.animateFloat(0f, 1f, infiniteRepeatable(tween(9_000, easing = LinearEasing)), label = "tour")
    val context = LocalContext.current
    Box(Modifier.fillMaxSize().background(colors.first())) {
        Crossfade(track, animationSpec = tween(2_000), label = "pochette") { shown ->
            if (shown != null) AsyncImage(
                // Loaded very small then stretched: a soft focus that works on every Android version.
                ImageRequest.Builder(context).data(shown.artwork).size(24).build(), null,
                Modifier.fillMaxSize().graphicsLayer { scaleX = 1.2f + drift * .3f; scaleY = scaleX; translationX = (drift - .5f) * 120f },
                contentScale = ContentScale.Crop,
            )
        }
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(colors.first().copy(alpha = .85f), colors.last().copy(alpha = .55f), colors.first().copy(alpha = .92f)))))
        Canvas(Modifier.fillMaxSize()) {
            val light = colors.last()
            val w = size.width; val h = size.height
            when {
                chapter < 5 -> listOf(.15f, .85f).forEachIndexed { i, x ->
                    rotate((if (i == 0) -1 else 1) * (12f + drift * 24f), Offset(w * x, 0f)) {
                        drawLine(Brush.verticalGradient(listOf(Color(0x66FFE5A3), Color.Transparent)), Offset(w * x, 0f), Offset(w * x, h), 90.dp.toPx())
                    }
                }
                chapter < 10 -> for (i in 0..14) {
                    val y = ((i / 15f + turn) % 1f) * h
                    drawLine(Color(0x3322D3EE), Offset(0f, y), Offset(w, y), if (i % 5 == 0) 6f else 2f)
                }
                chapter < 13 -> for (i in -4..8) {
                    val x = i * w / 5 + drift * w / 3
                    drawLine(Color(0x22FF2D55), Offset(x, 0f), Offset(x - w / 2, h), if (i % 3 == 0) 30f else 6f)
                }
                chapter < 20 -> for (i in 0 until 12) rotate(i * 30f + turn * 30f, Offset(w / 2, h * .08f)) {
                    drawLine(Brush.verticalGradient(listOf(light.copy(alpha = .5f), Color.Transparent), 0f, h), Offset(w / 2, h * .08f), Offset(w / 2, h * 1.2f), 26f)
                }
                chapter < 23 -> for (i in 1..9) drawCircle(Color(0x22E9C46A), i * w / 7 + turn * w / 7, Offset(w, h * .15f), style = Stroke(5f))
                else -> for (i in 0..17) {
                    val x = (i * 137 % 100) / 100f * w
                    val y = h - ((i * 61 % 100) / 100f + turn) % 1f * h
                    drawCircle(Color.White.copy(alpha = .10f), 14f + i % 5 * 12f, Offset(x, y))
                }
            }
        }
    }
}
