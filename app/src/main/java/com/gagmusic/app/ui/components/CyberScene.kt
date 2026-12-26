@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package com.gagmusic.app.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CutCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.gagmusic.app.data.LyricLine
import com.gagmusic.app.playback.AudioTap
import com.gagmusic.app.ui.theme.LocalEffects
import android.graphics.drawable.BitmapDrawable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import coil.imageLoader
import coil.request.ImageRequest
import coil.request.SuccessResult
import androidx.compose.ui.text.rememberTextMeasurer
import kotlin.math.*
import kotlin.random.Random

// Cyber Nova palette (conception fiche 21).
private val Pink = Color(0xFFFF006E)
private val Blue = Color(0xFF00B4FF)
private val Purple = Color(0xFFBD00FF)
private val Night = Color(0xFF050510)
private val Panel = Color(0xFF0D0D2B)
private val Frost = Color(0xFFF0F0FF)
private val Cyan = Color(0xFF00FFF0)

private const val GLYPHS = "01<>/#%&*+=?"

/**
 * A word being decoded: the first letters are already clear, the others are still machine noise.
 * Punctuation is never scrambled, and the length never changes.
 */
internal fun decodeWord(word: String, progress: Float, seed: Int): String {
    if (progress >= 1f) return word
    val clear = (word.length * progress.coerceAtLeast(0f)).toInt()
    val random = Random(seed)
    return buildString {
        word.forEachIndexed { i, c ->
            append(if (i < clear || !c.isLetterOrDigit()) c else GLYPHS[random.nextInt(GLYPHS.length)])
        }
    }
}

