package com.gagmusic.app.ui.components

import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import kotlin.math.*

/** The engraved snake: its body strip and four heads (seen from above, then facing us). */
internal class SnakeSkin(val body: ImageBitmap, val top: ImageBitmap, val closed: ImageBitmap, val half: ImageBitmap, val open: ImageBitmap)

private fun soft(t: Float) = t.coerceIn(0f, 1f).let { it * it * (3f - 2f * it) }

/** The way in from the lower left, then a spiral that closes over the whole cover. */
private class Trail(centre: Offset, side: Float, screen: Float, screenHeight: Float) {
    private val xs = FloatArray(381)
    private val ys = FloatArray(381)
    private val at = FloatArray(381)
    val length: Float

    init {
        val outer = side * .74f
        val start = PI.toFloat() * .75f
        val join = centre + Offset(cos(start), sin(start)) * outer
        val from = centre + Offset(-screen * .95f, screenHeight * .42f)
        val bend = join - Offset(-sin(start), cos(start)) * (screen * .5f)
        for (i in 0..380) {
            val point = if (i < 80) {
                val t = i / 80f
                from * ((1 - t) * (1 - t)) + bend * (2 * t * (1 - t)) + join * (t * t)
            } else {
                val u = (i - 80) / 300f
                val angle = start + u * 3.2f * 2f * PI.toFloat()
                centre + Offset(cos(angle), sin(angle)) * (outer * (1f - u * .93f))
            }
            xs[i] = point.x
            ys[i] = point.y
            at[i] = if (i == 0) 0f else at[i - 1] + hypot(xs[i] - xs[i - 1], ys[i] - ys[i - 1])
        }
        length = at[380]
    }

    /** Position at a distance along the trail; straight lines continue past both ends. */
    fun point(distance: Float): Offset {
        var low = 0
        var high = 379
        while (low < high) {
            val middle = (low + high + 1) / 2
            if (at[middle] <= distance) low = middle else high = middle - 1
        }
        val t = (distance - at[low]) / (at[low + 1] - at[low]).coerceAtLeast(.001f)
        return Offset(xs[low] + (xs[low + 1] - xs[low]) * t, ys[low] + (ys[low + 1] - ys[low]) * t)
    }
}

/** The body strip bent along the trail, up to [head]. The scales travel with the snake. */
private fun DrawScope.body(skin: SnakeSkin, trail: Trail, head: Float, width: Float, time: Float, alpha: Float) {
    if (alpha <= 0f || head <= 0f) return
    val tile = width * skin.body.height / skin.body.width
    val rows = 28
    val bitmap = skin.body.asAndroidBitmap()
    val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply { this.alpha = (alpha * 255).toInt() }
    val shade = Paint(paint).apply {
        colorFilter = PorterDuffColorFilter(android.graphics.Color.BLACK, PorterDuff.Mode.SRC_IN)
        this.alpha = (alpha * 150).toInt()
    }
    val pieces = ceil(head / tile).toInt().coerceAtMost(40)
    for (piece in pieces - 1 downTo 0) {
        val top = head - piece * tile
        val shadow = FloatArray((rows + 1) * 4)
        val skinned = FloatArray((rows + 1) * 4)
        for (row in 0..rows) {
            // Every other piece is flipped so that the joins never show.
            val along = if (piece % 2 == 0) row / rows.toFloat() else 1f - row / rows.toFloat()
            val s = top - tile * (1f - along)
            val here = trail.point(s)
            val ahead = trail.point(s + width * .15f) - here
            val length = ahead.getDistance().coerceAtLeast(.001f)
            val across = Offset(-ahead.y / length, ahead.x / length)
            val crawl = across * (sin(s / (width * 1.5f) - time * 5f) * width * .07f)
            val tail = (.35f + .65f * (s / (width * 4f))).coerceIn(.2f, 1f)
            val centre = here + crawl
            val half = across * (width / 2f * tail)
            val o = row * 4
            skinned[o] = centre.x + half.x; skinned[o + 1] = centre.y + half.y
            skinned[o + 2] = centre.x - half.x; skinned[o + 3] = centre.y - half.y
            val wide = half * 1.28f
            val drop = width * .07f
            shadow[o] = centre.x + wide.x + drop; shadow[o + 1] = centre.y + wide.y + drop
            shadow[o + 2] = centre.x - wide.x + drop; shadow[o + 3] = centre.y - wide.y + drop
        }
        val canvas = drawContext.canvas.nativeCanvas
        canvas.drawBitmapMesh(bitmap, 1, rows, shadow, 0, null, 0, shade)
        canvas.drawBitmapMesh(bitmap, 1, rows, skinned, 0, null, 0, paint)
    }
}

