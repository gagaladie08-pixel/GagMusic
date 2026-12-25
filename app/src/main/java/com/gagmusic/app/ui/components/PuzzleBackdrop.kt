package com.gagmusic.app.ui.components

import android.graphics.drawable.BitmapDrawable
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import coil.imageLoader
import coil.request.ImageRequest
import coil.request.SuccessResult
import com.gagmusic.app.playback.AudioTap
import com.gagmusic.app.ui.theme.*
import kotlin.math.*
import kotlin.random.Random

/** edge: profile shared by two neighbours, so the pieces always tile. motion: how they leave. */
private data class Cut(val columns: Int, val jitter: Float, val edge: List<Pair<Float, Float>>, val motion: Int)

private fun flat() = emptyList<Pair<Float, Float>>()
private fun knob(h: Float) = listOf(.38f to 0f, .32f to h, .5f to h * 1.35f, .68f to h, .62f to 0f)
private fun wave(h: Float) = List(7) { val x = (it + 1) / 8f; x to sin(x * 2 * PI.toFloat()) * h }

private fun cutFor(id: String) = when (id) {
    "cyber" -> Cut(5, 0f, listOf(.3f to 0f, .4f to .16f, .6f to .16f, .7f to 0f), 0)
    "disco" -> Cut(5, 0f, knob(.18f), 1)
    "villain" -> Cut(4, .34f, flat(), 2)
    "queen" -> Cut(4, 0f, listOf(.25f to .16f, .38f to .04f, .5f to .22f, .62f to .04f, .75f to .16f), 3)
    "y2k" -> Cut(4, 0f, knob(.24f), 3)
    "velvet" -> Cut(4, 0f, wave(.1f), 2)
    "venom" -> Cut(5, .22f, listOf(.25f to .18f, .5f to -.18f, .75f to .18f), 0)
    "cloud" -> Cut(4, .08f, wave(.17f), 3)
    "solara" -> Cut(5, .15f, listOf(.5f to .2f), 0)
    "chaos" -> Cut(6, .4f, listOf(.45f to -.14f), 4)
    "survivor" -> Cut(5, 0f, listOf(.5f to .35f), 1)
    "rainbow" -> Cut(5, .3f, listOf(.5f to -.22f), 1)
    "revolution" -> Cut(4, 0f, listOf(.33f to 0f, .33f to .14f, .67f to .14f, .67f to 0f), 4)
    "african" -> Cut(5, 0f, listOf(.25f to .14f, .5f to 0f, .75f to -.14f), 1)
    "angel" -> Cut(4, .12f, listOf(.2f to .1f, .5f to .17f, .8f to .1f), 3)
    else -> Cut(4, 0f, knob(.2f), 0)
}

