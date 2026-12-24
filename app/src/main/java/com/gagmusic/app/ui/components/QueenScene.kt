package com.gagmusic.app.ui.components

import android.graphics.Paint
import android.graphics.drawable.BitmapDrawable
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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

private val Gold = Color(0xFFFFD700)
private val Night = Color(0xFF1C0430)
private const val SACRE = 0
private const val VERSE = 1
private const val HIVE = 2
private const val JEWELS = 3
private const val MIRRORS = 4

private class Sung(val text: String, val start: Long, val line: Int)

private fun out(t: Float) = 1f - (1f - t).pow(3)
private fun back(t: Float) = 1f + 2.7f * (t - 1f).pow(3) + 1.7f * (t - 1f).pow(2)

/** Which world each line belongs to: verses alternate mirrors and jewels, choruses hive and runway. */
private fun worlds(lines: List<LyricLine>): IntArray {
    val result = IntArray(lines.size)
    var verses = 0
    var choruses = 0
    var last: Boolean? = null
    lines.forEachIndexed { i, line ->
        if (line.text.isBlank()) result[i] = SACRE
        else {
            val chorus = isChorus(lines, i)
            // A new block starts when the song passes from verse to chorus or back.
            if (chorus != last) if (chorus) choruses++ else verses++
            last = chorus
            result[i] = if (chorus) { if (choruses % 2 == 1) HIVE else VERSE } else { if (verses % 2 == 1) MIRRORS else JEWELS }
        }
    }
    return result
}

private fun DrawScope.at(image: ImageBitmap, centre: Offset, width: Float, alpha: Float = 1f) {
    val height = width * image.height / image.width
    drawImage(image, dstOffset = IntOffset((centre.x - width / 2).toInt(), (centre.y - height / 2).toInt()),
        dstSize = IntSize(width.toInt().coerceAtLeast(1), height.toInt().coerceAtLeast(1)), alpha = alpha.coerceIn(0f, 1f))
}

/** Full-screen picture, centre-cropped, with a slow camera move. */
private fun DrawScope.decor(image: ImageBitmap, zoom: Float) {
    val fit = max(size.width / image.width, size.height / image.height) * zoom
    val w = image.width * fit
    drawImage(image, dstOffset = IntOffset(((size.width - w) / 2).toInt(), ((size.height - image.height * fit) / 2).toInt()),
        dstSize = IntSize(w.toInt(), (image.height * fit).toInt()))
}

private fun DrawScope.portrait(cover: ImageBitmap?, shape: Path) {
    val image = cover ?: return
    val box = shape.getBounds()
    val side = max(box.width, box.height)
    clipPath(shape) {
        drawImage(image, dstOffset = IntOffset((box.center.x - side / 2).toInt(), (box.center.y - side / 2).toInt()),
            dstSize = IntSize(side.toInt(), side.toInt()))
    }
}

private fun DrawScope.rays(centre: Offset, turn: Float, strength: Float) {
    rotate(turn, centre) {
        repeat(14) {
            rotate(it * 360f / 14, centre) {
                val ray = Path().apply {
                    moveTo(centre.x, centre.y); lineTo(centre.x - size.width * .05f, centre.y - size.width * .75f)
                    lineTo(centre.x + size.width * .05f, centre.y - size.width * .75f); close()
                }
                drawPath(ray, Brush.radialGradient(listOf(Gold.copy(alpha = strength), Color.Transparent), centre, size.width * .75f))
            }
        }
    }
}

private fun DrawScope.sparkle(p: Offset, r: Float, alpha: Float = 1f) {
    if (r <= 0f) return
    drawCircle(Brush.radialGradient(listOf(Color.White, Color.Transparent), p, r), r, p, alpha = alpha.coerceIn(0f, 1f))
    drawLine(Color.White, p - Offset(r * 1.6f, 0f), p + Offset(r * 1.6f, 0f), 2.5f, alpha = alpha.coerceIn(0f, 1f))
    drawLine(Color.White, p - Offset(0f, r * 1.6f), p + Offset(0f, r * 1.6f), 2.5f, alpha = alpha.coerceIn(0f, 1f))
}

