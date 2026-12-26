package com.gagmusic.app.ui.components

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import kotlin.math.*

/* The rooms of « La revanche en une » : chambre noire, kiosque, et le feu qui ouvre les refrains. */

/** An image drawn [width] wide around [centre], keeping its own proportions. */
internal fun DrawScope.prop(image: ImageBitmap, centre: Offset, width: Float, alpha: Float = 1f) {
    if (alpha <= 0f || width < 1f) return
    val height = width * image.height / image.width
    drawImage(image, dstOffset = IntOffset((centre.x - width / 2).toInt(), (centre.y - height / 2).toInt()),
        dstSize = IntSize(width.toInt(), height.toInt()), alpha = alpha.coerceAtMost(1f))
}

/** A full-screen backdrop, cropped to fill. */
internal fun DrawScope.room(image: ImageBitmap, zoom: Float, alpha: Float) {
    if (alpha <= 0f) return
    val scale = max(size.width / image.width, size.height / image.height) * zoom
    prop(image, Offset(size.width / 2, size.height / 2), image.width * scale, alpha)
}

/** Where the film hangs, from the width of the screen. */
internal class Film(w: Float, line: ImageBitmap) {
    val lineWidth = w * 1.28f
    val lineHeight = lineWidth * line.height / line.width
    val lineTop = w * .36f
    val top = lineTop + lineHeight * .62f
    val tall = w * .52f
    val middle = top + w * .27f
}

/** A strip of three frames under the clothes line; the middle one is left for the cover itself. */
internal fun DrawScope.filmStrip(cover: ImageBitmap?, film: Film, alpha: Float) {
    if (alpha <= 0f) return
    val w = size.width
    drawRect(Color(0xFF0B0707), Offset(w * .03f, film.top), Size(w * .94f, film.tall), alpha = alpha)
    repeat(19) { i ->
        val x = w * (.047f + .049f * i)
        for (y in listOf(film.top + w * .018f, film.top + film.tall - w * .044f)) {
            drawRect(Color(0xFF7A2A22), Offset(x, y), Size(w * .022f, w * .026f), alpha = alpha * .8f)
        }
    }
    for (x in listOf(.055f, .725f)) {
        val corner = Offset(w * x, film.middle - w * .11f)
        drawRect(Color(0xFF3A0B0B), corner, Size(w * .22f, w * .22f), alpha = alpha)
        if (cover != null) drawImage(cover, dstOffset = IntOffset(corner.x.toInt(), corner.y.toInt()),
            dstSize = IntSize((w * .22f).toInt(), (w * .22f).toInt()), alpha = alpha * .8f,
            colorFilter = ColorFilter.tint(Color(0xFFFF5548), BlendMode.Modulate))
    }
}

/** The bath: a red veil on the frame that clears as the picture develops, and ripples in the tray. */
internal fun DrawScope.developing(centre: Offset, side: Float, developed: Float, alpha: Float) {
    val corner = centre - Offset(side / 2, side / 2)
    drawRect(Color(0xFFD00000), corner, Size(side, side), alpha = .85f * alpha, blendMode = BlendMode.Multiply)
    drawRect(Color(0xFF8A2C28), corner, Size(side, side), alpha = (1f - developed) * .92f * alpha)
}

internal fun DrawScope.ripples(centre: Offset, time: Float, alpha: Float) {
    repeat(3) { k ->
        val r = (time * .45f + k / 3f) % 1f
        val half = Size(size.width * .34f * r, size.width * .12f * r)
        drawOval(Color(0xFFFF5A4A), centre - Offset(half.width, half.height), half * 2f,
            alpha = (1f - r) * .5f * alpha, style = Stroke(size.width * .004f))
    }
}
