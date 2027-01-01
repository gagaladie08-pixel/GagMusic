package com.gagmusic.app.ui.components

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import kotlin.math.*

private fun random(i: Int) = (i * .7548777f + .281f) % 1f

/** A soft ball of light or smoke of radius one: moved and stretched to build the fire. */
private fun puff(colour: Color) = Brush.radialGradient(
    0f to colour, .45f to colour.copy(alpha = colour.alpha * .55f), 1f to Color.Transparent,
    center = Offset.Zero, radius = 1f,
)

private val Core = puff(Color(0xFFFFE9A8))
private val Flame = puff(Color(0xFFFF7A10))
private val Deep = puff(Color(0xFFC81E00))
private val Smoke = puff(Color(0xFF17110F))

private fun DrawScope.ball(brush: Brush, at: Offset, radius: Float, stretch: Float, alpha: Float, blend: BlendMode = BlendMode.Plus) {
    if (radius < 1f || alpha <= 0f) return
    withTransform({ translate(at.x, at.y); scale(radius, radius * stretch, Offset.Zero) }) {
        drawCircle(brush, 1f, Offset.Zero, alpha.coerceAtMost(1f), blendMode = blend)
    }
}

/**
 * The cover catching fire: its edges char unevenly, flames climb, smoke and sparks fly.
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
    clipRect(left, top, right, bottom) {
        // Scorched paper: brown fading into the picture, then black.
        listOf(.17f to .16f, .11f to .28f, .06f to .5f).forEach { (width, alpha) ->
            drawPath(inner, Color(0xFF3A1A06), alpha = alpha, style = Stroke(wide * width, join = StrokeJoin.Round))
        }
        drawPath(burnt, Color(0xFF0B0503), alpha = .96f)
        drawPath(inner, Color(0xFFB32400), alpha = heat * .9f, style = Stroke(wide * .014f, join = StrokeJoin.Round))
    }
    // Embers glowing here and there along the burnt edge.
    val edge = PathMeasure().apply { setPath(inner, false) }
    repeat(36) { i ->
        val at = edge.getPosition(edge.length * random(i + 5))
        val glow = .5f + .5f * sin(time * (3f + 6f * random(i)) + i)
        if (at.isSpecified) ball(Flame, at, wide * (.012f + .022f * random(i + 2)), 1f, heat * glow)
    }

    // Flames: many soft puffs rising and thinning, their light adding up.
    val roots = buildList {
        for (i in 0 until 12) add(Offset(left + wide * (i + .5f) / 12f, bottom) to .55f)
        for (i in 0 until 6) {
            add(Offset(left, top + tall * (i + .7f) / 6f) to .3f)
            add(Offset(right, top + tall * (i + .7f) / 6f) to .3f)
        }
        for (i in 0 until 8) add(Offset(left + wide * (i + .5f) / 8f, top) to .34f)
    }
    roots.forEachIndexed { i, (base, reach) ->
        // Flames catch one after another.
        val caught = ((heat * 1.7f - random(i) * .7f) * 2f).coerceIn(0f, 1f)
        if (caught <= 0f) return@forEachIndexed
        val height = tall * reach * (.3f + .7f * heat) * (.6f + .4f * random(i + 3))
        for (k in 0 until 6) {
            val p = (time * (1.1f + .7f * random(i + 7)) + k / 6f + random(i * 7 + k)) % 1f
            val wind = sin(time * 4.3f + i * 1.7f + p * 5f) * wide * .05f * p
            val at = Offset(base.x + wind, base.y - height * p)
            val radius = wide * .085f * (1f - .65f * p)
            val fade = caught * (1f - p) * min(1f, p * 5f + .3f)
            ball(Deep, at, radius * 1.25f, 1.7f, fade * .75f)
            ball(Flame, at, radius * .8f, 1.9f, fade * .8f)
            if (p < .35f) ball(Core, at, radius * .45f, 1.6f, fade * .8f)
        }
    }
    // Dark smoke above the fire.
    repeat(16) { i ->
        val p = (random(i + 21) + time * (.16f + .14f * random(i))) % 1f
        val at = Offset(left + wide * random(i * 3 + 4) + sin(time + i) * wide * .12f * p, top + tall * .2f - tall * .9f * p)
        ball(Smoke, at, wide * (.08f + .2f * p), 1f, heat * .55f * sin(p * PI.toFloat()), BlendMode.SrcOver)
    }
    // Sparks are short streaks rising with the heat.
    repeat(60) { i ->
        val p = (random(i + 11) + time * (.45f + .5f * random(i))) % 1f
        val at = Offset(left + wide * random(i * 5 + 2) + sin(time * 3f + i) * wide * .08f, bottom - tall * 1.35f * p)
        drawLine(if (i % 3 == 0) Color(0xFFFFE08A) else Color(0xFFFF6A1A), at, at + Offset(sin(i.toFloat()) * wide * .012f, wide * .035f * (1f - p)),
            wide * .008f, StrokeCap.Round, alpha = heat * (1f - p))
    }
}

/** Fire filling the screen then drawing back downwards: it uncovers the chorus. [progress] goes from 0 to 1. */
internal fun DrawScope.fireWipe(progress: Float, time: Float) {
    if (progress >= 1f) return
    val w = size.width
    val line = size.height * (-.1f + 1.25f * progress)
    val fade = ((1f - progress) * 4f).coerceAtMost(1f)
    if (line < size.height) drawRect(
        Brush.verticalGradient(listOf(Color(0xFFFF7A10), Color(0xFF7A1200), Color(0xFF0B0503)), line, size.height + w * .3f),
        Offset(0f, line.coerceAtLeast(0f)), Size(w, size.height - line.coerceAtLeast(0f)), alpha = fade)
    repeat(70) { i ->
        val p = (time * (1.1f + random(i)) + random(i + 9)) % 1f
        val at = Offset(w * random(i * 3 + 2) + sin(time * 4f + i) * w * .03f * p, line + w * .08f - w * .42f * p)
        val radius = w * .1f * (1f - .6f * p)
        ball(Deep, at, radius * 1.3f, 1.7f, fade * (1f - p))
        ball(Flame, at, radius * .85f, 1.9f, fade * (1f - p))
        if (p < .3f) ball(Core, at, radius * .5f, 1.6f, fade * .8f)
    }
}
