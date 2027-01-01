package com.gagmusic.app.ui.components

import android.graphics.Paint
import android.graphics.drawable.BitmapDrawable
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.lerp
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import coil.imageLoader
import coil.request.ImageRequest
import coil.request.SuccessResult
import com.gagmusic.app.R
import com.gagmusic.app.data.LyricLine
import com.gagmusic.app.playback.AudioTap
import com.gagmusic.app.ui.theme.LocalEffects
import kotlin.math.*
import kotlin.random.Random

private const val JUKE = 0
private const val PHOTO = 1
private const val STAGE = 2
private const val ROOF = 3
private const val ARENA = 4
private const val INK = 0xFF1D2B53.toInt()
private const val RED = 0xFFFF1F3D.toInt()
private const val BLUE = 0xFF2F7BFF.toInt()

private fun ease(t: Float) = 1f - (1f - t).pow(3)
private fun spring(t: Float) = 1f + 2.7f * (t - 1f).pow(3) + 1.7f * (t - 1f).pow(2)

/** Verses alternate polaroid and rooftop, choruses stage and arena, silence goes to the jukebox. */
private fun popWorlds(lines: List<LyricLine>): IntArray {
    var verses = 0
    var choruses = 0
    var last: Boolean? = null
    return IntArray(lines.size) { i ->
        if (lines[i].text.isBlank()) JUKE else {
            val chorus = isChorus(lines, i)
            if (chorus != last) if (chorus) choruses++ else verses++
            last = chorus
            if (chorus) { if (choruses % 2 == 1) STAGE else ARENA } else { if (verses % 2 == 1) PHOTO else ROOF }
        }
    }
}

/** When each word of a line starts: the synced time when there is one, else spread over the line. */
private fun wordStarts(lines: List<LyricLine>, index: Int): List<Long> {
    val line = lines.getOrNull(index) ?: return emptyList()
    val next = lines.getOrNull(index + 1)?.timeMs ?: line.endMs ?: (line.timeMs + 4000L)
    val span = ((next - line.timeMs) * .7f).coerceIn(300f, 4000f)
    return Regex("\\S+").findAll(line.text).map { word ->
        val real = line.words.firstOrNull { word.range.first < it.endChar && word.range.last >= it.startChar }
        (real?.startMs ?: (line.timeMs + (span * word.range.first / line.text.length).toLong())).coerceIn(line.timeMs, line.timeMs + span.toLong())
    }.toList()
}

/** One photo out of the camera: the words [from] until [to] of a line. */
private class Shot(val line: Int, val from: Int, val to: Int, val text: String, val at: Long)

/** Every photo of the song, in order. A long line gets two. */
private fun popShots(lines: List<LyricLine>, world: IntArray): List<Shot> = lines.indices.filter { world[it] == PHOTO }.flatMap { index ->
    val words = Regex("\\S+").findAll(lines[index].text).toList()
    val starts = wordStarts(lines, index)
    val half = words.indexOfFirst { it.range.first >= lines[index].text.length / 2 }
    val cuts = if (lines[index].text.length > 40 && words.size >= 4 && half > 0) listOf(0, half, words.size) else listOf(0, words.size)
    cuts.zipWithNext { from, to ->
        Shot(index, from, to, words.subList(from, to).joinToString(" ") { it.value }, if (from == 0) lines[index].timeMs else starts[from])
    }
}

private fun DrawScope.put(image: ImageBitmap, centre: Offset, width: Float, alpha: Float = 1f) {
    val height = width * image.height / image.width
    drawImage(image, dstOffset = IntOffset((centre.x - width / 2).toInt(), (centre.y - height / 2).toInt()),
        dstSize = IntSize(width.toInt().coerceAtLeast(1), height.toInt().coerceAtLeast(1)), alpha = alpha.coerceIn(0f, 1f))
}

