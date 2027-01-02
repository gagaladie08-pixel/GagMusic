package com.gagmusic.app.ui.components

import android.graphics.Bitmap
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import com.gagmusic.app.data.LyricLine
import kotlin.math.*
import kotlin.random.Random

/** The worlds of "La Métamorphose", in song order. */
internal enum class Meta { INTRO, CHRYSALIS, BIRTH, SILVER, LIQUID, SWARM, CROWN }

/** One world per line. Blank lines (silences) stay in the world of the line before them. */
internal fun chaosPlan(lines: List<LyricLine>, chorus: BooleanArray): List<Meta> {
    var blocks = 0
    var inside = false
    for (i in lines.indices) if (lines[i].text.isNotBlank()) {
        if (chorus[i] && !inside) blocks++
        inside = chorus[i]
    }
    var seen = 0
    inside = false
    var world = Meta.INTRO
    return lines.indices.map { i ->
        if (lines[i].text.isNotBlank()) {
            if (chorus[i] && !inside) seen++
            inside = chorus[i]
            world = when {
                !chorus[i] -> if (seen == 0) Meta.CHRYSALIS else Meta.SILVER
                seen == 1 -> Meta.BIRTH
                seen == blocks -> Meta.SWARM
                else -> Meta.LIQUID
            }
        }
        world
    }
}

internal fun smooth(from: Float, to: Float, t: Float): Float {
    val u = ((t - from) / (to - from)).coerceIn(0f, 1f)
    return u * u * (3 - 2 * u)
}

private fun luminance(pixels: IntArray) = FloatArray(pixels.size) {
    val p = pixels[it]
    ((p shr 16 and 255) + (p shr 8 and 255) + (p and 255)) / 765f
}

private fun blur(source: FloatArray, width: Int, height: Int, radius: Int): FloatArray {
    val across = FloatArray(source.size)
    val out = FloatArray(source.size)
    for (y in 0 until height) for (x in 0 until width) {
        var sum = 0f
        for (d in -radius..radius) sum += source[y * width + (x + d).coerceIn(0, width - 1)]
        across[y * width + x] = sum / (radius * 2 + 1)
    }
    for (y in 0 until height) for (x in 0 until width) {
        var sum = 0f
        for (d in -radius..radius) sum += across[(y + d).coerceIn(0, height - 1) * width + x]
        out[y * width + x] = sum / (radius * 2 + 1)
    }
    return out
}

/** Cover colour on chrome: the brightest reflections stay chrome. */
private fun paint(chrome: Int, cover: Int, gain: Float, add: Float, shine: Float): Int {
    fun channel(shift: Int): Int {
        val tinted = (cover shr shift and 255) * gain + add
        return (tinted * (1 - shine) + (chrome shr shift and 255) * shine).toInt().coerceIn(0, 255)
    }
    return (chrome and (0xFF shl 24)) or (channel(16) shl 16) or (channel(8) shl 8) or channel(0)
}

private fun coloredWings(base: Bitmap, cover: Bitmap, mirrored: Boolean): Bitmap {
    val w = base.width
    val h = base.height
    val pixels = IntArray(w * h).also { base.getPixels(it, 0, w, 0, 0, w, h) }
    val side = if (mirrored) (h * .95f).toInt() else max(w, h)
    val art = Bitmap.createScaledBitmap(cover, side, side, true)
    val colors = IntArray(side * side).also { art.getPixels(it, 0, side, 0, 0, side, side) }
    val lum = luminance(pixels)
    for (y in 0 until h) for (x in 0 until w) {
        val i = y * w + x
        if (pixels[i] ushr 24 == 0) continue
        // Mirrored: the whole cover sits on each wing, its upper middle on the upper wing.
        val sx = if (mirrored) min(x, w - 1 - x) - (w * .25f - side * .48f).toInt() else x + (side - w) / 2
        val sy = if (mirrored) y + (h * .02f).toInt() else y + (side - h) / 2
        val color = colors[sy.coerceIn(0, side - 1) * side + sx.coerceIn(0, side - 1)]
        pixels[i] = paint(pixels[i], color, .72f + .45f * lum[i], 0f, ((lum[i] - .85f) / .15f).coerceIn(0f, 1f))
    }
    return Bitmap.createBitmap(pixels, w, h, Bitmap.Config.ARGB_8888)
}

