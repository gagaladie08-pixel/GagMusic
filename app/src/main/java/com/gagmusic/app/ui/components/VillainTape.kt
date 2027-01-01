package com.gagmusic.app.ui.components

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*

/** A strip of pale masking tape with torn ends and its shadow on whatever is under it. */
internal fun DrawScope.paperTape(centre: Offset, width: Float, height: Float, alpha: Float) {
    if (alpha <= 0f) return
    val opacity = alpha.coerceAtMost(1f)
    val left = centre.x - width / 2
    val top = centre.y - height / 2
    val shape = Path().apply {
        moveTo(left, top)
        lineTo(left + width, top)
        for (i in 1..6) lineTo(left + width - if (i % 2 == 1) height * .16f else 0f, top + height * i / 6f)
        lineTo(left, top + height)
        for (i in 5 downTo 1) lineTo(left + if (i % 2 == 1) height * .16f else 0f, top + height * i / 6f)
        close()
    }
    translate(height * .09f, height * .16f) { drawPath(shape, Color.Black, alpha = .5f * opacity) }
    drawPath(shape, Color(0xFFEBDCB0), alpha = .93f * opacity)
    // The glossy ridge and the grain of the paper.
    drawLine(Color.White, Offset(left + height * .3f, top + height * .22f), Offset(left + width - height * .3f, top + height * .22f), height * .1f, alpha = .4f * opacity)
    for (i in 1..7) {
        val x = left + width * i / 8f
        drawLine(Color(0xFF8C7A4E), Offset(x, top + height * .1f), Offset(x + height * .1f, top + height * .9f), height * .025f, alpha = .35f * opacity)
    }
}
