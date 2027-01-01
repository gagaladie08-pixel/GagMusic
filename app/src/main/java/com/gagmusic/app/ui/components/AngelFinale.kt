package com.gagmusic.app.ui.components

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import kotlin.math.*
import kotlin.random.Random

/** Maps points measured on a 1449 x 2576 picture to a screen it covers. */
private class AngelFrame(width: Float, height: Float) {
    val unit = maxOf(width / 1449f, height / 2576f)
    val left = (width - 1449f * unit) / 2
    val top = (height - 2576f * unit) / 2
    fun at(x: Float, y: Float) = Offset(left + x * unit, top + y * unit)
}

private fun DrawScope.picture(image: ImageBitmap, f: AngelFrame, alpha: Float) {
    drawImage(image, dstOffset = IntOffset(f.left.toInt(), f.top.toInt()),
        dstSize = IntSize((1449f * f.unit).toInt(), (2576f * f.unit).toInt()), alpha = alpha)
}

/** The arched window cut into triangles. [light] lights them one by one, [burst] throws them out. */
private fun DrawScope.window(f: AngelFrame, cover: ImageBitmap?, light: Float, burst: Float) {
    val area = Rect(f.at(277f, 332f), f.at(1173f, 884f))
    val arch = Path().apply {
        val a = f.at(277f, 884f); val b = f.at(727f, 332f); val c = f.at(1173f, 884f)
        val l1 = f.at(290f, 640f); val l2 = f.at(480f, 450f); val r1 = f.at(970f, 450f); val r2 = f.at(1160f, 640f)
        moveTo(a.x, a.y); cubicTo(l1.x, l1.y, l2.x, l2.y, b.x, b.y); cubicTo(r1.x, r1.y, r2.x, r2.y, c.x, c.y); close()
    }
    val random = Random(11)
    val points = Array(5) { row -> Array(7) { col ->
        val jx = if (col in 1..5) random.nextFloat() - .5f else 0f
        val jy = if (row in 1..3) random.nextFloat() - .5f else 0f
        Offset(area.left + (col + jx * .8f) * area.width / 6, area.top + (row + jy * .8f) * area.height / 4)
    } }
    for (row in 0 until 4) for (col in 0 until 6) for (half in 0..1) {
        val p = if (half == 0) listOf(points[row][col], points[row][col + 1], points[row + 1][col])
            else listOf(points[row][col + 1], points[row + 1][col + 1], points[row + 1][col])
        val rank = random.nextFloat()
        val lit = ((light - rank * .85f) * 7f).coerceIn(0f, 1f)
        val middle = (p[0] + p[1] + p[2]) / 3f
        val away = (middle - area.center) * ((1.5f + 2f * rank) * burst)
        val fall = size.height * .5f * burst * burst
        val shard = Path().apply { moveTo(p[0].x, p[0].y); lineTo(p[1].x, p[1].y); lineTo(p[2].x, p[2].y); close() }
        val alpha = lit * (1f - ((burst - .6f) / .4f).coerceIn(0f, 1f))
        if (alpha <= 0f) continue
        translate(away.x, away.y + fall) {
            rotate((rank - .5f) * 500f * burst, middle) {
                scale(1f + 1.5f * rank * burst, middle) {
                    clipPath(shard) {
                        if (burst > 0f) { if (cover != null) cropped(cover, area, alpha) }
                        else clipPath(arch) { if (cover != null) cropped(cover, area, alpha) }
                    }
                    drawPath(shard, Color(0xFF0E0A09).copy(alpha = alpha), style = Stroke(3f))
                }
            }
        }
    }
}

/** Intro: the window lights up, then the view pulls back onto the closed doors. */
internal fun DrawScope.introStage(a: AngelArt, p: Float, cover: ImageBitmap?) {
    val f = AngelFrame(size.width, size.height)
    val back = ((p - .55f) / .4f).coerceIn(0f, 1f).let { it * it * (3f - 2f * it) }
    drawRect(Color.Black)
    scale(1.55f - .55f * back, f.at(724f, 620f)) {
        picture(a.doors, f, back)
        window(f, cover, p / .5f, 0f)
    }
}