/** The cover takes the shape of the crown, keeping its veins, drops and reflections. */
private fun coloredCrown(crown: Bitmap, cover: Bitmap): Bitmap {
    val w = crown.width
    val h = crown.height
    val pixels = IntArray(w * h).also { crown.getPixels(it, 0, w, 0, 0, w, h) }
    val side = (w * 1.06f).toInt()
    val art = Bitmap.createScaledBitmap(cover, side, side, true)
    val colors = IntArray(side * side).also { art.getPixels(it, 0, side, 0, 0, side, side) }
    // Lifts the dark parts of the cover so that they stay readable on chrome.
    val lift = IntArray(256) { (255 * (it / 255f).pow(.72f)).toInt() }
    val lum = luminance(pixels)
    val fine = blur(lum, w, h, 3)
    val soft = blur(lum, w, h, 9)
    val out = IntArray(w * h)
    for (y in 0 until h) for (x in 0 until w) {
        val i = y * w + x
        if (pixels[i] ushr 24 == 0) continue
        val dx = fine[y * w + min(x + 1, w - 1)] - fine[y * w + max(x - 1, 0)]
        val dy = fine[min(y + 1, h - 1) * w + x] - fine[max(y - 1, 0) * w + x]
        val bend = ((x - w / 2f) / (w / 2f)).pow(2) * h * .08f
        val sx = (x + (side - w) / 2 + dx * w * .035f).toInt().coerceIn(0, side - 1)
        val sy = (y - h * .7f + side * .5f + bend + dy * w * .035f).toInt().coerceIn(0, side - 1)
        val raw = colors[sy * side + sx]
        val color = (lift[raw shr 16 and 255] shl 16) or (lift[raw shr 8 and 255] shl 8) or lift[raw and 255]
        out[i] = paint(pixels[i], color, 1f + .3f * (soft[i] - .55f), (lum[i] - soft[i]) * 235f,
            ((lum[i] - .82f) / .18f).coerceIn(0f, 1f) * .75f)
    }
    return Bitmap.createBitmap(out, w, h, Bitmap.Config.ARGB_8888)
}

/** Three unfolding stages of one left wing (silver and covered), the body, a ready-made small butterfly and the crown. */
internal class ChaosSkins(val silver: List<ImageBitmap>, val covered: ImageBitmap, val body: ImageBitmap,
                          val mini: ImageBitmap, val crown: ImageBitmap, val crownColor: ImageBitmap,
                          val crownShape: List<Offset>, val cover: Bitmap?)

/** Heavy pixel work: call it off the main thread. Without a cover everything stays silver. */
internal fun chaosSkins(cover: Bitmap?, wings: List<Bitmap>, body: Bitmap, crown: Bitmap): ChaosSkins {
    val covered = cover?.let { coloredWings(wings[2], it, false) } ?: wings[2]
    val colored = cover?.let { coloredCrown(crown, it) } ?: crown
    return ChaosSkins(wings.map { it.asImageBitmap() }, covered.asImageBitmap(), body.asImageBitmap(),
        miniButterfly(wings[2], body), crown.asImageBitmap(), colored.asImageBitmap(), outline(crown), cover)
}

private fun miniButterfly(wing: Bitmap, body: Bitmap): ImageBitmap {
    val image = ImageBitmap(96, 72)
    CanvasDrawScope().draw(Density(1f), LayoutDirection.Ltr, Canvas(image), Size(96f, 72f)) {
        butterfly(wing.asImageBitmap(), body.asImageBitmap(), Offset(48f, 36f), 46f, 1f)
    }
    return image
}

