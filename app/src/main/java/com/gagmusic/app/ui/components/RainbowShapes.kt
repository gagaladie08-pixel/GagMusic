package com.gagmusic.app.ui.components

import android.graphics.Paint as TextPaint
import android.graphics.PathMeasure as TextMeasure
import android.graphics.Typeface
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import kotlin.math.*

private fun ease(t: Float) = t.coerceIn(0f, 1f).let { it * it * (3f - 2f * it) }

/**
 * The cover wrapped on a turning ball. Thin vertical strips follow the longitude, and the cover is
 * mirrored on the far side so there is never a seam. Works on every supported Android version.
 */
internal fun DrawScope.coverSphere(cover: ImageBitmap?, centre: Offset, radius: Float, turn: Float, rim: Color) {
    if (radius < 2f) return
    val circle = Path().apply { addOval(Rect(centre, radius)) }
    clipPath(circle) {
        drawCircle(Brush.verticalGradient(listOf(Color(0xFFFF4DA6), Color(0xFF9B4DFF), Color(0xFF4D79FF)),
            centre.y - radius, centre.y + radius), radius, centre)
        if (cover != null) {
            val strips = 72
            val step = radius * 2 / strips
            repeat(strips) { i ->
                val left = -radius + i * step
                val from = asin((left / radius).coerceIn(-1f, 1f))
                val to = asin(((left + step) / radius).coerceIn(-1f, 1f))
                val u = ((from + to) / 2 + turn) / PI.toFloat() + .5f
                var fold = u % 2f
                if (fold < 0f) fold += 2f
                val mirrored = fold > 1f
                if (mirrored) fold = 2f - fold
                val slice = ((to - from) / PI.toFloat() * cover.width).roundToInt().coerceIn(1, cover.width)
                val source = (fold * cover.width - slice / 2f).roundToInt().coerceIn(0, cover.width - slice)
                val x = centre.x + left
                scale(if (mirrored) -1f else 1f, 1f, Offset(x + step / 2, centre.y)) {
                    drawImage(cover, srcOffset = IntOffset(source, 0), srcSize = IntSize(slice, cover.height),
                        dstOffset = IntOffset(floor(x).toInt(), (centre.y - radius).toInt()),
                        dstSize = IntSize(ceil(step).toInt() + 1, (radius * 2).toInt()))
                }
            }
        }
        val light = centre + Offset(-radius * .35f, -radius * .4f)
        drawCircle(Brush.radialGradient(listOf(Color.White.copy(alpha = .28f), Color.Transparent), light, radius * .9f), radius, centre)
        drawCircle(Brush.radialGradient(.6f to Color.Transparent, 1f to Color(0xFF0A0010).copy(alpha = .75f), center = centre, radius = radius), radius, centre)
    }
    drawCircle(rim, radius, centre, alpha = .7f, style = Stroke(radius * .035f))
}

private const val GRID = 4

private class Move(val row: Boolean, val line: Int, val by: Int)

private val solving = listOf(Move(true, 1, 1), Move(false, 2, -1), Move(true, 2, -1), Move(false, 1, 1), Move(true, 0, 2), Move(false, 3, -1))

private fun IntArray.turned(move: Move, by: Int = move.by): IntArray {
    val result = copyOf()
    for (i in 0 until GRID) {
        val j = (i + by + GRID) % GRID
        if (move.row) result[move.line * GRID + j] = this[move.line * GRID + i]
        else result[j * GRID + move.line] = this[i * GRID + move.line]
    }
    return result
}

/** The board from which the solving moves lead back to the whole cover. */
private val scrambled: IntArray = solving.asReversed().fold(IntArray(GRID * GRID) { it }) { board, move -> board.turned(move, -move.by) }

private fun diamondPath(centre: Offset, width: Float) = Path().apply {
    fun at(x: Float, y: Float) = Offset(centre.x + x * width, centre.y + y * width)
    moveTo(at(-.5f, -.1f).x, at(-.5f, -.1f).y)
    listOf(at(-.3f, -.38f), at(.3f, -.38f), at(.5f, -.1f), at(0f, .48f)).forEach { lineTo(it.x, it.y) }
    close()
}

