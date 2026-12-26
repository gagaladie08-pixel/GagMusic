package com.gagmusic.app.ui.components

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import kotlin.math.*

private fun chance(i: Int) = (i * .5698403f + .173f) % 1f
private const val BURST = 650f

/** Cracks spreading from behind the cover; they grow for as long as the pause lasts. */
internal fun DrawScope.wallCracks(centre: Offset, side: Float, since: Float, duration: Float, energy: Float) {
    val grown = (since / (duration - BURST).coerceAtLeast(1f)).coerceIn(0f, 1f)
    val reach = max(size.width, size.height) * .65f
    repeat(11) { k ->
        val angle = (k + .6f * chance(k)) / 11f * 2f * PI.toFloat()
        val shown = (grown * 1.35f - .35f * chance(k + 31)).coerceIn(0f, 1f) * 12f
        fun point(i: Int): Offset {
            val far = side * .42f + (reach - side * .42f) * i / 12f
            val bend = angle + (chance(k * 13 + i) - .5f) * .34f
            return centre + Offset(cos(bend) * far, sin(bend) * far)
        }
        var from = point(0)
        for (i in 1..ceil(shown).toInt()) {
            val part = (shown - (i - 1)).coerceIn(0f, 1f)
            val to = from + (point(i) - from) * part
            val thick = size.width * .022f * (1f - i / 15f) * (.5f + .5f * grown)
            drawLine(Color(0xFFCC0000), from, to, thick * 2.2f, StrokeCap.Round, alpha = .35f + .3f * energy)
            drawLine(Color.Black, from, to, thick, StrokeCap.Round)
            drawLine(Color(0xFFE9DEC8), from + Offset(thick * .55f, thick * .3f), to + Offset(thick * .55f, thick * .3f), thick * .16f, alpha = .6f)
            // A side crack every third segment.
            if (i % 3 == 0 && part == 1f) {
                val turn = angle + if (chance(k + i) > .5f) .9f else -.9f
                drawLine(Color.Black, to, to + Offset(cos(turn), sin(turn)) * (side * .22f * chance(k * 5 + i) + side * .08f), thick * .5f, StrokeCap.Round)
            }
            from = to
        }
    }
}

/** The wall gives way just before the next line: shards of it fly at the screen. */
internal fun DrawScope.wallBurst(centre: Offset, since: Float, duration: Float) {
    val t = ((since - (duration - BURST)) / BURST).coerceIn(0f, 1f)
    if (t <= 0f) return
    drawRect(Color(0xFFCC0000), alpha = .4f * sin(t * PI.toFloat()))
    val fade = if (t > .75f) (1f - t) * 4f else 1f
    repeat(34) { i ->
        val angle = chance(i) * 2f * PI.toFloat()
        val away = size.width * (.12f + .35f * chance(i + 3)) + size.height * .7f * t * t
        val at = centre + Offset(cos(angle), sin(angle)) * away
        val big = size.width * (.04f + .09f * chance(i + 7)) * (.4f + 2.2f * t)
        rotate(360f * chance(i + 11) + 280f * t * (chance(i + 2) - .5f), at) {
            val shard = Path().apply {
                moveTo(at.x - big, at.y - big * .4f)
                lineTo(at.x + big * .7f, at.y - big * .7f)
                lineTo(at.x + big * .2f, at.y + big * .8f)
                close()
            }
            drawPath(shard, if (i % 4 == 0) Color(0xFF3F3A32) else Color(0xFF151313), alpha = fade)
            drawPath(shard, Color(0xFF6E6555), alpha = fade, style = Stroke(size.width * .004f))
        }
    }
}