/**
 * A butterfly whose wings turn and beat around the hinge on the thorax; the tips rise when they close.
 * [width] is the width of one wing.
 */
internal fun DrawScope.butterfly(wing: ImageBitmap, body: ImageBitmap, at: Offset, width: Float, flap: Float,
                                 alpha: Float = 1f) {
    val tall = width * wing.height / wing.width
    val bodyWidth = width * .6f
    val bodyHeight = bodyWidth * body.height / body.width
    val hinge = at.y - tall * .09f
    val open = flap.coerceIn(.25f, 1f)
    for (side in listOf(1f, -1f)) withTransform({
        translate(at.x - side * bodyWidth * .08f, hinge)
        scale(side, 1f, Offset.Zero)
        transform(Matrix().apply {
            values[Matrix.ScaleX] = open
            values[Matrix.SkewY] = (1f - open) * .45f
        })
        rotate(-9f, Offset.Zero)
    }) { piece(wing, -width * .97f, -tall * .41f, width, alpha, tall) }
    piece(body, at.x - bodyWidth / 2, hinge - bodyHeight * .43f, bodyWidth, alpha, bodyHeight)
}

/** Points along the crown's edge (two thirds) and inside it, in fractions of its width and height. */
private fun outline(crown: Bitmap): List<Offset> {
    val w = 140
    val h = (w * crown.height / crown.width).coerceAtLeast(1)
    val small = Bitmap.createScaledBitmap(crown, w, h, true)
    fun solid(x: Int, y: Int) = x in 0 until w && y in 0 until h && small.getPixel(x, y) ushr 24 > 80
    val edge = ArrayList<Offset>()
    val inside = ArrayList<Offset>()
    for (y in 0 until h) for (x in 0 until w) if (solid(x, y)) {
        val border = !solid(x - 3, y) || !solid(x + 3, y) || !solid(x, y - 3) || !solid(x, y + 3)
        (if (border) edge else inside).add(Offset(x / w.toFloat(), y / h.toFloat()))
    }
    // Farthest-point sampling spreads the butterflies evenly over the shape.
    fun spread(from: List<Offset>, count: Int): List<Offset> {
        if (from.size <= count) return from
        val far = FloatArray(from.size) { Float.MAX_VALUE }
        var next = 0
        return List(count) {
            val p = from[next]
            for (i in from.indices) far[i] = min(far[i], (from[i] - p).getDistanceSquared())
            next = far.indices.maxByOrNull { far[it] } ?: 0
            p
        }
    }
    return spread(edge, 110) + spread(inside, 50)
}

internal fun DrawScope.piece(image: ImageBitmap, x: Float, y: Float, width: Float, alpha: Float = 1f,
                             height: Float = width * image.height / image.width) {
    drawImage(image, dstOffset = IntOffset(x.toInt(), y.toInt()),
        dstSize = IntSize(width.toInt().coerceAtLeast(1), height.toInt().coerceAtLeast(1)),
        alpha = alpha.coerceIn(0f, 1f))
}

/** An image centred on [at], opened to [open] of its width. */
internal fun DrawScope.wings(image: ImageBitmap, at: Offset, width: Float, open: Float, alpha: Float = 1f, angle: Float = 0f) {
    val wide = width * open.coerceAtLeast(.04f)
    val tall = width * image.height / image.width * (.9f + .1f * min(open, 1f))
    rotate(angle, at) { piece(image, at.x - wide / 2, at.y - tall / 2, wide, alpha, tall) }
}

