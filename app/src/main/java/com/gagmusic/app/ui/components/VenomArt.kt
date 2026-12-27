package com.gagmusic.app.ui.components

import android.graphics.*
import kotlin.math.*
import kotlin.random.Random

internal fun venomEase(t: Float) = 1f - (1f - t.coerceIn(0f, 1f)).pow(3)

private fun channel(v: Float) = v.roundToInt().coerceIn(0, 255)

private fun overlay(base: Float, top: Float) =
    if (base < 128f) 2f * base * top / 255f else 255f - 2f * (255f - base) * (255f - top) / 255f

private fun boxBlur(source: FloatArray, side: Int, radius: Int): FloatArray {
    val across = FloatArray(source.size)
    val out = FloatArray(source.size)
    for (pass in 0..1) {
        val from = if (pass == 0) source else across
        val to = if (pass == 0) across else out
        for (line in 0 until side) {
            fun at(i: Int) = i.coerceIn(0, side - 1).let { if (pass == 0) line * side + it else it * side + line }
            var sum = 0f
            for (i in -radius..radius) sum += from[at(i)]
            for (i in 0 until side) {
                to[at(i)] = sum / (2 * radius + 1)
                sum += from[at(i + radius + 1)] - from[at(i - radius)]
            }
        }
    }
    return out
}

/** The cover printed on the wall: it follows the creases and the light of the paper under it. Run off the main thread. */
internal fun venomPoster(cover: Bitmap, wall: Bitmap, side: Int = 512): Bitmap {
    val art = IntArray(side * side)
    Bitmap.createScaledBitmap(cover, side, side, true).getPixels(art, 0, side, 0, 0, side, side)
    val patch = Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888)
    Canvas(patch).drawBitmap(wall, Rect(150, 461, 659, 970), Rect(0, 0, side, side), Paint(Paint.FILTER_BITMAP_FLAG))
    val paper = IntArray(side * side)
    patch.getPixels(paper, 0, side, 0, 0, side, side)
    val lum = FloatArray(side * side) { val c = paper[it]; .3f * Color.red(c) + .59f * Color.green(c) + .11f * Color.blue(c) }
    val soft = boxBlur(lum, side, 3)
    val wide = boxBlur(lum, side, 9)
    val random = Random(22)
    val out = IntArray(side * side)
    for (y in 0 until side) for (x in 0 until side) {
        val i = y * side + x
        val dx = (soft[y * side + min(side - 1, x + 4)] - soft[y * side + max(0, x - 4)]) * .13f
        val dy = (soft[min(side - 1, y + 4) * side + x] - soft[max(0, y - 4) * side + x]) * .13f
        val pixel = art[(y + dy).toInt().coerceIn(0, side - 1) * side + (x + dx).toInt().coerceIn(0, side - 1)]
        val relief = 128f + (soft[i] - wide[i]) * .9f
        val light = max(185f, 255f - (x * .55f + y * .45f) / side * 70f) / 255f
        val grain = 128f + (random.nextFloat() - .5f) * 22f
        fun tone(v: Int): Int {
            val pressed = overlay(v.toFloat(), relief.coerceIn(0f, 255f)) * light * .92f + 4f
            val lifted = 255f * (pressed.coerceIn(0f, 255f) / 255f).pow(.72f) * 1.06f
            return channel(overlay(lifted.coerceIn(0f, 255f), grain))
        }
        out[i] = Color.rgb(tone(Color.red(pixel)), tone(Color.green(pixel)), tone(Color.blue(pixel)))
    }
    val print = Bitmap.createBitmap(out, side, side, Bitmap.Config.ARGB_8888)
    // Torn outline.
    val edge = Path()
    val corners = listOf(6f to 8f, side - 8f to 5f, side - 6f to side - 10f, 9f to side - 6f)
    corners.forEachIndexed { c, (ax, ay) ->
        val (bx, by) = corners[(c + 1) % 4]
        for (k in 0 until 34) {
            val px = ax + (bx - ax) * k / 34f + (random.nextFloat() - .5f) * 8f
            val py = ay + (by - ay) * k / 34f + (random.nextFloat() - .5f) * 8f
            if (c == 0 && k == 0) edge.moveTo(px, py) else edge.lineTo(px, py)
        }
    }
    edge.close()
    val torn = Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888)
    Canvas(torn).drawPath(edge, Paint(Paint.ANTI_ALIAS_FLAG).apply { shader = BitmapShader(print, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP) })
    return torn
}

/** A copy of the cover that fades out towards its edges, for the bridge tunnel. */
internal fun venomSoft(cover: Bitmap, side: Int = 512): Bitmap {
    val out = Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(out)
    canvas.drawBitmap(cover, null, Rect(0, 0, side, side), Paint(Paint.FILTER_BITMAP_FLAG))
    canvas.drawRect(0f, 0f, side.toFloat(), side.toFloat(), Paint().apply {
        xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN)
        shader = RadialGradient(side * .5f, side * .44f, side * .52f, intArrayOf(Color.BLACK, Color.BLACK, Color.TRANSPARENT),
            floatArrayOf(0f, .62f, 1f), Shader.TileMode.CLAMP)
    })
    return out
}