/** A sheet of liquid gold: it pours down to hide the old world, then drains away to reveal the new one. */
private fun DrawScope.goldWave(drip: ImageBitmap, cover: Float, reveal: Float, time: Float) {
    if (cover <= 0f && reveal >= 1f) return
    val w = size.width
    val dripHeight = w * 1.05f * drip.height / drip.width
    val bottom = if (cover > 0f) cover * cover * (size.height + 4f) else size.height
    val top = if (cover > 0f) 0f else reveal * reveal * (3f - 2f * reveal) * (size.height + dripHeight * 2f) - dripHeight
    val sheet = Path().apply {
        moveTo(0f, bottom)
        lineTo(0f, top)
        for (i in 1..24) lineTo(w * i / 24, top + if (cover > 0f) 0f else sin(i * .8f + time * 7f) * w * .035f)
        lineTo(w, bottom)
        close()
    }
    drawPath(sheet, Brush.linearGradient(listOf(Color(0xFF8A5A00), Color(0xFFFFC928), Color(0xFFFFF2A8), Color(0xFFD99A00),
        Color(0xFF9A6500)), Offset(0f, bottom - size.height), Offset(w, bottom)))
    clipPath(sheet) {
        repeat(5) {
            val x = w * (it + .5f) / 5 + sin(time * 3f + it) * w * .05f
            drawLine(Color.White.copy(alpha = .35f), Offset(x, 0f), Offset(x + w * .08f, size.height), w * .012f)
        }
    }
    if (cover > 0f) at(drip, Offset(w / 2, bottom + dripHeight / 2 - 4f), w * 1.05f)
}