/** The mirrored butterfly, rippling like liquid metal, with its cover reflections. */
internal fun DrawScope.liquid(image: ImageBitmap, at: Offset, width: Float, open: Float, time: Float, strength: Float) {
    val wide = width * open.coerceAtLeast(.04f)
    val tall = width * image.height / image.width
    val columns = 12
    val rows = 12
    val points = FloatArray((columns + 1) * (rows + 1) * 2)
    var i = 0
    for (row in 0..rows) for (column in 0..columns) {
        val x = at.x - wide / 2 + wide * column / columns
        val y = at.y - tall / 2 + tall * row / rows
        points[i++] = x + strength * width * (.012f * sin(row * .9f + time * 3.2f) + .006f * sin(column * 1.7f - time * 4f))
        points[i++] = y + strength * width * .01f * sin(column * 1.1f + time * 2.7f)
    }
    drawContext.canvas.nativeCanvas.drawBitmapMesh(image.asAndroidBitmap(), columns, rows, points, 0, null, 0,
        android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG))
}

private fun jag(a: Offset, b: Offset, random: Random, depth: Int): List<Offset> {
    if (depth == 0) return listOf(a, b)
    val o = random.nextFloat() * .44f - .22f
    val middle = Offset((a.x + b.x) / 2 - (b.y - a.y) * o, (a.y + b.y) / 2 + (b.x - a.x) * o)
    return jag(a, middle, random, depth - 1).dropLast(1) + jag(middle, b, random, depth - 1)
}

/** A branching crack; points are in chrysalis widths, from its top left corner. */
internal fun chaosCracks(): List<List<List<Offset>>> {
    val ends = listOf(
        Offset(.53f, .39f) to Offset(.33f, 1.21f), Offset(.53f, .39f) to Offset(.79f, 1.02f),
        Offset(.33f, 1.21f) to Offset(.48f, 1.82f), Offset(.79f, 1.02f) to Offset(.58f, 1.91f),
        Offset(.47f, .79f) to Offset(.18f, 1.36f), Offset(.62f, .75f) to Offset(.84f, .55f),
        Offset(.36f, 1.30f) to Offset(.75f, 1.55f), Offset(.48f, .48f) to Offset(.22f, .72f))
    return ends.mapIndexed { n, (from, to) ->
        val random = Random(n * 7 + 4)
        val main = jag(from, to, random, 5)
        val heading = atan2(to.y - from.y, to.x - from.x)
        listOf(main) + listOf(7, 14, 22).map { k ->
            val angle = heading + (if (random.nextBoolean()) 1 else -1) * (.6f + random.nextFloat() * .6f)
            val long = .12f + random.nextFloat() * .14f
            jag(main[k], main[k] + Offset(cos(angle) * long, sin(angle) * long), random, 3)
        }
    }
}

internal fun DrawScope.crack(tree: List<List<Offset>>, origin: Offset, unit: Float, grow: Float, heat: Float) {
    tree.forEachIndexed { branch, points ->
        val count = (grow * (points.size - 1)).toInt()
        val base = unit * (if (branch == 0) .03f else .015f) * (1f + heat)
        for (k in 0 until count) {
            val a = origin + points[k] * unit
            val b = origin + points[k + 1] * unit
            val thick = base * (1f - k / points.size.toFloat() * .8f)
            drawLine(Color.White.copy(alpha = .18f + .3f * heat), a, b, thick * 3.4f, StrokeCap.Round)
            drawLine(Color(0xFF050508), a, b, thick * 1.7f, StrokeCap.Round)
            drawLine(Color.White, a, b, thick * .7f, StrokeCap.Round)
        }
    }
}