/** One square of the cover, [index] counted row by row. */
private fun DrawScope.piece(cover: ImageBitmap?, index: Int, topLeft: Offset, side: Float, alpha: Float) {
    if (cover == null) {
        drawRect(listOf(Color(0xFFFF4DA6), Color(0xFF4D79FF), Color(0xFF9B4DFF), Color(0xFFFFD700))[index % 4], topLeft, Size(side, side), alpha = alpha)
        return
    }
    val w = cover.width / GRID
    val h = cover.height / GRID
    drawImage(cover, srcOffset = IntOffset(index % GRID * w, index / GRID * h), srcSize = IntSize(w, h),
        dstOffset = IntOffset(topLeft.x.toInt(), topLeft.y.toInt()), dstSize = IntSize(ceil(side).toInt(), ceil(side).toInt()), alpha = alpha)
}

/**
 * The diamond puzzle, on a five second loop: three seconds of sliding rows and columns until the cover
 * is whole, then two seconds of the whole cover (the last 0.4 s shuffles it again).
 */
internal fun DrawScope.puzzleDiamond(cover: ImageBitmap?, centre: Offset, width: Float, clock: Long, alpha: Float) {
    if (alpha <= 0f || width < 2f) return
    val c = (clock.coerceAtLeast(0L) % 5_000L).toFloat()
    var board = scrambled
    var move: Move? = null
    var by = 0
    var progress = 0f
    var whole = 0f
    when {
        c < 3_000f -> {
            val i = (c / 500f).toInt()
            repeat(i) { board = board.turned(solving[it]) }
            move = solving[i]; by = solving[i].by
            progress = ease((c % 500f) / 400f)
        }
        c < 4_600f -> {
            solving.forEach { board = board.turned(it) }
            whole = ease((c - 3_000f) / 250f) * (1f - ease((c - 4_400f) / 200f))
        }
        else -> {
            val at = (c - 4_600f) / 400f * solving.size
            val i = at.toInt().coerceAtMost(solving.lastIndex)
            solving.forEach { board = board.turned(it) }
            repeat(i) { val m = solving[solving.lastIndex - it]; board = board.turned(m, -m.by) }
            move = solving[solving.lastIndex - i]; by = -move!!.by
            progress = ease(at - i)
        }
    }
    val shape = diamondPath(centre, width)
    val square = Offset(centre.x - width / 2, centre.y - width * .45f)
    val cell = width / GRID
    clipPath(shape) {
        repeat(GRID * GRID) { position ->
            val row = position / GRID
            val column = position % GRID
            val turning = move
            val alongRow = turning != null && turning.row && turning.line == row
            val alongColumn = turning != null && !turning.row && turning.line == column
            val gap = cell * .025f * (1f - whole)
            var x = column * cell + if (alongRow) by * cell * progress else 0f
            var y = row * cell + if (alongColumn) by * cell * progress else 0f
            fun put() = piece(cover, board[position], square + Offset(x + gap, y + gap), cell - gap * 2, alpha)
            clipRect(square.x, square.y, square.x + width, square.y + width) {
                put()
                // A piece leaving one side comes back on the other.
                if (x < 0f) { x += width; put() } else if (x > width - cell) { x -= width; put() }
                if (y < 0f) { y += width; put() } else if (y > width - cell) { y -= width; put() }
            }
        }
        // While whole, a single reflection crosses the stone.
        if (whole > 0f) {
            val sweep = centre.x + width * (-.9f + 1.8f * ((c - 3_000f) / 1_400f).coerceIn(0f, 1f))
            drawRect(Brush.linearGradient(listOf(Color.Transparent, Color.White.copy(alpha = .45f), Color.Transparent),
                Offset(sweep - width * .18f, centre.y - width * .1f), Offset(sweep + width * .18f, centre.y + width * .1f)),
                Offset(centre.x - width / 2, centre.y - width / 2), Size(width, width), alpha = alpha * whole)
        }
    }
    // Facets drawn as fine lines near the edges, leaving the middle clear.
    fun at(x: Float, y: Float) = Offset(centre.x + x * width, centre.y + y * width)
    listOf(at(-.3f, -.38f) to at(-.25f, -.1f), at(.3f, -.38f) to at(.25f, -.1f), at(-.3f, -.38f) to at(-.5f, -.1f),
        at(-.5f, -.1f) to at(-.25f, -.1f), at(.25f, -.1f) to at(.5f, -.1f), at(-.25f, -.1f) to at(0f, .48f),
        at(.25f, -.1f) to at(0f, .48f)).forEach { drawLine(Color.White, it.first, it.second, width * .004f, alpha = alpha * .4f) }
    drawPath(shape, Brush.linearGradient(listOf(Color(0xFFFF4DA6), Color.White, Color(0xFF4D79FF)), at(-.5f, -.4f), at(.5f, .4f)),
        alpha = alpha, style = Stroke(width * .018f, join = StrokeJoin.Round))
}