private fun DrawScope.fill(image: ImageBitmap?, box: Rect, alpha: Float = 1f) {
    if (image == null) return
    val side = max(box.width, box.height)
    clipRect(box.left, box.top, box.right, box.bottom) {
        drawImage(image, dstOffset = IntOffset((box.center.x - side / 2).toInt(), (box.center.y - side / 2).toInt()),
            dstSize = IntSize(side.toInt(), side.toInt()), alpha = alpha)
    }
}

/** Centre-cropped backdrop; returns where the picture landed, to place things on its details. */
private fun DrawScope.backdrop(image: ImageBitmap, zoom: Float): Rect {
    val fit = max(size.width / image.width, size.height / image.height) * zoom
    val box = Rect(Offset((size.width - image.width * fit) / 2, (size.height - image.height * fit) / 2), Size(image.width * fit, image.height * fit))
    drawImage(image, dstOffset = IntOffset(box.left.toInt(), box.top.toInt()), dstSize = IntSize(box.width.toInt(), box.height.toInt()))
    return box
}

/** One supple picture, never cut: the body stays still while the wings bend, tips trailing behind. */
private fun DrawScope.flyingGull(image: ImageBitmap, centre: Offset, width: Float, phase: Float) {
    val columns = 32
    val height = width * image.height / image.width
    val points = FloatArray((columns + 1) * 4)
    for (row in 0..1) for (column in 0..columns) {
        val u = column / columns.toFloat()
        // 0 on the body, 1 at the wing tips.
        val reach = ((abs(u - .51f) - .08f) / .41f).coerceIn(0f, 1f)
        val beat = sin(phase - reach * .9f)
        val i = (row * (columns + 1) + column) * 2
        points[i] = centre.x + (u - .51f) * width * (1f - .07f * reach * abs(beat))
        points[i + 1] = centre.y + (row - .5f) * height - beat * reach.pow(1.6f) * width * .2f + sin(phase) * height * .04f
    }
    drawIntoCanvas { it.nativeCanvas.drawBitmapMesh(image.asAndroidBitmap(), columns, 1, points, 0, null, 0, Paint(Paint.FILTER_BITMAP_FLAG)) }
}

/**
 * The giant screen: LED tiles switch on one by one, the cover drifts and pulses with the beat,
 * takes turns between close-up and whole picture, and glitches at each new line.
 */
private fun DrawScope.ledWall(cover: ImageBitmap?, screen: Rect, lit: Float, since: Float, time: Float, energy: Float, closeup: Boolean) {
    clipRect(screen.left, screen.top, screen.right, screen.bottom) {
        drawRect(Color(0xFF0B0712), screen.topLeft, screen.size)
        if (cover != null) {
            val wide = max(screen.width, screen.height)
            val push = 1f + (since / 6000f).coerceIn(0f, 1f) * .14f + energy * .08f
            val side = (if (closeup) wide * 1.45f else min(screen.width, screen.height)) * push
            val drift = if (closeup) Offset(sin(time * .5f) * screen.width * .12f, cos(time * .37f) * screen.height * .16f) else Offset.Zero
            fun picture(shift: Float) {
                // A dimmed enlargement fills the sides around the whole cover.
                if (!closeup) fill(cover, screen.translate(shift, 0f), .35f)
                val at = screen.center + drift + Offset(shift, 0f)
                drawImage(cover, dstOffset = IntOffset((at.x - side / 2).toInt(), (at.y - side / 2).toInt()),
                    dstSize = IntSize(side.toInt(), side.toInt()))
            }
            picture(0f)
            val glitch = 1f - (since / 260f).coerceIn(0f, 1f)
            if (glitch > 0f) {
                val slice = screen.height / 7
                val random = Random((since / 60f).toInt())
                repeat(7) {
                    val top = screen.top + slice * it
                    val shift = (random.nextFloat() - .5f) * screen.width * .3f * glitch
                    clipRect(screen.left, top, screen.right, top + slice) {
                        picture(shift)
                        drawRect(Color(if (it % 2 == 0) RED else BLUE), Offset(screen.left, top), Size(screen.width, slice),
                            alpha = .5f * glitch, blendMode = BlendMode.Screen)
                    }
                }
            }
        }
        val pitch = screen.width / 44
        var x = screen.left
        while (x < screen.right) { drawLine(Color.Black, Offset(x, screen.top), Offset(x, screen.bottom), pitch * .18f, alpha = .3f); x += pitch }
        var y = screen.top
        while (y < screen.bottom) { drawLine(Color.Black, Offset(screen.left, y), Offset(screen.right, y), pitch * .18f, alpha = .3f); y += pitch }
        val tile = Size(screen.width / 8, screen.height / 5)
        val order = Random(9)
        repeat(40) {
            val on = lit - 250f - order.nextFloat() * 800f
            val at = screen.topLeft + Offset(tile.width * (it % 8), tile.height * (it / 8))
            val cell = Size(tile.width + 1f, tile.height + 1f)
            if (on < 0f) drawRect(Color(0xFF0B0712), at, cell)
            else if (on < 180f) drawRect(Color.White, at, cell, alpha = 1f - on / 180f)
        }
    }
}