/** Outro: the cracks glow, lightning strikes, the window bursts and one feather falls. */
internal fun DrawScope.outroStage(a: AngelArt, p: Float, time: Float, cover: ImageBitmap?) {
    val f = AngelFrame(size.width, size.height)
    val burst = ((p - .25f) / .55f).coerceIn(0f, 1f)
    val eased = 1f - (1f - burst).pow(3)
    drawRect(Color.Black)
    val shake = if (time != 0f && p < .25f) sin(time * 70f) * p * 40f else 0f
    translate(left = shake) {
        picture(a.doors, f, .55f * (1f - burst))
        window(f, cover, 1f, eased)
        if (burst == 0f) art(a.crack, f.at(727f, 620f), 900f * f.unit * (.3f + p * 3f), (p * 4f).coerceAtMost(1f))
    }
    // No bolt or flash when effects are off.
    if (time != 0f && p in .2f.. .25f) drawLine(Color.White, Offset(size.width * .65f, 0f), f.at(727f, 620f), strokeWidth = 12f)
    if (time != 0f && p in .25f.. .32f) drawRect(Color(0xFFFFF0E8).copy(alpha = (.32f - p) / .07f))
    val drift = ((p - .6f) / .4f).coerceIn(0f, 1f)
    if (drift > 0f) {
        val spot = Offset(size.width * (.5f + .15f * sin(drift * 6f)), size.height * (.25f + .5f * drift))
        rotate(30f * sin(drift * 6f), spot) {
            art(a.feather, spot, size.width * .3f, minOf(1f, drift * 4f, (1f - drift) * 4f))
        }
    }
}

/** Bridge: the vault gives way, the cover appears as a fresco and rain falls inside. */
internal fun DrawScope.vaultStage(a: AngelArt, p: Float, time: Float, cover: ImageBitmap?) {
    val f = AngelFrame(size.width, size.height)
    drawRect(Color.Black)
    picture(a.vault, f, 1f)
    if (cover != null) {
        val radius = 212f * f.unit
        val middle = f.at(724f, 1300f)
        val medal = Path().apply { addOval(Rect(middle, radius)) }
        val hole = Path().apply {
            val start = f.at(755f, 1060f)
            moveTo(start.x, start.y)
            listOf(810f to 990f, 960f to 1060f, 945f to 1110f, 830f to 1185f, 775f to 1100f).forEach { (x, y) ->
                val q = f.at(x, y); lineTo(q.x, q.y)
            }
            close()
        }
        clipPath(hole, ClipOp.Difference) {
            clipPath(medal) { cropped(cover, Rect(middle, radius), (p * 2f).coerceIn(0f, .85f)) }
        }
        listOf(808f to 1150f, 760f to 1225f, 720f to 1300f, 660f to 1390f, 605f to 1450f, 590f to 1520f)
            .zipWithNext { s, e -> drawLine(Color(0xDD120A08), f.at(s.first, s.second), f.at(e.first, e.second), strokeWidth = 7f * f.unit) }
    }
    drawRect(Color(0xFF8B0020).copy(alpha = ((p - .5f) / .5f).coerceIn(0f, .35f)), blendMode = BlendMode.Multiply)
    val random = Random(9)
    repeat(150) {
        val spread = random.nextFloat()
        val fall = (random.nextFloat() + time * (.6f + .5f * random.nextFloat())) % 1f
        val start = f.at(815f + 200f * spread - 420f * fall * (spread - .3f), 880f + 1700f * fall)
        drawLine(Color(0xFFEBD7E1).copy(alpha = .3f + .5f * fall), start, start + Offset(0f, (14f + 50f * fall) * f.unit), strokeWidth = 2f + 2f * fall)
    }
}

/** Embers of the last chorus. */
internal fun DrawScope.embers(time: Float) {
    val random = Random(8)
    repeat(70) {
        val x = random.nextFloat() * size.width + sin(time * 2f + it) * 18f
        val y = (random.nextFloat() - time * (.05f + .1f * random.nextFloat())).mod(1f) * size.height
        drawCircle(Color(0xFFFF8A1E), 2f + 5f * random.nextFloat(), Offset(x, y))
    }
}