/**
 * The planet bursts into pieces of the cover that gather into the diamond ([t] from 0 to 1);
 * played backwards on the way out of a chorus.
 */
internal fun DrawScope.shards(cover: ImageBitmap?, planet: Offset, radius: Float, gem: Offset, width: Float, t: Float, alpha: Float) {
    if (alpha <= 0f) return
    val smooth = ease(t)
    val burst = sin(t.coerceIn(0f, 1f) * PI.toFloat())
    repeat(GRID * GRID) { index ->
        val home = scrambled.indexOf(index)
        val fromSide = radius * 2 / GRID
        val from = planet + Offset((index % GRID - 1.5f) * fromSide, (index / GRID - 1.5f) * fromSide)
        val toSide = width / GRID
        val to = gem + Offset((home % GRID - 1.5f) * toSide, (home / GRID - 1.5f) * toSide + width * .05f)
        val away = Offset(index % GRID - 1.5f, index / GRID - 1.5f)
        val at = from + (to - from) * smooth + away * (width * .16f * burst)
        val side = (fromSide + (toSide - fromSide) * smooth) * (1f - .18f * burst)
        rotate(burst * (if (index % 2 == 0) 110f else -110f), at) {
            piece(cover, index, at - Offset(side / 2, side / 2), side, alpha)
            drawRect(Color.White, at - Offset(side / 2, side / 2), Size(side, side), alpha = alpha * burst * .8f, style = Stroke(side * .04f))
        }
    }
}

/** Points along the outline of the title, one list per letter contour, for a map [width] pixels wide. */
internal fun constellation(title: String, width: Float, middle: Float): List<List<Offset>> {
    val words = title.trim().split(' ').filter { it.isNotEmpty() }
    var rows = listOf(words.joinToString(" "))
    if (rows[0].length > 12 && words.size > 1) {
        var cut = 1
        while (cut < words.size - 1 && words.take(cut).joinToString(" ").length < rows[0].length / 2) cut++
        rows = listOf(words.take(cut).joinToString(" "), words.drop(cut).joinToString(" "))
    }
    val paint = TextPaint().apply { typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD); textSize = 100f }
    val longest = rows.maxOf { paint.measureText(it) }.coerceAtLeast(1f)
    paint.textSize = (100f * width * .86f / longest).coerceAtMost(width * .2f)
    val result = mutableListOf<List<Offset>>()
    rows.forEachIndexed { index, row ->
        val path = android.graphics.Path()
        val y = middle + (index - (rows.size - 1) / 2f) * paint.textSize * 1.25f
        paint.getTextPath(row, 0, row.length, (width - paint.measureText(row)) / 2, y, path)
        val measure = TextMeasure(path, false)
        val point = FloatArray(2)
        do {
            val count = (measure.length / (paint.textSize * .2f)).toInt().coerceAtLeast(3)
            result.add((0..count).map { measure.getPosTan(measure.length * it / count, point, null); Offset(point[0], point[1]) })
        } while (measure.nextContour())
    }
    return result
}
