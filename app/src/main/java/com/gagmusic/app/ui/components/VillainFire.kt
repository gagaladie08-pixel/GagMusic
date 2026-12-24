package com.gagmusic.app.ui.components

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import kotlin.math.*

private fun random(i: Int) = (i * .7548777f + .281f) % 1f

/** One tongue of flame from [base], leaning with the wind. */
private fun DrawScope.tongue(base: Offset, width: Float, height: Float, sway: Float, colour: Color, alpha: Float) {
    if (height < 1f || alpha <= 0f) return
    val path = Path().apply {
        moveTo(base.x - width / 2, base.y)
        cubicTo(base.x - width * .6f, base.y - height * .4f, base.x + sway * .2f - width * .1f, base.y - height * .55f, base.x + sway, base.y - height)
        cubicTo(base.x + sway * .3f + width * .25f, base.y - height * .55f, base.x + width * .65f, base.y - height * .35f, base.x + width / 2, base.y)
        quadraticBezierTo(base.x, base.y + width * .35f, base.x - width / 2, base.y)
        close()
    }
    drawPath(path, colour, alpha = alpha.coerceAtMost(1f))
}

/**
 * The cover catching fire: its edges char unevenly, flames climb and sparks fly.
 * [heat] goes from 0 (first spark) to 1 (the blaze just before the chorus).
 */
internal fun DrawScope.blaze(centre: Offset, wide: Float, tall: Float, heat: Float, time: Float) {
    if (heat <= 0f) return
    val left = centre.x - wide / 2
    val top = centre.y - tall / 2
    val right = centre.x + wide / 2
    val bottom = centre.y + tall / 2

    // The charred border: a ragged hole that never reaches the middle of the picture.
    val inner = Path().apply {
        for (i in 0 until 48) {
            val side = i / 12
            val t = (i % 12) / 12f
            val bite = wide * heat * (.035f + .13f * random(i * 3 + 1)) + sin(time * 3f + i) * wide * .006f
            val lower = if (side == 2) 1.35f else 1f
            val point = when (side) {
                0 -> Offset(left + wide * t + bite * (1f - 2f * t), top + bite)
                1 -> Offset(right - bite, top + tall * t + bite * (1f - 2f * t))
                2 -> Offset(right - wide * t - bite * (1f - 2f * t), bottom - bite * lower)
                else -> Offset(left + bite, bottom - tall * t - bite * (1f - 2f * t))
            }
            if (i == 0) moveTo(point.x, point.y) else lineTo(point.x, point.y)
        }
        close()
    }
    val burnt = Path().apply {
        fillType = PathFillType.EvenOdd
        addRect(Rect(left, top, right, bottom))
        addPath(inner)
    }
    drawPath(burnt, Color(0xFF0B0503), alpha = .94f)
    clipRect(left, top, right, bottom) {
        drawPath(inner, Color(0xFFCC2200), alpha = heat, style = Stroke(wide * .045f, join = StrokeJoin.Round))
        drawPath(inner, Color(0xFFFF7A1A), alpha = heat, style = Stroke(wide * .018f, join = StrokeJoin.Round))
        drawPath(inner, Color(0xFFFFE08A), alpha = heat * (.6f + .4f * sin(time * 11f)), style = Stroke(wide * .006f, join = StrokeJoin.Round))
    }
    drawRect(Brush.verticalGradient(listOf(Color.Transparent, Color(0x99FF4A00)), centre.y, bottom), Offset(left, centre.y), Size(wide, tall / 2), alpha = heat)

    // Flames: the bottom edge burns highest, then the sides, then small ones along the top.
    val roots = buildList {
        for (i in 0 until 14) add(Offset(left + wide * (i + .5f) / 14f, bottom) to .5f)
        for (i in 0 until 8) {
            add(Offset(left, top + tall * (i + .7f) / 8f) to .28f)
            add(Offset(right, top + tall * (i + .7f) / 8f) to .28f)
        }
        for (i in 0 until 10) add(Offset(left + wide * (i + .5f) / 10f, top) to .3f)
    }
    listOf(Triple(Color(0xFFC11400), 1f, .85f), Triple(Color(0xFFFF6A00), .7f, .9f), Triple(Color(0xFFFFD24A), .4f, .95f)).forEachIndexed { layer, (colour, scale, opacity) ->
        roots.forEachIndexed { i, (base, reach) ->
            // Flames catch one after another.
            val caught = ((heat * 1.7f - random(i) * .7f) * 2f).coerceIn(0f, 1f)
            val flicker = .75f + .25f * sin(time * (9f + 5f * random(i + 7)) + i * 2.1f + layer)
            val height = tall * reach * (.25f + .75f * heat) * (.55f + .45f * random(i + 3)) * flicker * scale * caught
            val sway = sin(time * 4.3f + i * 1.7f) * wide * .045f * scale
            tongue(base, wide * .13f * (.5f + .5f * scale), height, sway, colour, opacity * caught)
        }
    }
    // Sparks are short streaks rising with the heat.
    repeat(60) { i ->
        val p = (random(i + 11) + time * (.45f + .5f * random(i))) % 1f
        val at = Offset(left + wide * random(i * 5 + 2) + sin(time * 3f + i) * wide * .08f, bottom - tall * 1.35f * p)
        drawLine(if (i % 3 == 0) Color(0xFFFFE08A) else Color(0xFFFF6A1A), at, at + Offset(sin(i.toFloat()) * wide * .012f, wide * .035f * (1f - p)),
            wide * .008f, StrokeCap.Round, alpha = heat * (1f - p))
    }
}