@Composable
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
internal fun PuzzleBackdrop(artwork: String, playing: Boolean, modifier: Modifier = Modifier, medley: Boolean = false, calm: Boolean = false) {
    val context = LocalContext.current
    val spec = LocalUniverse.current
    val effects = LocalEffects.current
    val image by produceState<ImageBitmap?>(null, artwork) {
        value = null
        if (artwork.isNotEmpty()) {
            val result = context.imageLoader.execute(ImageRequest.Builder(context).data(artwork).size(900).allowHardware(false).build())
            value = ((result as? SuccessResult)?.drawable as? BitmapDrawable)?.bitmap?.asImageBitmap()
        }
    }
    var phase by remember(artwork) { mutableFloatStateOf(0f) }
    // With [medley] each song opens on the theme's show, then the shows follow the music.
    val sequence = remember(artwork, spec.id, medley) { ShowSequencer(spec.id) }
    var show by remember(sequence) { mutableStateOf(sequence.current) }
    val cache = remember { HashMap<Pair<String, androidx.compose.ui.geometry.Size>, List<Piece>>() }
    var pulse by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(playing, effects, sequence) {
        var last = 0L
        var energy = 0f
        while (playing && effects) withFrameNanos { now ->
            val dt = if (last == 0L) 0f else ((now - last) / 1e9f).coerceAtMost(.05f)
            last = now
            energy += (AudioTap.energy - energy) * .08f
            if (medley) pulse = AudioTap.rhythm.pulse(android.os.SystemClock.elapsedRealtime())
            // The great heart lingers so that several beats can be seen.
            val beating = medley && show == "survivor" && AudioTap.rhythm.tempo.confidence >= .35f && phase > .50f && phase < .63f
            // [calm] pages turn at one slow pace, music or not: a cycle lasts eighteen seconds.
            val speed = if (calm) 1f / 18f else .07f + energy * .55f
            val following = (phase + dt * speed * (if (beating) .3f else 1f)) % 1f
            // A cycle ends on the whole picture: changing show there leaves no visible cut.
            if (medley && following < phase) show = sequence.next(AudioTap.rhythm.tempo)
            phase = following
        }
    }
    val cut = cutFor(spec.id)
    // Some themes have their own pieces and choreography; the others keep the jigsaw below.
    if (show in showThemes) {
        Canvas(modifier.fillMaxSize().clipToBounds()) {
            val bitmap = image ?: return@Canvas
            val scale = max(size.width / bitmap.width, size.height / bitmap.height)
            val dst = IntSize((bitmap.width * scale).toInt(), (bitmap.height * scale).toInt())
            val at = IntOffset(((size.width - dst.width) / 2).toInt(), ((size.height - dst.height) / 2).toInt())
            val pieces = cache.getOrPut(show to size) { showPieces(show, size.width, size.height) }
            drawShow(show, phase, pieces, bitmap, at, dst, spec.accent, if (medley) pulse else null)
        }
        return
    }
    // Flying pieces stay inside the screen area that asked for them.
    Canvas(modifier.fillMaxSize().clipToBounds()) {
        val bitmap = image ?: return@Canvas
        val cols = cut.columns
        val cell = max(size.width / cols, 1f)
        val rows = ceil(size.height / cell).toInt()
        val cellH = size.height / rows
        fun vertex(c: Int, r: Int): Offset {
            val random = Random(c * 97 + r * 31)
            val jx = if (c == 0 || c == cols) 0f else (random.nextFloat() - .5f) * cut.jitter
            val jy = if (r == 0 || r == rows) 0f else (random.nextFloat() - .5f) * cut.jitter
            return Offset((c + jx) * cell, (r + jy) * cellH)
        }
        fun Path.edge(a: Offset, b: Offset, border: Boolean, reverse: Boolean) {
            if (!border) (if (reverse) cut.edge.asReversed() else cut.edge).forEach { (t, h) ->
                // The profile is defined from the edge's canonical start, whichever way it is walked.
                val from = if (reverse) b else a
                val d = (if (reverse) a else b) - from
                val p = from + d * t + Offset(-d.y, d.x) * h
                lineTo(p.x, p.y)
            }
            lineTo(b.x, b.y)
        }
        // Centre-crop of the cover over the whole screen.
        val scale = max(size.width / bitmap.width, size.height / bitmap.height)
        val dst = IntSize((bitmap.width * scale).toInt(), (bitmap.height * scale).toInt())
        val at = IntOffset(((size.width - dst.width) / 2).toInt(), ((size.height - dst.height) / 2).toInt())
        for (r in 0 until rows) for (c in 0 until cols) {
            val a = vertex(c, r); val b = vertex(c + 1, r); val d = vertex(c + 1, r + 1); val e = vertex(c, r + 1)
            val path = Path().apply {
                moveTo(a.x, a.y)
                edge(a, b, r == 0, false); edge(b, d, c + 1 == cols, false)
                edge(d, e, r + 1 == rows, true); edge(e, a, c == 0, true)
                close()
            }
            val random = Random(c * 53 + r * 193 + 7)
            val delay = random.nextFloat() * .35f
            // Cycle: hold assembled, break apart, rebuild.
            val wave = sin(PI.toFloat() * ((phase - .25f - delay * .3f) / .65f).coerceIn(0f, 1f))
            val k = wave * wave
            val centre = (a + d) / 2f
            val away = centre - center
            val side = if ((c + r) % 2 == 0) 1f else -1f
            val move = when (cut.motion) {
                0 -> away * 1.1f
                1 -> Offset(-away.y, away.x) * .9f + away * .4f
                2 -> Offset(side * cell * .4f, size.height * (.3f + delay))
                3 -> Offset(sin(delay * 20) * cell, -size.height * (.25f + delay))
                else -> Offset(side * size.width * (.5f + delay), 0f)
            }
            val turn = (random.nextFloat() - .5f) * 300f
            withTransform({
                translate(move.x * k, move.y * k)
                rotate(turn * k, centre)
                scale(1f - .4f * k, 1f - .4f * k, centre)
            }) {
                clipPath(path) { drawImage(bitmap, dstOffset = at, dstSize = dst, alpha = 1f - .3f * k) }
                if (k > .01f) drawPath(path, spec.accent.copy(alpha = k), style = Stroke(spec.curveWidth * density))
            }
        }
    }
}