/** A polaroid with the cover in its window; [developed] fades the photo in like real film. */
private fun DrawScope.snapshot(paper: ImageBitmap, cover: ImageBitmap?, centre: Offset, width: Float, developed: Float) {
    put(paper, centre, width)
    val height = width * paper.height / paper.width
    val left = centre.x - width / 2
    val top = centre.y - height / 2
    val window = Rect(left + width * .07f, top + height * .058f, left + width * .93f, top + height * .81f)
    drawRect(Color(0xFF3B3440), window.topLeft, window.size)
    fill(cover, window, developed)
    drawRect(Color(0xFFB98A55), window.topLeft, window.size, alpha = (1f - developed) * developed)
}

/** Pop Revolution: a 1989 world and a BABYMONSTER world, taking turns. */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
@Composable
internal fun PopScene(artwork: String, title: String, artist: String, lines: List<LyricLine>, active: Int, now: Long, onReveal: () -> Unit) {
    val wall = ImageBitmap.imageResource(R.drawable.pop_wall)
    val paper = ImageBitmap.imageResource(R.drawable.pop_polaroid)
    val camera = ImageBitmap.imageResource(R.drawable.pop_camera)
    val stage = ImageBitmap.imageResource(R.drawable.pop_stage)
    val speakers = ImageBitmap.imageResource(R.drawable.pop_speakers)
    val mic = ImageBitmap.imageResource(R.drawable.pop_mic)
    val roof = ImageBitmap.imageResource(R.drawable.pop_roof)
    val gull = ImageBitmap.imageResource(R.drawable.pop_gull)
    val arena = ImageBitmap.imageResource(R.drawable.pop_arena)
    val claws = ImageBitmap.imageResource(R.drawable.pop_claws)
    val juke = ImageBitmap.imageResource(R.drawable.pop_jukebox)
    val vinyl = ImageBitmap.imageResource(R.drawable.pop_vinyl)
    val context = LocalContext.current
    val cover by produceState<ImageBitmap?>(null, artwork) {
        value = null
        if (artwork.isNotEmpty()) {
            val result = context.imageLoader.execute(ImageRequest.Builder(context).data(artwork).size(700).allowHardware(false).build())
            value = ((result as? SuccessResult)?.drawable as? BitmapDrawable)?.bitmap?.asImageBitmap()
        }
    }
    val marker = remember { android.graphics.Typeface.createFromAsset(context.assets, "scene-fonts/pacifico.ttf") }
    DisposableEffect(Unit) { angelImmersive = true; onDispose { angelImmersive = false } }
    val effects = LocalEffects.current
    val world = remember(lines) { popWorlds(lines) }
    val shots = remember(lines) { popShots(lines, world) }
    val scene = world.getOrNull(active) ?: JUKE
    var first = active
    while (first > 0 && world[first - 1] == scene) first--
    val previous = world.getOrNull(first - 1) ?: JUKE
    val began = lines.getOrNull(first)?.timeMs ?: 0L
    val coming = world.getOrNull(active + 1) ?: scene
    val changeAt = lines.getOrNull(active + 1)?.timeMs ?: Long.MAX_VALUE
    fun chorus(w: Int) = w == STAGE || w == ARENA
    fun swap(a: Int, b: Int) = a != b && a != JUKE && b != JUKE
    // The old world is covered just before the change, and the new one uncovered just after.
    val closing = if (effects && swap(scene, coming) && changeAt - now < 500) 1f - (changeAt - now) / 500f else 0f
    val opening = if (effects && first > 0 && swap(previous, scene)) ((now - began) / 700f).coerceIn(0f, 1f) else 1f
    val bloom = if (effects && previous != scene && !swap(previous, scene)) 1f - ((now - began) / 600f).coerceIn(0f, 1f) else 0f
    val energy = if (effects) AudioTap.energy else 0f
    val time = if (effects) now / 1000f else 0f
    val line = lines.getOrNull(active)
    val text = line?.text.orEmpty()
    val words = Regex("\\S+").findAll(text).toList()
    val starts = wordStarts(lines, active)
    val since = if (effects && line != null) (now - line.timeMs).toFloat() else 5000f
    fun age(i: Int) = if (effects) (now - starts[i]).toFloat() else 5000f
    Box(Modifier.fillMaxSize().testTag("immersive_lyrics").clickable(onClick = onReveal)) {
        Canvas(Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            val random = Random(21)
            val zoom = 1.02f + .02f * sin(time * .4f) + energy * .02f + bloom * .08f
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                textAlign = Paint.Align.CENTER
                typeface = if (scene == PHOTO) marker else android.graphics.Typeface.create("sans-serif-black", android.graphics.Typeface.BOLD)
            }
            fun word(value: String, p: Offset, px: Float, colour: Int, edge: Int, alpha: Float = 1f) {
                drawIntoCanvas {
                    paint.textSize = px
                    paint.textSize = px * min(1f, w * .9f / max(paint.measureText(value), 1f))
                    paint.alpha = 255
                    if (edge != 0) {
                        paint.style = Paint.Style.STROKE
                        paint.strokeWidth = px * .16f
                        paint.strokeJoin = Paint.Join.ROUND
                        paint.color = edge
                        paint.alpha = (alpha.coerceIn(0f, 1f) * 255).toInt()
                        it.nativeCanvas.drawText(value, p.x, p.y, paint)
                    }
                    paint.style = Paint.Style.FILL
                    paint.color = colour
                    paint.alpha = (alpha.coerceIn(0f, 1f) * 255).toInt()
                    it.nativeCanvas.drawText(value, p.x, p.y, paint)
                }
            }
            /* Centred rows with one size for the whole line: the position of each word. */
            fun rows(px: Float, centreY: Float, room: Float, shown: List<MatchResult> = words): List<Offset> {
                paint.textSize = px
                val gap = px * .3f
                val all = mutableListOf(mutableListOf<Float>())
                var used = 0f
                shown.forEach {
                    val width = min(paint.measureText(if (scene == PHOTO) it.value else it.value.uppercase()), room)
                    if (used + width > room && all.last().isNotEmpty()) { all.add(mutableListOf()); used = 0f }
                    all.last().add(width)
                    used += width + gap
                }
                return all.flatMapIndexed { r, row ->
                    var x = (w - row.sum() - gap * (row.size - 1)) / 2
                    row.map { width -> Offset(x + width / 2, centreY + (r - (all.size - 1) / 2f) * px * 1.25f).also { x += width + gap } }
                }
            }
            /* A whole line written on a small polaroid, wrapped to fit its white strip. */
            fun note(value: String, centre: Offset, width: Float) {
                var px = width * .09f
                fun wrap(): List<String> {
                    paint.textSize = px
                    val rows = mutableListOf("")
                    value.split(Regex("\\s+")).filter { it.isNotEmpty() }.forEach {
                        val joined = if (rows.last().isEmpty()) it else "${rows.last()} $it"
                        if (paint.measureText(joined) <= width || rows.last().isEmpty()) rows[rows.lastIndex] = joined else rows.add(it)
                    }
                    return rows
                }
                var rows = wrap()
                while (rows.size * px * 1.15f > width * .25f && px > width * .05f) { px *= .9f; rows = wrap() }
                rows.forEachIndexed { r, row -> word(row, Offset(centre.x, centre.y + (r - (rows.size - 1) / 2f) * px * 1.15f + px * .35f), px, INK, 0) }
            }
            /* Title and artist, written by hand on the white strip under a photo. */
            fun signature(centre: Offset, width: Float, reveal: Float) {
                if (reveal <= 0f) return
                val face = paint.typeface
                paint.typeface = marker
                fun sign(value: String, y: Float, base: Float, colour: Int) {
                    paint.textSize = base
                    word(value, Offset(centre.x, y), base * min(1f, width * .82f / max(paint.measureText(value), 1f)), colour, 0)
                }
                rotate(-3f, Offset(centre.x, centre.y + width * .53f)) {
                    clipRect(centre.x - width / 2, centre.y + width * .41f, centre.x - width / 2 + width * reveal, centre.y + width * .66f) {
                        sign(title, centre.y + width * .515f, width * .1f, INK)
                        sign(artist, centre.y + width * .61f, width * .065f, RED)
                    }
                }
                paint.typeface = face
            }
            val px = w * when { text.length <= 20 -> .13f; text.length <= 40 -> .105f; else -> .082f }
            when (scene) {
                PHOTO -> {
                    backdrop(wall, zoom)
                    val current = shots.indexOfLast { it.line < active || (it.line == active && (it.from == 0 || now >= it.at)) }
                    val shot = shots.getOrNull(current)
                    val taken = if (effects && shot != null) (now - shot.at).toFloat() else 5000f
                    // Every photo already taken stays, dropped anywhere around the newest one.
                    for (k in 0 until current) {
                        val old = shots[k]
                        val dice = Random(k * 7919 + 13)
                        dice.nextFloat()
                        val left = k % 4 == 0 || k % 4 == 3
                        val top = k % 4 == 0 || k % 4 == 2
                        val x = .05f + dice.nextFloat() * .3f
                        val home = Offset(w * if (left) x else 1f - x, h * if (top) .15f + dice.nextFloat() * .2f else .79f + dice.nextFloat() * .17f)
                        val tilt = dice.nextFloat() * 70f - 35f
                        val small = w * (.3f + dice.nextFloat() * .08f)
                        val fly = if (k == current - 1 && old.line >= first) ease((taken / 450f).coerceIn(0f, 1f)) else 1f
                        val at = lerp(Offset(w / 2, h * .58f), home, fly)
                        val width = w * .84f + (small - w * .84f) * fly
                        rotate(tilt * fly, at) {
                            snapshot(paper, cover, at, width, 1f)
                            note(old.text, Offset(at.x, at.y + width * paper.height / paper.width * .425f), width * .88f)
                        }
                    }
                    val lens = Offset(w / 2, h * .22f)
                    val eject = ease((taken / 550f).coerceIn(0f, 1f))
                    val width = w * (.42f + .42f * eject)
                    val centre = Offset(w / 2, h * (.24f + .34f * eject))
                    if (shot != null) rotate(sin(taken / 130f) * 7f * (1f - (taken / 1400f).coerceIn(0f, 1f)) - 2f, centre) {
                        snapshot(paper, cover, centre, width, ((taken - 300f) / 1300f).coerceIn(0f, 1f))
                        val strip = centre.y + width * paper.height / paper.width * .425f
                        val shown = words.subList(shot.from, shot.to)
                        var size = w * .068f
                        var places = rows(size, strip, width * .86f, shown)
                        while (size > w * .035f && places.map { it.y }.distinct().size > 2) { size *= .9f; places = rows(size, strip, width * .86f, shown) }
                        if (eject > .95f) shown.forEachIndexed { i, it ->
                            // Marker writing: each word is uncovered from left to right.
                            val t = (age(shot.from + i) / 320f).coerceIn(0f, 1f)
                            paint.textSize = size
                            val half = paint.measureText(it.value) / 2 + size * .2f
                            if (t > 0f) clipRect(places[i].x - half, places[i].y - size * 1.2f, places[i].x - half + half * 2 * t, places[i].y + size * .6f) {
                                word(it.value, places[i], size, INK, 0)
                            }
                        }
                    }
                    put(camera, lens - Offset(0f, sin((taken / 260f).coerceIn(0f, 1f) * PI.toFloat()) * h * .012f), w * .42f)
                    if (taken < 220f) drawCircle(Brush.radialGradient(listOf(Color.White, Color.Transparent), lens, w * .9f), w * .9f, lens, alpha = 1f - taken / 220f)
                }
                ROOF -> {
                    backdrop(roof, zoom + .05f * ((time * .05f) % 1f))
                    drawRect(Color(0x66101030))
                    val screen = Offset(w / 2, h * .27f)
                    rotate(sin(time * .9f) * 2f, screen) {
                        val width = w * .48f * (1f + energy * .03f)
                        snapshot(paper, cover, screen, width, 1f)
                        signature(screen, width, if (effects) ((now - began - 600f) / 900f).coerceIn(0f, 1f) else 1f)
                    }
                    repeat(3) {
                        val p = (time * (.07f + .02f * it) + it * .37f) % 1f
                        val body = Offset(w * (-.2f + 1.4f * if (it == 1) 1f - p else p), h * (.14f + .2f * it) + sin(time * 2f + it) * h * .02f)
                        val width = w * (.2f + .07f * it)
                        flyingGull(gull, body, width, time * (7f - it) + it)
                    }
                    val places = rows(px, h * .6f, w * .86f)
                    words.forEachIndexed { i, it ->
                        val t = (age(i) / 520f).coerceIn(0f, 1f)
                        val to = places[i]
                        if (t > 0f && t < .7f) {
                            // A paper plane swoops in, then unfolds into its word.
                            val q = ease(t / .7f)
                            val plane = Offset(-w * .15f + (to.x + w * .15f) * q, to.y - sin(q * PI.toFloat()) * h * .14f)
                            val s = w * .09f
                            rotate(-35f * (1f - q) + 20f * q, plane) {
                                drawPath(Path().apply { moveTo(plane.x + s, plane.y); lineTo(plane.x - s, plane.y - s * .6f); lineTo(plane.x - s * .4f, plane.y); close() }, Color.White)
                                drawPath(Path().apply { moveTo(plane.x + s, plane.y); lineTo(plane.x - s * .4f, plane.y); lineTo(plane.x - s * .8f, plane.y + s * .45f); close() }, Color(0xFFC9D6F2))
                            }
                        } else if (t >= .7f) {
                            val q = (t - .7f) / .3f
                            word(it.value.uppercase(), to + Offset(0f, sin(time * 2f + i) * px * .06f), px * (.5f + .5f * spring(q)), -1, INK)
                        }
                    }
                }
                STAGE -> {
                    val landed = words.indices.map { age(it) }.filter { it in 120f..320f }.minOrNull()
                    val shake = if (landed == null) 0f else sin(landed / 12f) * w * .015f * (1f - (landed - 120f) / 200f)
                    translate(shake, -shake * .5f) {
                        val box = backdrop(stage, zoom + .02f)
                        val screen = Rect(box.left + box.width * .115f, box.top + box.height * .342f, box.left + box.width * .887f, box.top + box.height * .606f)
                        ledWall(cover, screen, if (effects) (now - began).toFloat() else 5000f, since, time, energy, (active - first) % 2 == 1)
                        drawRect(Color(if (((now / 450) % 2) == 0L) RED else BLUE), screen.topLeft, screen.size, alpha = .12f + energy * .2f)
                        repeat(6) {
                            val from = Offset(if (it % 2 == 0) 0f else w, h * (.16f + .03f * it))
                            val to = Offset(w * (.5f + .55f * sin(time * (1.1f + .15f * it) + it)), h * .82f)
                            val colour = Color(if (it % 2 == 0) RED else BLUE)
                            drawLine(colour, from, to, w * .03f, alpha = .12f + energy * .25f, blendMode = BlendMode.Screen)
                            drawLine(Color.White, from, to, 3f, alpha = .5f, blendMode = BlendMode.Screen)
                        }
                        for (side in 0..1) put(speakers, Offset(w * if (side == 0) .1f else .9f, h * .86f), w * .24f * (1f + energy * .12f))
                        val places = rows(px * 1.05f, h * .7f, w * .9f)
                        words.forEachIndexed { i, it ->
                            val t = (age(i) / 170f).coerceIn(0f, 1f)
                            if (t > 0f) {
                                val size = px * 1.05f * (1f + 2.2f * (1f - ease(t)))
                                val split = px * .09f * (1f - (age(i) / 500f).coerceIn(0f, 1f)) + energy * px * .05f
                                word(it.value.uppercase(), places[i] - Offset(split, 0f), size, RED, 0, .8f * t)
                                word(it.value.uppercase(), places[i] + Offset(split, 0f), size, BLUE, 0, .8f * t)
                                word(it.value.uppercase(), places[i], size, -1, 0xFF12000A.toInt(), t)
                            }
                        }
                        val bottom = Offset(w / 2, h * .93f - energy * h * .02f)
                        rotate(sin(time * 3f) * 9f, bottom + Offset(0f, h * .06f)) { put(mic, bottom, w * .12f) }
                    }
                }
                ARENA -> {
                    val slash = (since / 260f).coerceIn(0f, 1f)
                    val shake = if (since < 420f) sin(since / 14f) * w * .025f * (1f - since / 420f) else 0f
                    translate(shake, shake) {
                        backdrop(arena, zoom + .03f)
                        val eye = Offset(w / 2, h * .28f)
                        drawCircle(Color(RED), w * .25f * (1f + energy * .12f), eye, alpha = .5f)
                        val face = Path().apply { addOval(Rect(eye, w * .22f)) }
                        clipPath(face) { fill(cover, Rect(eye, w * .22f)) }
                        drawCircle(Color.White, w * .22f, eye, style = Stroke(w * .012f))
                        // The claws tear across the screen from the top right.
                        clipRect(top = 0f, bottom = h * .2f + h * .75f * ease(slash)) {
                            put(claws, Offset(w / 2 + if (active % 2 == 0) w * .04f else -w * .04f, h * .59f), w * .98f, .92f)
                        }
                        repeat(34) {
                            val p = (random.nextFloat() + time * (.08f + random.nextFloat() * .14f)) % 1f
                            val at = Offset(random.nextFloat() * w + sin(time * 2f + it) * w * .03f, h * (1f - p))
                            drawCircle(Color(if (it % 3 == 0) 0xFFFFD36B.toInt() else RED), w * .007f * (1f - p) * (1f + energy), at)
                        }
                        val places = rows(px * 1.1f, h * .6f, w * .9f)
                        words.forEachIndexed { i, it ->
                            val t = (age(i) / 260f).coerceIn(0f, 1f)
                            if (t > 0f) {
                                val from = Offset(w / 2, h * .6f)
                                word(it.value.uppercase(), from + (places[i] - from) * spring(t), px * 1.1f * (.2f + .8f * spring(t)), -1, RED)
                            }
                        }
                    }
                }
                else -> {
                    val box = backdrop(juke, 1f + energy * .015f)
                    val eye = Offset(box.left + box.width * .5f, box.top + box.height * .269f)
                    val radius = box.width * .262f
                    rotate(time * 200f, eye) {
                        put(vinyl, eye, radius * 2f)
                        clipPath(Path().apply { addOval(Rect(eye, radius * .42f)) }) { fill(cover, Rect(eye, radius * .42f)) }
                    }
                    repeat(9) {
                        val p = (time * .16f + it / 9f) % 1f
                        val at = Offset(w * (if (it % 2 == 0) .1f else .9f) + sin(p * 9f + it) * w * .06f, h * (.95f - .8f * p))
                        word(if (it % 3 == 0) "♫" else "♪", at, w * (.07f + .02f * (it % 3)), if (it % 2 == 0) RED else BLUE, -1, sin(p * PI.toFloat()))
                    }
                }
            }
            if (bloom > 0f) drawRect(Color.White, alpha = bloom * .85f)
            /* Towards a chorus: white paper closes in, then claws rip it in two. */
            val toChorus = if (closing > 0f) chorus(coming) else chorus(scene)
            if (closing > 0f && toChorus) {
                val edge = ease(closing)
                drawRect(Color(0xFFF6F3EC), size = Size(w, h * .5f * edge))
                drawRect(Color(0xFFF6F3EC), Offset(0f, h - h * .5f * edge), Size(w, h * .5f * edge + 2f))
                drawRect(Color(0xFFF6F3EC), size = Size(w * .5f * edge, h))
                drawRect(Color(0xFFF6F3EC), Offset(w - w * .5f * edge, 0f), Size(w * .5f * edge + 2f, h))
            } else if (opening < 1f && toChorus) {
                val apart = ((opening - .25f) / .75f).coerceIn(0f, 1f).pow(2)
                for (side in listOf(-1f, 1f)) translate(side * apart * w * 1.1f, side * apart * h * .12f) {
                    val half = Path().apply {
                        val corner = if (side < 0) 0f else w
                        moveTo(corner, 0f)
                        for (i in 0..14) lineTo(w * (1f - i / 14f) + if (i % 2 == 0) w * .045f else -w * .045f, h * i / 14f)
                        lineTo(corner, h)
                        close()
                    }
                    drawPath(half, Color(0xFFF6F3EC))
                }
                clipRect(bottom = h * (opening * 4f).coerceAtMost(1f)) { put(claws, center, w * 1.35f, 1f - apart) }
            }
            /* Back to a verse: polaroids rain until the screen is hidden, then fly away. */
            if ((closing > 0f && !toChorus) || (opening < 1f && !toChorus)) {
                val scatter = Random(5)
                repeat(24) {
                    val home = Offset(w * (.17f + .33f * (it % 3)), h * (.04f + .133f * (it / 3)))
                    val delay = scatter.nextFloat() * .35f
                    val tilt = scatter.nextFloat() * 36f - 18f
                    val p = if (closing > 0f) {
                        val t = ((closing - delay) / .65f).coerceIn(0f, 1f)
                        home - Offset(0f, (h * 1.1f) * (1f - ease(t)))
                    } else {
                        val t = ((opening - delay) / .65f).coerceIn(0f, 1f).pow(2)
                        home + (home - center) * (t * 2.2f)
                    }
                    rotate(tilt + if (closing > 0f) 0f else opening * tilt * 8f, p) { snapshot(paper, cover, p, w * .52f, 1f) }
                }
            }
        }
        Column(Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(top = 6.dp, start = 24.dp, end = 24.dp)
            .background(Color.White.copy(alpha = .92f), RoundedCornerShape(6.dp)).padding(horizontal = 18.dp, vertical = 5.dp),
            horizontalAlignment = Alignment.CenterHorizontally) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = Color(INK), maxLines = 1,
                modifier = Modifier.titleMarquee().testTag("immersive_title"))
            Text(artist, style = MaterialTheme.typography.bodySmall, color = Color(0xFFC4001D), maxLines = 1)
        }
    }
}