/** Cyber Nova, "l'Éveil": a system wakes up, from the first scan of the cover to the disconnection. */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
@Composable
internal fun CyberScene(artwork: String, title: String, artist: String, lines: List<LyricLine>, active: Int, now: Long, onReveal: () -> Unit) {
    DisposableEffect(Unit) { angelImmersive = true; onDispose { angelImmersive = false } }
    val context = LocalContext.current
    val cover by produceState<ImageBitmap?>(null, artwork) {
        value = null
        if (artwork.isNotEmpty()) {
            val result = context.imageLoader.execute(ImageRequest.Builder(context).data(artwork).size(600).allowHardware(false).build())
            value = ((result as? SuccessResult)?.drawable as? BitmapDrawable)?.bitmap?.asImageBitmap()
        }
    }
    val effects = LocalEffects.current
    val measurer = rememberTextMeasurer()
    val line = lines.getOrNull(active)
    val plan = remember(lines) { cyberPlan(lines, BooleanArray(lines.size) { isChorus(lines, it) }) }
    val first0 = lines.firstOrNull()?.timeMs ?: 0L
    val finish = lines.lastOrNull()?.let { it.endMs ?: (it.timeMs + 6000L) } ?: Long.MAX_VALUE
    val ended = active >= lines.lastIndex && now > finish
    val intro = lines.isNotEmpty() && now < first0
    val world = when { ended -> Nova.OFF; intro -> Nova.INTRO; else -> plan.getOrNull(active) ?: Nova.PAUSE }
    val chorus = world == Nova.CORE || world == Nova.CIRCUIT || world == Nova.STAR
    // The block of lines that share this world.
    var from = active.coerceAtLeast(0)
    while (from > 0 && plan.getOrNull(from - 1) == world) from--
    var last = active.coerceAtLeast(0)
    while (last < lines.lastIndex && plan.getOrNull(last + 1) == world) last++
    val began = when (world) { Nova.INTRO -> 0L; Nova.OFF -> finish; else -> lines.getOrNull(from)?.timeMs ?: 0L }
    val closes = when (world) { Nova.INTRO -> first0; Nova.OFF -> finish + 5000L; else -> lines.getOrNull(last + 1)?.timeMs ?: finish }
    val progress01 = ((now - began).toFloat() / (closes - began).coerceAtLeast(1L)).coerceIn(0f, 1f)
    // The laser starts half a second early, so that the new world lands on its line.
    val coming = when { intro -> plan.firstOrNull(); ended -> null; else -> plan.getOrNull(active + 1) ?: Nova.OFF }
    val changeAt = if (intro) first0 else lines.getOrNull(active + 1)?.timeMs ?: finish
    val sweep = if (effects && coming != null && coming != world && changeAt - now in 0L..500L) 1f - (changeAt - now) / 500f else 0f
    val glitch = if (effects && !intro && now - began in 0L..280L) (now - began) / 280f else 1f
    val energy = if (effects) AudioTap.energy else 0f
    val time = if (effects) now / 1000f else 0f
    val song = if (finish == Long.MAX_VALUE) 0f else (now.toFloat() / finish).coerceIn(0f, 1f)
    var pivot by remember { mutableStateOf(0f) }
    val font = MaterialTheme.typography.titleLarge.fontFamily

    val text = if (ended || intro) "" else line?.text.orEmpty()
    val words = Regex("\\S+").findAll(text).toList()
    val nextAt = lines.getOrNull(active + 1)?.timeMs ?: line?.endMs ?: ((line?.timeMs ?: 0L) + 4000L)
    val span = ((nextAt - (line?.timeMs ?: 0L)) * .7f).coerceIn(300f, 4000f)
    val starts = words.map { word ->
        val l = line ?: return@map 0L
        val real = l.words.firstOrNull { word.range.first < it.endChar && word.range.last >= it.startChar }
        (real?.startMs ?: (l.timeMs + (span * word.range.first / text.length).toLong())).coerceIn(l.timeMs, l.timeMs + span.toLong())
    }
    val leaving = if (effects && line != null) (1f - (nextAt - now) / 220f).coerceIn(0f, 1f) else 0f

    BoxWithConstraints(Modifier.fillMaxSize().testTag("immersive_lyrics").clickable(onClick = onReveal)
        // In the pauses: hold, then drag to turn the city.
        .holdThenDrag(accepts = { _, _ -> world == Nova.PAUSE }, onStart = {},
            onDrag = { pivot = (pivot + it.positionChange().x / 1200f).coerceIn(-.45f, .45f) }, onEnd = {})) {
        val screen = maxWidth.value
        Canvas(Modifier.fillMaxSize()) {
            fun show(kind: Nova, p: Float) {
                val turn = if (kind == Nova.PAUSE) pivot else 0f
                when (kind) {
                    Nova.INTRO -> { cityWorld(cover, time, energy, 0f); drawIntro(cover, if (effects) p else 1f) }
                    Nova.VERSE -> { cityWorld(cover, time, energy, 0f); hologram(cover, size.width * .36f, size.height * .24f, size.width * .28f, .55f - .4f * song, time) }
                    Nova.DRONE -> { drone(cover, time); hologram(cover, size.width * .39f, size.height * .2f, size.width * .22f, .55f - .4f * song, time) }
                    Nova.CORE -> tunnel(cover, time, energy)
                    Nova.CIRCUIT -> circuit(cover, if (effects) p else 1f, time)
                    Nova.STAR -> supernova(cover, if (effects) p else .5f, time, energy)
                    Nova.PAUSE -> {
                        cityWorld(cover, time, energy, turn)
                        val wide = size.width * .5f * abs(cos(time * .7f)).coerceAtLeast(.08f)
                        hologram(cover, (size.width - wide) / 2 + turn * size.width * .2f, size.height * .22f, wide, .4f - .3f * song, time, size.width * .5f)
                    }
                    Nova.OFF -> {
                        cityWorld(cover, time, energy, 0f)
                        // The pieces come back together, then the districts go dark one by one.
                        hologram(cover, size.width * .25f, size.height * .24f, size.width * .5f, if (effects) .8f * (1f - p * 3f).coerceAtLeast(0f) else 0f, time)
                        val off = if (effects) ((p - .25f) / .75f).coerceIn(0f, 1f) * 9f else 0f
                        listOf(0, 7, 2, 5, 1, 6, 3, 4).forEachIndexed { n, district ->
                            val dark = (off - n).coerceIn(0f, 1f)
                            drawRect(Night, Offset(district * size.width / 8, 0f), Size(size.width / 8 + 1f, size.height), alpha = dark * .93f)
                        }
                    }
                }
            }
            if (sweep > 0f && coming != null) {
                val cut = size.height * sweep
                clipRect(top = cut) { show(world, progress01) }
                clipRect(bottom = cut) { show(coming, 0f) }
                drawRect(Brush.verticalGradient(listOf(Color.Transparent, Cyan, Color.Transparent), cut - 30f, cut + 30f), Offset(0f, cut - 30f), Size(size.width, 60f))
                drawLine(Frost, Offset(0f, cut), Offset(size.width, cut), 2.dp.toPx())
            } else show(world, progress01)
            scanlines(time)
        }
        if (intro) Text("CONNEXION…  ${(progress01 * 100).toInt()} %", Modifier.align(BiasAlignment(0f, .3f)),
            style = TextStyle(fontFamily = font, fontSize = 16.sp, fontWeight = FontWeight.Black, color = Cyan))
        if (text.isNotBlank()) {
            val longest = words.maxOfOrNull { it.value.length } ?: 1
            val base = when { text.length <= 20 -> 38f; text.length <= 40 -> 31f; text.length <= 70 -> 25f; else -> 20f } + if (chorus) 4f else 0f
            val guess = minOf(base, (screen - 76f) / (longest * .9f) / LocalDensity.current.fontScale)
            val widest = words.maxOfOrNull { measurer.measure(it.value, TextStyle(fontFamily = font, fontWeight = FontWeight.Black, fontSize = guess.sp)).size.width } ?: 0
            val room = with(LocalDensity.current) { (screen - 110f).dp.toPx() }
            val points = if (widest > room) guess * room / widest else guess
            val style = TextStyle(fontFamily = font, fontWeight = FontWeight.Black, fontSize = points.sp,
                lineHeight = (points * 1.45f).sp, textAlign = TextAlign.Center)
            val shown = starts.count { now >= it }
            val progress = if (!effects || words.isEmpty()) 1f else shown.toFloat() / words.size
            Column(Modifier.align(BiasAlignment(0f, when (world) { Nova.DRONE -> .5f; Nova.CIRCUIT, Nova.STAR -> .66f; else -> .05f })).fillMaxWidth().padding(horizontal = 18.dp)
                .drawBehind { if (world == Nova.VERSE) viewfinder(progress) }
                .background(Brush.radialGradient(listOf(Night.copy(alpha = .8f), Color.Transparent)))
                .padding(horizontal = 16.dp, vertical = 22.dp),
                horizontalAlignment = Alignment.CenterHorizontally) {
                Text(if (chorus) "// SURCHARGE //" else "// DÉCODAGE //",
                    style = TextStyle(fontFamily = font, fontSize = 10.sp, letterSpacing = 3.sp, color = if (chorus) Pink else Cyan))
                Spacer(Modifier.height(14.dp))
                FlowRow(Modifier.fillMaxWidth().drawWithContent {
                    if (leaving <= 0f) drawContent() else {
                        val slices = 8
                        val tall = size.height / slices
                        repeat(slices) { i ->
                            val side = if (i % 2 == 0) 1f else -1f
                            clipRect(left = -size.width, top = i * tall, right = size.width * 2, bottom = (i + 1) * tall) {
                                translate(left = side * leaving * leaving * size.width) { this@drawWithContent.drawContent() }
                            }
                        }
                    }
                }, horizontalArrangement = Arrangement.Center) {
                    words.forEachIndexed { i, word ->
                        val t = if (effects) ((now - starts[i]) / 260f).coerceIn(0f, 1f) else 1f
                        val value = if (chorus) word.value.uppercase() else word.value
                        val singing = effects && t > 0f && i == shown - 1
                        Box(Modifier.padding(horizontal = if (world == Nova.DRONE) 3.dp else 6.dp).graphicsLayer {
                            alpha = if (t > 0f) 1f else .12f
                            if (chorus) {
                                scaleX = 1f + (1f - t) * .6f + if (singing) energy * .08f else 0f
                                scaleY = scaleX
                            }
                        }.then(if (world == Nova.DRONE) Modifier.padding(vertical = 3.dp).background(Panel.copy(alpha = .9f))
                            .border(1.dp, if (t > 0f) Pink else Purple).padding(horizontal = 8.dp) else Modifier)) {
                            if (chorus) {
                                // Split hologram: fuchsia and cyan ghosts drift apart with the sound.
                                val split = when {
                                    !effects -> 1f
                                    t <= 0f -> 16f + energy * 5f
                                    else -> 1f + energy * 1.5f + (1f - t) * 12f
                                }
                                Text(value, style = style.copy(color = Pink.copy(alpha = .85f)), maxLines = 1, softWrap = false,
                                    modifier = Modifier.graphicsLayer { translationX = -split * density })
                                Text(value, style = style.copy(color = Cyan.copy(alpha = .85f)), maxLines = 1, softWrap = false,
                                    modifier = Modifier.graphicsLayer { translationX = split * density })
                                Text(value, style = style.copy(color = Frost, shadow = Shadow(Night, Offset.Zero, 14f)), maxLines = 1, softWrap = false)
                            } else {
                                // The invisible final word keeps the line still while the glyphs change.
                                Text(value, style = style.copy(color = Color.Transparent), maxLines = 1, softWrap = false)
                                Text(decodeWord(value, t, i * 97 + (now / 60).toInt()),
                                    style = style.copy(color = if (t < 1f || singing) Cyan else Frost,
                                        shadow = Shadow(if (singing) Cyan else Blue, Offset.Zero, if (singing) 26f else 10f)),
                                    maxLines = 1, softWrap = false, overflow = TextOverflow.Visible,
                                    modifier = Modifier.matchParentSize())
                            }
                        }
                    }
                }
            }
        }
        if (glitch < 1f) Canvas(Modifier.fillMaxSize()) { glitchBands(glitch) }
        val hud = CutCornerShape(topStart = 16.dp, bottomEnd = 16.dp)
        Column(Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(top = 8.dp, start = 24.dp, end = 24.dp)
            .background(Panel.copy(alpha = .9f), hud).border(1.5.dp, Brush.horizontalGradient(listOf(Cyan, Pink)), hud)
            .padding(horizontal = 22.dp, vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = Frost, maxLines = 1,
                modifier = Modifier.titleMarquee().testTag("immersive_title"))
            Text(artist, style = MaterialTheme.typography.bodySmall, color = Cyan, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}


/** The cover, or a neon square while it is missing. [src] and [dst] are in pixels. */
private fun DrawScope.piece(cover: ImageBitmap?, column: Int, row: Int, count: Int, x: Float, y: Float, wide: Float, tall: Float, alpha: Float = 1f) {
    if (wide < 1f || tall < 1f || alpha <= 0f) return
    if (cover == null) {
        drawRect(if ((column + row) % 2 == 0) Purple else Blue, Offset(x, y), Size(wide, tall), alpha = alpha * .6f)
        return
    }
    val w = (cover.width / count).coerceAtLeast(1)
    val h = (cover.height / count).coerceAtLeast(1)
    drawImage(cover, IntOffset(column * w, row * h), IntSize(w, h), IntOffset(x.toInt(), y.toInt()),
        IntSize(ceil(wide).toInt(), ceil(tall).toInt()), alpha = alpha.coerceIn(0f, 1f))
}

/** The cover as a hologram: sliced and noisy while the system is still waking up. */
private fun DrawScope.hologram(cover: ImageBitmap?, x: Float, y: Float, wide: Float, noise: Float, time: Float, tall: Float = wide) {
    val slices = 24
    val random = Random((time * 8f).toInt())
    for (i in 0 until slices) {
        val shift = if (random.nextFloat() < noise) (random.nextFloat() - .5f) * wide * noise * .4f else 0f
        val top = y + i * tall / slices
        if (cover == null) drawRect(Blue, Offset(x + shift, top), Size(wide, tall / slices), alpha = .3f)
        else drawImage(cover, IntOffset(0, i * cover.height / slices), IntSize(cover.width, cover.height / slices),
            IntOffset((x + shift).toInt(), top.toInt()), IntSize(wide.toInt().coerceAtLeast(1), ceil(tall / slices).toInt()), alpha = .95f - noise * .4f)
    }
    drawRect(Cyan, Offset(x, y), Size(wide, tall), alpha = .8f, style = Stroke(2.dp.toPx()))
}

private fun DrawScope.drawIntro(cover: ImageBitmap?, progress: Float) {
    val side = size.width * .72f
    val left = (size.width - side) / 2
    val top = size.height * .17f
    val scanned = top + side * (progress * 1.15f).coerceAtMost(1f)
    drawRect(Night, Offset(left, top), Size(side, side), alpha = .8f)
    clipRect(bottom = scanned) { hologram(cover, left, top, side, .5f * (1f - progress), progress * 6f) }
    for (i in 1 until 12) drawLine(Cyan, Offset(left, top + i * side / 12), Offset(left + side, top + i * side / 12), 1f, alpha = .2f)
    drawRect(Cyan, Offset(left, top), Size(side, side), alpha = .5f, style = Stroke(2.dp.toPx()))
    drawLine(Cyan, Offset(left - side * .08f, scanned), Offset(left + side * 1.08f, scanned), 3.dp.toPx())
}

/** Flying between towers whose walls carry the scanned cover. */
private fun DrawScope.drone(cover: ImageBitmap?, time: Float) {
    val w = size.width
    val h = size.height
    drawRect(Brush.verticalGradient(listOf(Night, Panel, Color(0xFF230838))))
    val eye = Offset(w / 2, h * .42f)
    for (i in -5..5) drawLine(Cyan, eye, Offset(w / 2 + i * w * .36f, h), 2f, alpha = .3f)
    val paint = android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG)
    val step = 1.1f
    val travel = (time * .45f) % step
    fun wall(index: Int, side: Float, mirrored: Boolean) {
        // A wall leaves the screen completely while a new one comes from the far end.
        val start = step + index * step - travel
        val far = start + step * .8f
        val near = start.coerceAtLeast(.12f)
        if (far <= near) return
        fun at(z: Float, y: Float) = Offset(eye.x + side * w * .5f / z, eye.y + h * (if (mirrored) .9f - y else y) / z)
        val corners = if (side < 0) listOf(at(near, -.4f), at(far, -.4f), at(far, .45f), at(near, .45f))
            else listOf(at(far, -.4f), at(near, -.4f), at(near, .45f), at(far, .45f))
        val path = Path().apply { moveTo(corners[0].x, corners[0].y); corners.drop(1).forEach { lineTo(it.x, it.y) }; close() }
        if (!mirrored) drawPath(path, Night)
        if (cover != null) {
            val bitmap = cover.asAndroidBitmap()
            val bw = bitmap.width.toFloat()
            val bh = bitmap.height.toFloat()
            // The part of the wall already behind us is cut from the picture too.
            val passed = ((near - start) / (far - start)) * bw
            val left = if (side < 0) passed else 0f
            val right = if (side < 0) bw else bw - passed
            val matrix = android.graphics.Matrix()
            matrix.setPolyToPoly(floatArrayOf(left, 0f, right, 0f, right, bh, left, bh), 0,
                corners.flatMap { listOf(it.x, it.y) }.toFloatArray(), 0, 4)
            // Only the nearest walls are in full colour, so the words stay readable.
            val light = 220 / (1f + (start - .75f).coerceAtLeast(0f) * 1.4f)
            paint.alpha = (if (mirrored) light * .35f else light).toInt()
            drawIntoCanvas { it.nativeCanvas.drawBitmap(bitmap, matrix, paint) }
        }
        drawPath(path, if (side < 0) Cyan else Pink, alpha = if (mirrored) .25f else 1f, style = Stroke(2.dp.toPx()))
    }
    // Wet floor: the walls and the cover are mirrored, then broken by moving ripples.
    for (i in 6 downTo 0) { wall(i, -1f, true); wall(i, 1f, true) }
    piece(cover, 0, 0, 1, w * .39f, eye.y + h * .24f, w * .22f, w * .3f, .2f)
    repeat(24) {
        val p = (it / 24f + time * .22f) % 1f
        val y = eye.y + (h - eye.y) * p * p
        val sway = sin(time * 2f + it * 1.7f) * w * .06f
        drawLine(Night, Offset(0f, y), Offset(w, y), (1f + 5f * p) * density, alpha = .55f)
        drawLine(if (it % 2 == 0) Cyan else Pink, Offset(w / 2 + sway - w * p * .4f, y + 3f * density), Offset(w / 2 + sway + w * p * .4f, y + 3f * density), 1f * density, alpha = .25f * p)
    }
    for (i in 6 downTo 0) { wall(i, -1f, false); wall(i, 1f, false) }
    val beam = h * ((time * .4f) % 1f)
    drawLine(Cyan, Offset(0f, beam), Offset(w * .22f, beam), 3f, alpha = .8f)
    drawLine(Cyan, Offset(w * .78f, beam), Offset(w, beam), 3f, alpha = .8f)
}

/** The city from above is a circuit board; its tiles flip in a diagonal wave into one giant cover. */
private fun DrawScope.circuit(cover: ImageBitmap?, progress: Float, time: Float) {
    val w = size.width
    drawRect(Brush.verticalGradient(listOf(Night, Color(0xFF0E0420))))
    for (i in 0 until 6) {
        val x = w * (i + .5f) / 6
        drawLine(Blue, Offset(x, 0f), Offset(x, size.height), 2.dp.toPx(), alpha = .3f)
        val y = size.height * ((time * .35f + i * .37f) % 1f)
        drawLine(Frost, Offset(x, y), Offset(x, y + w * .08f), 4.dp.toPx(), alpha = .9f)
    }
    val n = 6
    val tile = w / n
    val top = size.height * .15f
    // The whole cover is there at 80 % of the refrain.
    val done = (progress / .8f).coerceIn(0f, 1f)
    for (row in 0 until n) for (column in 0 until n) {
        val flip = ((done * 1.6f - (column + row) / (2f * n - 2f) * .6f) * 1.4f).coerceIn(0f, 1f)
        val mixed = (row * n + column) * 17 % (n * n)
        val gap = if (done >= 1f) 0f else tile * .05f
        val wide = (tile - 2 * gap) * abs(cos(flip * PI.toFloat()))
        val x = column * tile + (tile - wide) / 2
        val y = top + row * tile + gap
        piece(cover, if (flip > .5f) column else mixed % n, if (flip > .5f) row else mixed / n, n, x, y, wide, tile - 2 * gap, if (flip > .5f) 1f else .55f)
        if (done < 1f) drawRect(if (flip > 0f && flip < 1f) Cyan else Blue, Offset(x, y), Size(wide, tile - 2 * gap), alpha = .8f, style = Stroke(1.5f * density))
    }
    if (done >= 1f) drawRect(Pink, Offset(0f, top), Size(w, w), style = Stroke(3.dp.toPx()))
}

/** The city rebuilds the cover (first 40 %), then the star takes it apart, piece by piece. */
private fun DrawScope.supernova(cover: ImageBitmap?, progress: Float, time: Float, energy: Float) {
    val w = size.width
    val h = size.height
    drawRect(Brush.verticalGradient(listOf(Night, Color(0xFF28002D))))
    city(cover, time, energy, 0f)
    val centre = Offset(w / 2, h * .36f)
    val burst = ((progress - .5f) / .5f).coerceIn(0f, 1f)
    drawCircle(Brush.radialGradient(listOf(Pink.copy(alpha = .35f + .4f * burst + energy * .2f), Color.Transparent), centre, w * .8f), w * .8f, centre)
    for (i in 0 until 40) {
        val angle = i * .157f + time * .1f
        val way = Offset(cos(angle), sin(angle))
        drawLine(if (i % 3 == 0) Cyan else Purple, centre + way * (w * .34f), centre + way * (w * (.5f + (i * .37f % 1f) * .6f)), 2.dp.toPx(), alpha = .35f)
    }
    val n = 18
    val side = w * .7f
    val tile = side / n
    val random = Random(5)
    for (row in 0 until n) for (column in 0 until n) {
        val u = (column + .5f) / n - .5f
        val v = (row + .5f) / n - .5f
        val order = random.nextFloat()
        val home = centre + Offset(u * side - tile / 2, v * side - tile / 2)
        val build = ((progress / .4f) * 1.5f - order * .5f).coerceIn(0f, 1f)
        // The edges leave first.
        val gone = (burst * 1.6f - (.75f - hypot(u, v) - order * .4f).coerceAtLeast(0f)).coerceIn(0f, 1f)
        val start = Offset(random.nextFloat() * w, h * (.62f + random.nextFloat() * .2f))
        val eased = 1f - (1f - build) * (1f - build)
        val at = start + (home - start) * eased + Offset(u * w * 1.8f * gone * (.4f + order), v * w * 1.8f * gone * (.4f + order) + h * .06f * gone * gone)
        val shrink = (1f - gone * .6f) * (.4f + .6f * eased)
        if (gone == 0f && build >= 1f) piece(cover, column, row, n, home.x, home.y, tile, tile)
        else rotate(gone * (order - .5f) * 260f, at + Offset(tile / 2, tile / 2)) {
            piece(cover, column, row, n, at.x, at.y, tile * shrink, tile * shrink, 1f - gone * .25f)
        }
    }
}

/** The verse world: moon, traffic, holograms, skyline and floor. */
private fun DrawScope.cityWorld(cover: ImageBitmap?, time: Float, energy: Float, pivot: Float) {
    sky(time, energy)
    translate(left = pivot * size.width * .25f) { moon(time); holograms(cover, time) }
    projectors(time, energy)
    farCity(cover, pivot)
    highways(cover, time)
    traffic(time)
    city(cover, time, energy, pivot)
    grid(time)
}

private fun DrawScope.sky(time: Float, energy: Float) {
    val w = size.width
    val h = size.height
    drawRect(Brush.verticalGradient(listOf(Night, Panel, Color(0xFF07224A), Night)))
    val glow = Offset(w / 2, h * .7f)
    drawCircle(Brush.radialGradient(listOf(Blue.copy(alpha = .3f + energy * .25f), Color.Transparent), glow, w * .8f), w * .8f, glow)
    val random = Random(21)
    repeat(45) {
        val at = Offset(random.nextFloat() * w, random.nextFloat() * h * .55f)
        drawCircle(Frost, w * .003f, at, alpha = .2f + .4f * abs(sin(time * 1.5f + it)))
    }
}

/** A holographic moon, striped, with a tilted orbit. */
private fun DrawScope.moon(time: Float) {
    val w = size.width
    val center = Offset(w * .78f, size.height * .2f)
    val radius = w * .13f
    drawCircle(Brush.radialGradient(listOf(Purple.copy(alpha = .35f), Color.Transparent), center, radius * 2.2f), radius * 2.2f, center)
    drawCircle(Brush.verticalGradient(listOf(Cyan, Blue, Purple), center.y - radius, center.y + radius), radius, center, alpha = .75f)
    repeat(7) {
        val y = center.y - radius * .1f + it * radius * .17f
        drawLine(Night, Offset(center.x - radius, y), Offset(center.x + radius, y), radius * (.02f + it * .012f))
    }
    rotate(-18f, center) {
        val orbit = Size(radius * 3.2f, radius * .8f)
        val at = center - Offset(orbit.width / 2, orbit.height / 2)
        drawArc(Cyan, 0f, 180f, false, at, orbit, alpha = .6f, style = Stroke(1.5f * density))
        val angle = time * .8f
        drawCircle(Frost, w * .008f, center + Offset(cos(angle) * orbit.width / 2, sin(angle) * orbit.height / 2))
    }
}

/** Neon billboards floating on both sides of the sky. */
private fun DrawScope.holograms(cover: ImageBitmap?, time: Float) {
    val w = size.width
    val h = size.height
    listOf(Triple(.05f, .19f, Pink), Triple(.2f, .31f, Cyan), Triple(.82f, .33f, Pink)).forEachIndexed { i, (x, y, color) ->
        val at = Offset(w * x, h * y + sin(time * .9f + i * 2f) * h * .006f)
        val board = Size(w * .12f, h * .045f)
        drawRect(color.copy(alpha = .08f), at, board)
        drawRect(color, at, board, alpha = .55f, style = Stroke(1.5f * density))
        piece(cover, i + 1, (i + 2) % 4, 4, at.x, at.y, board.width, board.height, .75f)
        drawLine(color, at + Offset(board.width / 2, board.height), at + Offset(board.width / 2, board.height * 1.7f), 1f * density, alpha = .25f)
    }
}

/** Two rows of distant towers, up to the middle of the screen. */
private fun DrawScope.farCity(cover: ImageBitmap?, pivot: Float) {
    val w = size.width
    val horizon = size.height * .72f
    val random = Random(19)
    for (row in 0..1) {
        var x = -w * .5f + row * w * .05f
        val slide = pivot * w * (.08f + row * .1f)
        while (x < w * 1.5f) {
            val width = w * (.06f + random.nextFloat() * .09f)
            val height = size.height * ((if (row == 0) .14f else .09f) + random.nextFloat() * .1f)
            drawRect(if (row == 0) Panel else Night, Offset(x + slide, horizon - height), Size(width, height), alpha = .85f)
            piece(cover, random.nextInt(5), random.nextInt(5), 5, x + slide, horizon - height, width, height, .14f + row * .08f)
            drawLine(if (row == 0) Purple else Blue, Offset(x + slide, horizon - height), Offset(x + slide + width, horizon - height), 1.5f * density, alpha = .5f)
            x += width + w * .02f
        }
    }
}

/** Raised highways on their pylons; each vehicle carries a piece of the cover. */
private fun DrawScope.highways(cover: ImageBitmap?, time: Float) {
    val w = size.width
    listOf(.38f, .64f).forEachIndexed { lane, level ->
        val y = size.height * level
        val color = if (lane == 0) Purple else Cyan
        drawLine(color, Offset(0f, y), Offset(w, y - w * .06f), 2f * density, alpha = .4f)
        for (i in 0..4) drawLine(color, Offset(w * i / 4f, y - w * .015f * i), Offset(w * i / 4f, size.height * .72f), 1f * density, alpha = .14f)
        repeat(3) { car ->
            val run = (car / 3f + time * (.09f + lane * .04f)) % 1f
            val along = if (lane == 0) run else 1f - run
            val x = along * w * 1.3f - w * .15f
            val top = y - w * .06f * (x / w) - w * .04f
            piece(cover, car, lane + 1, 4, x, top, w * .09f, w * .034f)
            drawRect(Frost, Offset(x, top), Size(w * .09f, w * .034f), alpha = .7f, style = Stroke(1f * density))
        }
    }
}

/** Searchlights sweeping the sky with the music. */
private fun DrawScope.projectors(time: Float, energy: Float) {
    val w = size.width
    val horizon = size.height * .72f
    listOf(.12f, .5f, .88f).forEachIndexed { i, at ->
        val foot = Offset(w * at, horizon)
        val lean = sin(time * (.5f + i * .13f) + i * 2.1f) * w * .35f
        val beam = Path().apply { moveTo(foot.x, foot.y); lineTo(foot.x + lean - w * .07f, size.height * .1f); lineTo(foot.x + lean + w * .07f, size.height * .1f); close() }
        drawPath(beam, Brush.verticalGradient(listOf(Color.Transparent, if (i == 1) Pink else Cyan), size.height * .1f, horizon), alpha = .1f + energy * .16f)
    }
}

/** Flying vehicles with their light trails, crossing in both directions. */
private fun DrawScope.traffic(time: Float) {
    val w = size.width
    val h = size.height
    repeat(5) {
        val rightwards = it % 2 == 0
        val progress = (it * .23f + time * (.06f + it * .012f)) % 1f
        val x = if (rightwards) -w * .3f + progress * w * 1.6f else w * 1.3f - progress * w * 1.6f
        val y = h * (.15f + it * .065f)
        val tail = if (rightwards) -w * .16f else w * .16f
        val color = if (rightwards) Cyan else Pink
        drawLine(Brush.horizontalGradient(if (rightwards) listOf(Color.Transparent, color) else listOf(color, Color.Transparent),
            minOf(x, x + tail), maxOf(x, x + tail)), Offset(x, y), Offset(x + tail, y), 2f * density, alpha = .7f)
        drawRoundRect(Frost, Offset(x - w * .015f, y - w * .006f), Size(w * .03f, w * .012f), CornerRadius(w * .006f))
    }
}

/** The chorus world: inside the system, the cover fills the core and feeds the tunnel. */
private fun DrawScope.tunnel(cover: ImageBitmap?, time: Float, energy: Float) {
    val w = size.width
    val h = size.height
    val center = Offset(w / 2, h * .5f)
    drawRect(Brush.radialGradient(listOf(Color(0xFF4A0850), Color(0xFF1E0536), Night), center, h * .6f))
    val far = hypot(w, h) * .65f
    val core = w * (.42f + energy * .03f)
    // Energy leaves the cover and runs along the lines towards the viewer.
    for (i in 0 until 16) {
        val angle = i * (PI.toFloat() / 8f) + time * .08f
        val direction = Offset(cos(angle), sin(angle))
        drawLine(Purple, center + direction * core, center + direction * far, 1f * density, alpha = .35f)
        val run = (time * .7f + i * .37f) % 1f
        val from = core + (far - core) * run * run
        drawLine(if (i % 2 == 0) Cyan else Pink, center + direction * from, center + direction * (from + w * (.03f + .12f * run)), (2f + 3f * run) * density, alpha = .9f)
    }
    // Hexagons are born on the edge of the cover and come closer.
    repeat(8) {
        val p = (it / 8f + time * .35f) % 1f
        hexagon(center, core + far * p * p, -time * 12f, if (it % 2 == 0) Pink else Purple, .65f * (1f - p * .5f), (1f + 4f * p) * density)
    }
    // A circular equalizer around the core.
    for (i in 0 until 60) {
        val angle = i * (PI.toFloat() / 30f)
        val direction = Offset(cos(angle), sin(angle))
        val beat = abs(sin(time * 5f + i * 1.9f) * sin(time * 2.3f + i * .7f))
        drawLine(if (i % 3 == 0) Pink else Cyan, center + direction * (core * 1.04f),
            center + direction * (core * 1.04f + w * (.012f + beat * (.03f + energy * .1f))), 3f * density, alpha = .8f)
    }
    clipPath(hexagonPath(center, core, -time * 12f)) {
        drawRect(Night, center - Offset(core, core), Size(core * 2, core * 2))
        piece(cover, 0, 0, 1, center.x - core, center.y - core, core * 2, core * 2)
        // A dark veil, so the words stay readable.
        drawRect(Night, center - Offset(core, core), Size(core * 2, core * 2), alpha = .45f)
    }
    hexagon(center, core, -time * 12f, Pink, .7f + energy * .3f, 3f * density)
}

private fun hexagonPath(center: Offset, radius: Float, degrees: Float) = Path().apply {
    repeat(6) {
        val angle = (degrees + it * 60f) * PI.toFloat() / 180f
        val at = center + Offset(cos(angle), sin(angle)) * radius
        if (it == 0) moveTo(at.x, at.y) else lineTo(at.x, at.y)
    }
    close()
}

private fun DrawScope.hexagon(center: Offset, radius: Float, degrees: Float, color: Color, alpha: Float, stroke: Float) =
    drawPath(hexagonPath(center, radius, degrees), color, alpha.coerceIn(0f, 1f), Stroke(stroke))

/** A virtual skyline standing on the horizon; a few windows blink. */
private fun DrawScope.city(cover: ImageBitmap?, time: Float, energy: Float, pivot: Float) {
    val w = size.width
    val horizon = size.height * .72f
    val random = Random(7)
    var x = -w * .6f
    while (x < w * 1.6f) {
        val width = w * (.07f + random.nextFloat() * .08f)
        val height = size.height * (.04f + random.nextFloat() * .13f) * (1f + energy * .06f)
        // Turning the city: near towers slide more than far ones, and show a side face.
        val slide = pivot * w * (.3f + random.nextFloat() * .5f)
        translate(left = slide) {
        if (pivot != 0f) drawRect(Panel, Offset(if (pivot > 0f) x - width * abs(pivot) else x + width, horizon - height), Size(width * abs(pivot), height))
        drawRect(Night, Offset(x, horizon - height), Size(width, height))
        // Every building wears a piece of the cover.
        piece(cover, ((x / w + 1f) * 9f).toInt() % 4, (height / size.height * 40f).toInt() % 4, 4, x, horizon - height, width, height, .38f)
        drawLine(Cyan, Offset(x, horizon - height), Offset(x + width, horizon - height), 2f, alpha = .7f)
        val window = width / 7f
        for (column in 0..2) for (row in 0..5) {
            val y = horizon - height + window * (1f + row * 2f)
            val lit = random.nextFloat()
            if (lit < .3f && y < horizon - window) drawRect(if (lit < .1f) Pink else Blue,
                Offset(x + window * (1f + column * 2f), y), Size(window, window * .7f),
                alpha = .3f + .5f * abs(sin(time * .7f + lit * 40f)))
        }
        }
        x += width + w * .008f
    }
}

/** Perspective floor scrolling towards the viewer. */
private fun DrawScope.grid(time: Float) {
    val w = size.width
    val h = size.height
    val horizon = h * .72f
    val color = Cyan
    drawRect(Night, Offset(0f, horizon), Size(w, h - horizon))
    drawLine(color, Offset(0f, horizon), Offset(w, horizon), 3f)
    for (i in -8..8) drawLine(color.copy(alpha = .35f), Offset(w / 2 + i * w * .04f, horizon), Offset(w / 2 + i * w * .3f, h), 2f)
    repeat(10) {
        val p = (it / 10f + time * .25f) % 1f
        val y = horizon + (h - horizon) * p * p
        drawLine(color, Offset(0f, y), Offset(w, y), 2f, alpha = .1f + .5f * p)
    }
}

private fun DrawScope.dataRain(time: Float, strength: Float) {
    val w = size.width
    val h = size.height
    val random = Random(33)
    repeat(26) {
        val x = random.nextFloat() * w
        val length = h * (.04f + random.nextFloat() * .1f)
        val y = ((random.nextFloat() + time * (.12f + random.nextFloat() * .2f)) % 1f) * (h + length) - length
        val color = if (it % 3 == 0) Pink else Cyan
        drawLine(Brush.verticalGradient(listOf(Color.Transparent, color), y, y + length),
            Offset(x, y), Offset(x, y + length), 3f, alpha = .55f * strength)
    }
}

/** Fixed scanlines plus one slow scanning beam. */
private fun DrawScope.scanlines(time: Float) {
    val step = 4.dp.toPx()
    var y = 0f
    while (y < size.height) {
        drawLine(Color.Black, Offset(0f, y), Offset(size.width, y), 1.dp.toPx(), alpha = .22f)
        y += step
    }
    if (time > 0f) {
        val tall = size.height * .12f
        val top = ((time / 4f) % 1f) * (size.height + tall) - tall
        drawRect(Brush.verticalGradient(listOf(Color.Transparent, Cyan.copy(alpha = .07f), Color.Transparent), top, top + tall), Offset(0f, top), Size(size.width, tall))
    }
}

/** Four corner brackets around the verse, and the decoding progress underneath. */
private fun DrawScope.viewfinder(progress: Float) {
    val arm = 26.dp.toPx()
    val stroke = 2.5.dp.toPx()
    for (x in listOf(0f, size.width)) for (y in listOf(0f, size.height)) {
        val dx = if (x == 0f) arm else -arm
        val dy = if (y == 0f) arm else -arm
        drawLine(Cyan, Offset(x, y), Offset(x + dx, y), stroke)
        drawLine(Cyan, Offset(x, y), Offset(x, y + dy), stroke)
    }
    val width = size.width * .5f
    val at = Offset((size.width - width) / 2, size.height - stroke)
    drawRect(Cyan.copy(alpha = .2f), at, Size(width, stroke))
    drawRect(Pink, at, Size(width * progress, stroke))
}

/** Thin coloured bands, never a full-screen flash. */
private fun DrawScope.glitchBands(progress: Float) {
    val random = Random((progress * 4).toInt() + 5)
    repeat(9) {
        val y = random.nextFloat() * size.height
        val tall = size.height * (.004f + random.nextFloat() * .025f)
        val shift = (random.nextFloat() - .5f) * size.width * .5f
        drawRect(if (it % 2 == 0) Cyan else Pink, Offset(shift, y), Size(size.width, tall), alpha = .6f * (1f - progress))
    }
}
