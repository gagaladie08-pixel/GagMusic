package com.gagmusic.app.ui.components

import android.content.res.Resources
import android.graphics.*
import com.gagmusic.app.R
import kotlin.math.*
import kotlin.random.Random

internal class SolaraImages(
    val dusk: Bitmap, val sand: Bitmap, val noon: Bitmap, val terrace: Bitmap, val palms: Bitmap,
    val wave: Bitmap, val loupe: Bitmap,
)

/** The cover melted into a disc of light, and the grains of colour that can redraw it. */
internal class SolaraSun(val disc: Bitmap, val grains: List<Grain>) {
    class Grain(val x: Float, val y: Float, val color: Int)
}

internal fun solaraImages(resources: Resources): SolaraImages {
    fun load(id: Int) = BitmapFactory.decodeResource(resources, id, BitmapFactory.Options().apply { inScaled = false })
        .also { it.prepareToDraw() }
    return SolaraImages(load(R.drawable.solara_dusk), load(R.drawable.solara_sand), load(R.drawable.solara_noon),
        load(R.drawable.solara_terrace), load(R.drawable.solara_palms), load(R.drawable.solara_wave), load(R.drawable.solara_loupe))
}

private const val DISC = 512
private const val GRAINS = 34

/** Run off the main thread. A missing cover gives a plain golden sun. */
internal fun solaraSun(cover: Bitmap?): SolaraSun {
    val disc = Bitmap.createBitmap(DISC, DISC, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(disc)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    val half = DISC / 2f
    if (cover == null) {
        paint.shader = LinearGradient(0f, 0f, 0f, DISC.toFloat(), 0xFFFFE9A0.toInt(), 0xFFFF7A2A.toInt(), Shader.TileMode.CLAMP)
        canvas.drawPaint(paint)
    } else {
        val side = min(cover.width, cover.height)
        val left = (cover.width - side) / 2
        val top = (cover.height - side) / 2
        canvas.drawBitmap(cover, Rect(left, top, left + side, top + side), Rect(0, 0, DISC, DISC), paint)
    }
    // Warm rim, then an edge that fades into the sky: never a sticker.
    paint.shader = RadialGradient(half, half, half, intArrayOf(0, 0, 0xB0FFB040.toInt()), floatArrayOf(0f, .6f, 1f), Shader.TileMode.CLAMP)
    paint.xfermode = PorterDuffXfermode(PorterDuff.Mode.SCREEN)
    canvas.drawPaint(paint)
    paint.shader = RadialGradient(half, half, half, intArrayOf(-1, -1, 0x00FFFFFF), floatArrayOf(0f, .8f, 1f), Shader.TileMode.CLAMP)
    paint.xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN)
    canvas.drawPaint(paint)
    disc.prepareToDraw()
    return SolaraSun(disc, grainsOf(disc))
}

private fun grainsOf(disc: Bitmap): List<SolaraSun.Grain> {
    val step = DISC / GRAINS
    val random = Random(7)
    val grains = mutableListOf<SolaraSun.Grain>()
    for (row in 0 until GRAINS) for (column in 0 until GRAINS) {
        val color = disc.getPixel(column * step + step / 2, row * step + step / 2)
        val x = (column + .5f) / GRAINS * 2f - 1f
        val y = (row + .5f) / GRAINS * 2f - 1f
        if (hypot(x, y) < .9f) grains.add(SolaraSun.Grain(x, y, color or 0xFF000000.toInt()))
    }
    grains.shuffle(random)
    return grains
}