/** The shell breaks into triangles cut out of the chrysalis image itself. */
internal fun DrawScope.shards(shell: ImageBitmap, x: Float, y: Float, width: Float, seconds: Float) {
    if (seconds >= 1.6f) return
    val height = width * shell.height / shell.width
    val columns = 3
    val rows = 6
    val random = Random(2)
    val grid = List(rows + 1) { row ->
        List(columns + 1) { column ->
            val jx = if (column in 1 until columns) random.nextFloat() * .5f - .25f else 0f
            val jy = if (row in 1 until rows) random.nextFloat() * .5f - .25f else 0f
            Offset(x + width * (column + jx) / columns, y + height * (row + jy) / rows)
        }
    }
    val centre = Offset(x + width / 2, y + height / 2)
    for (row in 0 until rows) for (column in 0 until columns) {
        val a = grid[row][column]
        val b = grid[row][column + 1]
        val c = grid[row + 1][column]
        val d = grid[row + 1][column + 1]
        for (corners in listOf(Triple(a, b, c), Triple(b, d, c))) {
            val middle = (corners.first + corners.second + corners.third) / 3f
            val speed = 2f + random.nextFloat() * 2.5f
            val move = Offset((middle.x - centre.x) * speed * seconds,
                (middle.y - centre.y) * speed * .5f * seconds + height * (.4f * seconds * seconds - random.nextFloat() * .2f * seconds))
            val turn = (random.nextFloat() - .5f) * 500f * seconds
            val path = Path().apply {
                moveTo(corners.first.x, corners.first.y); lineTo(corners.second.x, corners.second.y)
                lineTo(corners.third.x, corners.third.y); close()
            }
            translate(move.x, move.y) {
                rotate(turn, middle) { clipPath(path) { piece(shell, x, y, width, 1f - smooth(.7f, 1.6f, seconds)) } }
            }
        }
    }
}

internal class Flyer(val at: Offset, val width: Float, val flap: Float, val angle: Float)

/** Where the small butterflies are, [seconds] after the burst. They keep hovering on screen. */
internal fun swarm(seconds: Float, centre: Offset, width: Float, height: Float): List<Flyer> {
    val random = Random(5)
    return List(40) {
        val x = random.nextFloat() * 2 - 1
        val y = random.nextFloat() * 2 - 1
        val size = width * (.07f + random.nextFloat() * .13f)
        val phase = random.nextFloat() * 6.3f
        val speed = 2.2f + random.nextFloat() * 2f
        val u = (seconds - random.nextFloat() * .5f).coerceAtLeast(0f)
        val k = 1f - exp(-u * 1.5f)
        val at = centre + Offset(x * width * .44f * (.25f + .75f * k) + sin(u * 1.3f + phase) * width * .06f * k,
            y * height * .2f * (.3f + .7f * k) - height * .05f * k - sin(u * 2.4f + phase) * height * .01f)
        Flyer(at, size * (.5f + .5f * k), .28f + .72f * abs(cos(u * speed * 2 + phase)), 14f * sin(u * 1.7f + phase))
    }
}

/** Points spread along the outline of the crown, in fractions of its box. */
internal val crownOutline = listOf(
    Offset(.02f, .28f), Offset(.09f, .41f), Offset(.17f, .16f), Offset(.25f, .28f), Offset(.33f, .44f), Offset(.43f, .24f),
    Offset(.50f, .01f), Offset(.57f, .24f), Offset(.67f, .44f), Offset(.75f, .28f), Offset(.83f, .16f), Offset(.91f, .41f),
    Offset(.98f, .28f), Offset(.96f, .55f), Offset(.95f, .75f), Offset(.92f, .90f), Offset(.76f, .89f), Offset(.62f, .95f),
    Offset(.50f, .99f), Offset(.38f, .95f), Offset(.24f, .89f), Offset(.08f, .90f), Offset(.05f, .75f), Offset(.04f, .55f))

internal fun crownPoint(fraction: Float): Offset {
    val lengths = crownOutline.indices.map { (crownOutline[(it + 1) % crownOutline.size] - crownOutline[it]).getDistance() }
    var left = fraction * lengths.sum()
    for (i in lengths.indices) {
        if (left <= lengths[i]) return crownOutline[i] + (crownOutline[(i + 1) % crownOutline.size] - crownOutline[i]) * (left / lengths[i])
        left -= lengths[i]
    }
    return crownOutline.first()
}