/** A head picture of the given [width], pinned at the fraction [pin] of its height. */
private fun DrawScope.head(image: ImageBitmap, at: Offset, width: Float, pin: Float, alpha: Float, degrees: Float = 0f) {
    if (alpha <= 0f || width < 2f) return
    val height = width * image.height / image.width
    rotate(degrees, at) {
        drawImage(image, dstOffset = IntOffset((at.x - width / 2).toInt(), (at.y - height * pin).toInt()),
            dstSize = IntSize(width.toInt(), height.toInt()), alpha = alpha.coerceAtMost(1f))
    }
}

/**
 * One silence, [since] milliseconds after it began and [duration] long: the snake winds over the cover
 * until it has swallowed it, rears up, opens its mouth and leaps out of the screen. The speed follows the
 * duration. Under 6 s it only rears and leaps; under 2 s it stays away. Without [leaps] it stays coiled.
 */
internal fun DrawScope.snakeAct(skin: SnakeSkin, centre: Offset, side: Float, since: Float, duration: Float,
    time: Float, energy: Float, leaps: Boolean) {
    if (duration < 2_000f) return
    val w = size.width
    val leap = (duration * .28f).coerceIn(1_400f, 2_200f)
    val coils = duration >= 6_000f
    val strikeAt = duration - leap
    val p = if (leaps) ((since - strikeAt) / leap).coerceIn(0f, 1f) else 0f
    val width = side * .25f
    var from = centre
    var degrees = 0f
    if (coils) {
        val x = (since / (if (leaps) strikeAt - 300f else duration * .85f)).coerceIn(0f, 1f)
        val progress = .55f * x + .45f * soft(x)
        val trail = Trail(centre, side, w, size.height)
        val tip = trail.point(progress * trail.length)
        val back = tip - trail.point(progress * trail.length - width * .5f)
        val squeeze = if (x >= 1f) 1f + .035f * sin(time * 7f) + .03f * energy else 1f
        val gone = 1f - soft((p - .72f) / .28f)
        body(skin, trail, progress * trail.length, width * squeeze, time, gone)
        from = tip
        degrees = atan2(back.y, back.x) * 180f / PI.toFloat() + 90f
        // Seen from above while it winds, fading as it lifts its face.
        val lifted = soft(p / .2f)
        val look = width * 1.9f
        if (since % 1_300f < 380f && p == 0f) rotate(degrees, tip) {
            val snout = tip + Offset(0f, -look * 1.12f)
            val fork = snout + Offset(sin(time * 30f) * width * .08f, -width * .45f)
            drawLine(Color(0xFFB00014), snout, fork, width * .07f, StrokeCap.Round)
            drawLine(Color(0xFFB00014), fork, fork + Offset(-width * .14f, -width * .22f), width * .045f, StrokeCap.Round)
            drawLine(Color(0xFFB00014), fork, fork + Offset(width * .14f, -width * .22f), width * .045f, StrokeCap.Round)
        }
        head(skin.top, tip, look, .82f, 1f - lifted, degrees)
    }
    if (!leaps || p <= 0f) return

    // Rear up, draw back, then lunge at whoever is watching.
    val rise = soft(p / .22f)
    val gather = soft((p - .22f) / .2f)
    val lunge = ((p - .42f) / .3f).coerceIn(0f, 1f).let { it * it }
    val past = soft((p - .72f) / .28f)
    var width2 = width * 1.9f + (side * .8f - width * 1.9f) * rise
    width2 *= 1f - .2f * gather
    width2 += (w * 1.3f - width2) * lunge + w * .55f * past
    val middle = if (coils) from + (centre - from) * rise else centre
    val focus = middle + (Offset(w / 2f, size.height * .5f) - middle) * lunge
    val shake = if (p in .62f..(.9f)) sin(since * .11f) * w * .018f * (1f - past) else 0f
    val eyes = focus + Offset(shake, -width2 * .42f + sin(since * .006f) * width * .1f * (1f - lunge))
    val fade = (if (coils) soft(p / .12f) else soft(p / .2f)) * (1f - soft((p - .86f) / .14f))
    val half = soft((p - .45f) / .06f)
    val wide = soft((p - .56f) / .06f)
    drawRect(Color.Black, alpha = .5f * lunge * (1f - soft((p - .86f) / .14f)))
    head(skin.closed, eyes, width2, .296f, fade * (1f - soft((half - .5f) * 2f)))
    head(skin.half, eyes, width2, .296f, fade * half * (1f - soft((wide - .5f) * 2f)))
    head(skin.open, eyes, width2, .124f, fade * wide)
}
