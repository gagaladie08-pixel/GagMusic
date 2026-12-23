package com.gagmusic.app.ui.components

import androidx.compose.runtime.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import com.gagmusic.app.R
import kotlin.math.*
import kotlin.random.Random

internal class AngelArt(val white: android.graphics.Bitmap, val black: android.graphics.Bitmap, val horns: ImageBitmap,
                        val feather: ImageBitmap, val darkFeather: ImageBitmap, val halo: ImageBitmap, val crack: ImageBitmap)

@Composable
internal fun rememberAngelArt(): AngelArt {
    val white = leftWing(ImageBitmap.imageResource(R.drawable.angel_wings_white))
    val black = leftWing(ImageBitmap.imageResource(R.drawable.angel_wings_black))
    return AngelArt(
    white, black,
    ImageBitmap.imageResource(R.drawable.angel_horns), ImageBitmap.imageResource(R.drawable.angel_feather_white),
    ImageBitmap.imageResource(R.drawable.angel_feather_black), ImageBitmap.imageResource(R.drawable.angel_halo),
    ImageBitmap.imageResource(R.drawable.angel_crack))
}

/** The pair is symmetrical: the left half is cut once, and mirrored for the right side. */
@Composable
private fun leftWing(pair: ImageBitmap) = remember(pair) {
    android.graphics.Bitmap.createBitmap(pair.asAndroidBitmap(), 0, 0, pair.width / 2, pair.height)
}

/** Draws [image] centred on [centre] at the given width, keeping its proportions. */
private fun DrawScope.art(image: ImageBitmap, centre: Offset, width: Float, alpha: Float = 1f, filter: ColorFilter? = null) {
    if (alpha <= .01f) return
    val height = width * image.height / image.width
    drawImage(image, dstOffset = IntOffset((centre.x - width / 2).toInt(), (centre.y - height / 2).toInt()),
        dstSize = IntSize(width.toInt(), height.toInt()), alpha = alpha.coerceAtMost(1f), colorFilter = filter)
}

private const val COLUMNS = 8
private const val ROWS = 18

/** 0 folded, 1 spread: a slow opening, then a quicker stroke back. */
private fun spread(phase: Float): Float {
    val p = phase - floor(phase)
    val x = if (p < .64f) p / .64f else 1f - (p - .64f) / .36f
    return x * x * (3f - 2f * x)
}

/**
 * Bends the wing on a mesh hinged at its shoulder. The further a point is from the hinge, the later
 * it follows, so the tips trail behind like real feathers. Folding also narrows the wing (depth).
 */
private fun DrawScope.wing(image: android.graphics.Bitmap, phase: Float, degrees: Float, alpha: Float) {
    if (alpha <= .01f) return
    val height = size.height * .6f
    val width = height * .4964f
    val left = -size.width * .16f
    val top = size.height * .25f
    val rootX = left + width * .84f
    val rootY = top + height * .22f
    val points = FloatArray((COLUMNS + 1) * (ROWS + 1) * 2)
    var n = 0
    for (row in 0..ROWS) for (column in 0..COLUMNS) {
        val dx = left + width * column / COLUMNS - rootX
        val dy = top + height * row / ROWS - rootY
        val far = (hypot(dx, dy) / height).coerceAtMost(1f)
        val open = spread(phase - far * .17f)
        val angle = (open - .4f) * degrees * (.35f + .65f * far) * (PI.toFloat() / 180f)
        val x = dx * (1f - (1f - open) * .24f)
        points[n++] = rootX + x * cos(angle) - dy * sin(angle)
        points[n++] = rootY + x * sin(angle) + dy * cos(angle)
    }
    val paint = android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG or android.graphics.Paint.ANTI_ALIAS_FLAG)
    paint.alpha = (alpha.coerceIn(0f, 1f) * 255).toInt()
    drawIntoCanvas { it.nativeCanvas.drawBitmapMesh(image, COLUMNS, ROWS, points, 0, null, 0, paint) }
}

internal fun DrawScope.angelStage(a: AngelArt, chorus: Boolean, section: Float, time: Float, energy: Float) {
    val w = size.width
    val h = size.height
    val demon = if (chorus) section else 1f - section
    val red = Color(0xFFFF0044)
    drawRect(Brush.verticalGradient(listOf(Color.Black.copy(alpha = .25f + .25f * demon), Color.Black.copy(alpha = .35f + .25f * demon), Color.Black.copy(alpha = .75f))))
    val heart = Offset(w / 2, h * .4f)
    drawRect(Brush.radialGradient(listOf(lerp(Color(0xFFFFE9C0), red, demon).copy(alpha = .3f + energy * .25f), Color.Transparent), heart, w * .85f))
    // Calm beats in the verses, fast and wide ones in the chorus.
    val phase = time / if (chorus) 1.5f else 3.2f
    val degrees = (if (chorus) 20f else 12f) + energy * 5f
    for (side in 0..1) {
        scale(if (side == 0) 1f else -1f, 1f, Offset(w / 2, h / 2)) {
            wing(a.white, phase, degrees, 1f - demon)
            wing(a.black, phase, degrees, demon)
        }
    }
    art(a.halo, Offset(w / 2, h * .2f + sin(time * 1.5f) * h * .006f), w * .42f, 1f - demon)
    art(a.horns, Offset(w / 2, h * .2f + (1f - demon) * h * .08f), w * .4f, demon)
    val random = Random(5)
    repeat(11) {
        val depth = random.nextFloat()
        val width = w * (.07f + .17f * depth)
        val y = ((random.nextFloat() + time * (.03f + .05f * depth)) % 1f) * (h * 1.2f) - h * .1f
        val x = random.nextFloat() * w + sin(time * .8f + it) * w * .08f
        rotate(sin(time + it) * 50f + it * 33f, Offset(x, y)) {
            if (chorus) {
                art(a.darkFeather, Offset(x, y), width * 1.08f, .7f, ColorFilter.tint(red, BlendMode.SrcIn))
                art(a.darkFeather, Offset(x, y), width, .5f + .5f * depth)
            } else art(a.feather, Offset(x, y), width, .35f + .65f * depth)
        }
    }
    // The glass breaks where the lyrics are when the world flips.
    if (section < 1f) {
        drawRect((if (chorus) red else Color.White).copy(alpha = (1f - section * 3f).coerceAtLeast(0f) * .6f))
        art(a.crack, Offset(w / 2, h * .62f), w * (1f + section * .6f), 1f - section * section)
    }
}