/** Slay Queen: a conveyor runway for verses, three thrones for the choruses, a coronation when nobody sings. */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
@Composable
internal fun QueenScene(artwork: String, title: String, artist: String, lines: List<LyricLine>, active: Int, now: Long, onReveal: () -> Unit) {
    val podium = ImageBitmap.imageResource(R.drawable.queen_podium)
    val comb = ImageBitmap.imageResource(R.drawable.queen_comb)
    val treasure = ImageBitmap.imageResource(R.drawable.queen_treasure)
    val mirrors = ImageBitmap.imageResource(R.drawable.queen_mirrors)
    val hall = ImageBitmap.imageResource(R.drawable.queen_hall)
    val oval = ImageBitmap.imageResource(R.drawable.queen_oval)
    val hex = ImageBitmap.imageResource(R.drawable.queen_hex)
    val medal = ImageBitmap.imageResource(R.drawable.queen_medal)
    val bee = ImageBitmap.imageResource(R.drawable.queen_bee)
    val gem = ImageBitmap.imageResource(R.drawable.queen_gem)
    val pave = ImageBitmap.imageResource(R.drawable.queen_pave)
    val crown = ImageBitmap.imageResource(R.drawable.queen_crown)
    val camera = ImageBitmap.imageResource(R.drawable.queen_camera)
    val drip = ImageBitmap.imageResource(R.drawable.queen_drip)
    val context = LocalContext.current
    val cover by produceState<ImageBitmap?>(null, artwork) {
        value = null
        if (artwork.isNotEmpty()) {
            val result = context.imageLoader.execute(ImageRequest.Builder(context).data(artwork).size(700).allowHardware(false).build())
            value = ((result as? SuccessResult)?.drawable as? BitmapDrawable)?.bitmap?.asImageBitmap()
        }
    }
    DisposableEffect(Unit) { angelImmersive = true; onDispose { angelImmersive = false } }
    val effects = LocalEffects.current
    val world = remember(lines) { worlds(lines) }
    val sung = remember(lines) {
        lines.flatMapIndexed { index, line ->
            val next = lines.getOrNull(index + 1)?.timeMs ?: line.endMs ?: (line.timeMs + 4000L)
            val span = ((next - line.timeMs) * .7f).coerceIn(300f, 4000f)
            Regex("\\S+").findAll(line.text).map { word ->
                val real = line.words.firstOrNull { word.range.first < it.endChar && word.range.last >= it.startChar }
                val start = real?.startMs ?: (line.timeMs + (span * word.range.first / line.text.length).toLong())
                Sung(word.value, start.coerceIn(line.timeMs, line.timeMs + span.toLong()), index)
            }.toList()
        }
    }
    val scene = world.getOrNull(active) ?: SACRE
    var first = active
    while (first > 0 && world[first - 1] == scene) first--
    val previous = world.getOrNull(first - 1) ?: SACRE
    val began = lines.getOrNull(first)?.timeMs ?: 0L
    val coming = world.getOrNull(active + 1) ?: scene
    val changeAt = lines.getOrNull(active + 1)?.timeMs ?: Long.MAX_VALUE
    // Gold only between a verse and a chorus: half a second before the change, then draining after it.
    fun gold(a: Int, b: Int) = a != b && a != SACRE && b != SACRE
    val pouring = if (effects && gold(scene, coming) && changeAt - now < 550) 1f - (changeAt - now) / 550f else 0f
    val draining = if (effects && first > 0 && gold(previous, scene)) ((now - began) / 750f).coerceIn(0f, 1f) else 1f
    val bloom = if (effects && previous != scene && !gold(previous, scene)) 1f - ((now - began) / 700f).coerceIn(0f, 1f) else 0f
    val energy = if (effects) AudioTap.energy else 0f
    val time = if (effects) now / 1000f else 0f
    val serif = remember { android.graphics.Typeface.create(android.graphics.Typeface.SERIF, android.graphics.Typeface.BOLD) }
    val diamonds = remember(pave) {
        android.graphics.BitmapShader(pave.asAndroidBitmap(), android.graphics.Shader.TileMode.REPEAT, android.graphics.Shader.TileMode.REPEAT)
    }
    Box(Modifier.fillMaxSize().testTag("immersive_lyrics").clickable(onClick = onReveal)) {
        Canvas(Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            val random = Random(12)
            val zoom = 1.02f + .02f * sin(time * .35f) + energy * .015f + bloom * .08f
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = serif; textAlign = Paint.Align.CENTER }
            /* One word: dark outline for legibility, then its fill. */
            fun word(text: String, p: Offset, px: Float, alpha: Float, fill: android.graphics.Shader?, colour: Int, glow: Int = 0) {
                if (alpha <= .02f) return
                drawIntoCanvas {
                    paint.textSize = px
                    val room = w * .9f / max(paint.measureText(text), 1f)
                    if (room < 1f) paint.textSize = px * room
                    paint.shader = null
                    paint.style = Paint.Style.STROKE
                    paint.strokeJoin = Paint.Join.ROUND
                    paint.strokeWidth = px * .16f
                    paint.color = 0xFF2A0838.toInt()
                    paint.alpha = (alpha * 255).toInt()
                    if (glow != 0) paint.setShadowLayer(px * .55f, 0f, 0f, glow)
                    it.nativeCanvas.drawText(text, p.x, p.y, paint)
                    paint.clearShadowLayer()
                    paint.style = Paint.Style.FILL
                    paint.color = colour
                    paint.shader = fill
                    paint.alpha = (alpha * 255).toInt()
                    it.nativeCanvas.drawText(text, p.x, p.y, paint)
                }
            }
            val words = sung.filter { it.line == active }
            /* Rows of the current chorus line, with one size for every word. */
            fun placed(px: Float, centreY: Float): List<Offset> {
                paint.textSize = px
                val gap = px * .32f
                val rows = mutableListOf<MutableList<Float>>(mutableListOf())
                var used = 0f
                words.forEach {
                    val width = min(paint.measureText(it.text.uppercase()), w * .9f)
                    if (used + width > w * .86f && rows.last().isNotEmpty()) { rows.add(mutableListOf()); used = 0f }
                    rows.last().add(width)
                    used += width + gap
                }
                return rows.flatMapIndexed { r, row ->
                    var x = (w - row.sum() - gap * (row.size - 1)) / 2
                    row.map { width ->
                        Offset(x + width / 2, centreY + (r - (rows.size - 1) / 2f) * px * 1.25f).also { x += width + gap }
                    }
                }
            }
            val long = (lines.getOrNull(active)?.text?.length ?: 0) > 40
            val px = w * if (long) .082f else .11f
            fun age(it: Sung) = if (effects) (now - it.start).toFloat() else 1000f
            fun veil(y: Float) = drawCircle(Brush.radialGradient(listOf(Night.copy(alpha = .85f), Color.Transparent), Offset(w / 2, y), w * .8f),
                w * .8f, Offset(w / 2, y))
            when (scene) {
                VERSE -> {
                    decor(podium, zoom)
                    val throne = Offset(w / 2, h * .255f)
                    rays(throne, time * 7f, .2f + energy * .2f)
                    val width = w * .42f * (1f + energy * .03f)
                    val height = width * oval.height / oval.width
                    val inside = Offset(throne.x, throne.y + height * .053f)
                    portrait(cover, Path().apply { addOval(Rect(inside - Offset(width * .35f, height * .3f), inside + Offset(width * .35f, height * .3f))) })
                    at(oval, throne, width)
                    repeat(5) { sparkle(throne + Offset((random.nextFloat() - .5f) * width, (random.nextFloat() - .5f) * height),
                        w * .018f * max(0f, sin(time * 4f + it * 2f))) }
                    // The belt: bars of light sliding towards the throne.
                    repeat(9) {
                        val far = (it / 9f + time * .12f) % 1f
                        val y = h - (h * .57f) * (1f - (1f - far).pow(2))
                        val half = w * (.55f - .36f * (h - y) / (h * .57f))
                        drawLine(Gold.copy(alpha = .35f * sin(far * PI.toFloat())), Offset(w / 2 - half, y), Offset(w / 2 + half, y), 3f + 6f * (1f - far))
                    }
                    // Where the belt stands: the word being sung is position 0, in the middle.
                    val belt = sung.filter { world[it.line] == VERSE }
                    val i = belt.indexOfLast { now >= it.start }
                    val ahead = belt.getOrNull(i + 1)?.let { out(((now - it.start + 260) / 260f).coerceIn(0f, 1f)) } ?: 0f
                    val head = i + ahead
                    for (k in (i + 4).coerceAtMost(belt.lastIndex) downTo (i - 5).coerceAtLeast(0)) {
                        val o = k - head
                        val gone = (-o / 4f).coerceIn(0f, 1f)
                        val y = if (o >= 0) h * (.66f + .085f * o) else h * (.66f - .24f * out(gone))
                        val focus = (1f - abs(o)).coerceIn(0f, 1f)
                        val scale = if (o >= 0) .62f + .08f * o else .62f - .42f * gone
                        val size = w * .12f * (scale + focus * (.75f + energy * .2f))
                        val alpha = if (o >= 0) .75f - .18f * o + focus * .25f else (1f - gone * gone) * (.8f + focus * .2f)
                        word(belt[k].text, Offset(w / 2 + sin(o * 2f + time * 2f) * w * .012f * (1f - focus), y), size, alpha, null,
                            if (focus > .5f) -1 else 0xFFFFD97A.toInt(), if (focus > .5f) 0xFFFFC400.toInt() else 0)
                        if (o < -3f) sparkle(Offset(w / 2, y), w * .09f * sin(((-o - 3f).coerceIn(0f, 1f)) * PI.toFloat()))
                    }
                    for (side in 0..1) {
                        // Mirrored so that both lenses face the runway.
                        scale(if (side == 0) -1f else 1f, 1f, Offset(w * if (side == 0) .1f else .9f, h * .87f)) {
                            at(camera, Offset(w * if (side == 0) .1f else .9f, h * .87f), w * .25f)
                        }
                        val beat = i >= 0 && i % 2 == side && now - belt[i].start < 180
                        if (effects && beat) sparkle(Offset(w * if (side == 0) .12f else .88f, h * .825f), w * .16f, 1f - (now - belt[i].start) / 180f)
                    }
                }
                HIVE -> {
                    decor(comb, zoom)
                    val queen = Offset(w / 2, h * .28f)
                    repeat(3) {
                        val p = (time * .7f + it / 3f) % 1f
                        drawCircle(Color(0xFFFFF3B0), w * (.2f + p), queen, alpha = .35f * (1f - p), style = Stroke(w * .04f))
                    }
                    veil(h * .62f)
                    val width = w * .66f * (1f + energy * .05f)
                    val r = width * .4f
                    portrait(cover, Path().apply {
                        moveTo(queen.x - r, queen.y + r * .1f); lineTo(queen.x - r * .52f, queen.y - r * .66f); lineTo(queen.x + r * .52f, queen.y - r * .66f)
                        lineTo(queen.x + r, queen.y + r * .1f); lineTo(queen.x + r * .52f, queen.y + r * .9f); lineTo(queen.x - r * .52f, queen.y + r * .9f); close()
                    })
                    at(hex, queen, width)
                    val places = placed(px, h * .62f)
                    words.forEachIndexed { i, it ->
                        val t = (age(it) / 420f).coerceIn(0f, 1f)
                        if (t > 0f) {
                            val to = places[i]
                            val p = queen + (to - queen) * out(t)
                            // Honey rising inside the letters while the word is sung.
                            val level = to.y + px * .3f - px * 1.2f * (age(it) / 600f).coerceIn(0f, 1f)
                            val honey = android.graphics.LinearGradient(0f, level - 2f, 0f, level + 2f, -1, 0xFFFFB300.toInt(), android.graphics.Shader.TileMode.CLAMP)
                            word(it.text.uppercase(), p, px * back(t).coerceAtLeast(.05f), 1f, honey, -1)
                        }
                    }
                    repeat(6) {
                        val speed = .5f + it * .09f
                        val p = Offset(w / 2 + cos(time * speed + it * 1.7f) * w * .42f, h * (.18f + .13f * it) + sin(time * speed * 2.3f + it) * h * .035f)
                        rotate(-sin(time * speed + it * 1.7f) * 35f, p) { scale(.82f + .18f * abs(sin(time * 28f + it)), 1f, p) { at(bee, p, w * (.11f + .012f * it)) } }
                    }
                }
                JEWELS -> {
                    val landed = words.map { age(it) - 380f }.filter { it in 0f..220f }.minOrNull()
                    val shake = if (landed == null) 0f else sin(landed / 14f) * w * .018f * (1f - landed / 220f)
                    translate(shake, shake * .6f) {
                        decor(treasure, zoom + .02f)
                        val queen = Offset(w / 2, h * .27f)
                        rays(queen, -time * 9f, .25f)
                        val width = w * .5f
                        val height = width * oval.height / oval.width
                        val inside = Offset(queen.x, queen.y + height * .053f)
                        portrait(cover, Path().apply { addOval(Rect(inside - Offset(width * .35f, height * .3f), inside + Offset(width * .35f, height * .3f))) })
                        at(oval, queen, width)
                        repeat(16) {
                            val p = (random.nextFloat() + time * (.08f + random.nextFloat() * .1f)) % 1f
                            val x = random.nextFloat() * w
                            rotate(time * 90f + it * 40f, Offset(x, p * h)) { at(gem, Offset(x, p * h), w * (.03f + .035f * random.nextFloat()), .9f) }
                        }
                        veil(h * .58f)
                        val places = placed(px, h * .58f)
                        words.forEachIndexed { i, it ->
                            val t = (age(it) / 380f).coerceIn(0f, 1f)
                            if (t > 0f) {
                                val after = age(it) - 380f
                                val bounce = if (after in 0f..260f) sin(after / 260f * PI.toFloat()) * px * .45f else 0f
                                val p = places[i] - Offset(0f, h * .7f * (1f - t * t) + bounce)
                                word(it.text.uppercase(), p, px, 1f, diamonds, -1, 0xFFFFC400.toInt())
                                if (after in 0f..450f) {
                                    val q = after / 450f
                                    repeat(8) { n ->
                                        val a = n * PI.toFloat() / 4f
                                        at(gem, places[i] + Offset(cos(a) * q * w * .22f, sin(a) * q * w * .16f + q * q * h * .08f), w * .05f, 1f - q)
                                    }
                                    sparkle(places[i], w * .12f * (1f - q), 1f - q)
                                }
                            }
                        }
                    }
                }
                MIRRORS -> {
                    decor(mirrors, zoom + .04f * ((time * .1f) % 1f))
                    drawRect(Night.copy(alpha = .35f))
                    val queen = Offset(w / 2, h * .27f)
                    for (side in listOf(-1f, 1f, 0f)) {
                        val width = w * if (side == 0f) .46f else .25f
                        val c = queen + Offset(side * w * .37f, abs(side) * h * .035f)
                        val height = width * oval.height / oval.width
                        val inside = Offset(c.x, c.y + height * .053f)
                        portrait(cover, Path().apply { addOval(Rect(inside - Offset(width * .35f, height * .3f), inside + Offset(width * .35f, height * .3f))) })
                        at(oval, c, width, if (side == 0f) 1f else .7f)
                    }
                    veil(h * .62f)
                    val current = words.lastOrNull { age(it) >= 0f }
                    if (current != null) {
                        val t = (age(current) / 300f).coerceIn(0f, 1f)
                        val big = current.text.uppercase()
                        // Reflections ripple outwards, one after the other.
                        for (n in 3 downTo 1) {
                            val late = ((age(current) - n * 70f) / 300f).coerceIn(0f, 1f)
                            for (side in listOf(-1f, 1f)) word(big, Offset(w / 2 + side * w * .2f * n * out(late), h * .57f - n * h * .022f),
                                w * .16f * (1f - n * .2f), late * (.5f - n * .12f), null, 0xFFFFD700.toInt())
                        }
                        word(big, Offset(w / 2, h * .57f), w * .17f * back(t).coerceAtLeast(.05f) * (1f + energy * .08f), 1f, null, -1, 0xFFFF9D00.toInt())
                    }
                    val places = placed(w * .055f, h * .7f)
                    words.forEachIndexed { i, it -> word(it.text, places[i], w * .055f, if (age(it) >= 0f) 1f else .35f, null, if (it === current) 0xFFFFD700.toInt() else -1) }
                }
                else -> {
                    decor(hall, zoom + .05f * sin(time * .2f))
                    val centre = Offset(w / 2, h * .48f)
                    rays(centre, time * 10f, .3f + energy * .3f)
                    val width = w * .72f * (1f + energy * .05f) * (1f + .02f * sin(time * 2f))
                    portrait(cover, Path().apply {
                        fun p(x: Float, y: Float) = centre + Offset(x * width, y * width)
                        moveTo(p(-.22f, -.28f).x, p(-.22f, -.28f).y)
                        listOf(p(.22f, -.28f), p(.355f, .012f), p(0f, .325f), p(-.355f, .012f)).forEach { lineTo(it.x, it.y) }
                        close()
                    })
                    at(medal, centre, width)
                    val descend = if (effects) out(((now - began) / 1600f).coerceIn(0f, 1f)) else 1f
                    at(crown, Offset(w / 2, centre.y - width * .82f - (1f - descend) * h * .4f + sin(time * 1.6f) * h * .006f), w * .34f)
                    repeat(20) {
                        val p = (random.nextFloat() + time * (.05f + random.nextFloat() * .09f)) % 1f
                        val x = random.nextFloat() * w
                        rotate(time * 60f + it * 30f, Offset(x, p * h)) { at(gem, Offset(x, p * h), w * (.025f + .03f * random.nextFloat()), .85f) }
                    }
                }
            }
            if (bloom > 0f) drawCircle(Brush.radialGradient(listOf(Color.White, Gold.copy(alpha = .6f), Color.Transparent), center, h * .7f),
                h * .7f, center, alpha = bloom)
            goldWave(drip, pouring, if (pouring > 0f) 1f else draining, time)
        }
        Column(Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(top = 6.dp, start = 24.dp, end = 24.dp)
            .background(Night.copy(alpha = .88f), RoundedCornerShape(12.dp)).border(2.dp, Gold, RoundedCornerShape(12.dp))
            .padding(horizontal = 18.dp, vertical = 5.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = Color.White, maxLines = 1,
                modifier = Modifier.titleMarquee().testTag("immersive_title"))
            Text(artist, style = MaterialTheme.typography.bodySmall, color = Gold, maxLines = 1)
        }
    }
}
