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
                        val feather: ImageBitmap, val darkFeather: ImageBitmap, val halo: ImageBitmap, val crack: ImageBitmap,
                        val storm: ImageBitmap, val umbrella: ImageBitmap)

@Composable
internal fun rememberAngelArt(): AngelArt {
    val white = leftWing(ImageBitmap.imageResource(R.drawable.angel_wings_white))
    val black = leftWing(ImageBitmap.imageResource(R.drawable.angel_wings_black))
    return AngelArt(
    white, black,
    ImageBitmap.imageResource(R.drawable.angel_horns), ImageBitmap.imageResource(R.drawable.angel_feather_white),
    ImageBitmap.imageResource(R.drawable.angel_feather_black), ImageBitmap.imageResource(R.drawable.angel_halo),
    ImageBitmap.imageResource(R.drawable.angel_crack),
    ImageBitmap.imageResource(R.drawable.angel_storm), ImageBitmap.imageResource(R.drawable.angel_umbrella))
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

/** [closed] is 1 while the wings are crossed over the middle and carry the cover, 0 once they are open. */
private fun DrawScope.introWings(a: AngelArt, cover: ImageBitmap?, closed: Float, phase: Float, degrees: Float) {
    val w = size.width
    val side = w * .34f
    val top = (size.height * .44f - side / 2).toInt()
    for (half in 0..1) {
        val direction = if (half == 0) 1f else -1f
        drawIntoCanvas { it.saveLayer(androidx.compose.ui.geometry.Rect(0f, 0f, w, size.height), Paint()) }
        translate(left = direction * w * .24f * closed) {
            scale(direction, 1f, Offset(w / 2, size.height / 2)) {
                wing(if (half == 0) a.white else a.black, phase, degrees * (1f - closed), 1f)
            }
        }
        // Each wing carries its half of the cover; the two halves meet while the wings are crossed.
        if (cover != null && closed > .01f) {
            val crop = minOf(cover.width, cover.height)
            val slide = direction * w * .24f * (closed - 1f)
            val left = w / 2 - (if (half == 0) side / 2 else 0f) + slide
            drawImage(cover,
                srcOffset = IntOffset((cover.width - crop) / 2 + half * crop / 2, (cover.height - crop) / 2),
                srcSize = IntSize(crop / 2, crop),
                dstOffset = IntOffset(left.toInt(), top), dstSize = IntSize((side / 2).toInt() + 1, side.toInt()),
                alpha = closed, blendMode = BlendMode.SrcAtop)
        }
        drawIntoCanvas { it.restore() }
    }
}

/** Chorus, "under the storm": no wings, only the sky, the umbrella, the rain and the lightning. */
internal fun DrawScope.stormStage(a: AngelArt, time: Float, energy: Float) {
    val w = size.width
    val h = size.height
    val zoom = 1.04f + .03f * sin(time * .25f)
    val fit = maxOf(w / a.storm.width, h / a.storm.height) * zoom
    val width = a.storm.width * fit
    val height = a.storm.height * fit
    drawImage(a.storm, dstOffset = IntOffset(((w - width) / 2).toInt(), ((h - height) / 2).toInt()),
        dstSize = IntSize(width.toInt(), height.toInt()))
    // One short double flash every few seconds; none when effects are off (time stays at 0).
    val beat = time % 3.7f
    val flash = if (time == 0f) 0f else when {
        beat < .08f -> .45f
        beat in .16f.. .24f -> .25f
        else -> 0f
    }
    if (flash > 0f) drawRect(Color(0xFFFFD6DC).copy(alpha = flash))
    rain(time, 90, .35f)
    rotate(sin(time * 1.1f) * 3f, Offset(w / 2, h * .42f)) {
        art(a.umbrella, Offset(w / 2, h * .32f + sin(time * 1.7f) * h * .006f - energy * h * .008f), w * .92f)
    }
    drawRect(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = .6f)), startY = h * .45f, endY = h))
    rain(time, 45, .55f)
}

private fun DrawScope.rain(time: Float, drops: Int, alpha: Float) {
    val random = Random(drops)
    repeat(drops) {
        val x = random.nextFloat() * size.width * 1.2f
        val speed = 1.1f + random.nextFloat() * .7f
        val y = ((random.nextFloat() + time * speed) % 1f) * size.height * 1.1f - size.height * .05f
        val length = size.height * (.018f + .02f * random.nextFloat())
        drawLine(Color(0xFFDDE6FF).copy(alpha = alpha), Offset(x - y * .12f, y),
            Offset(x - (y + length) * .12f, y + length), strokeWidth = 2f)
    }
}

/**
 * The two seconds before a chorus ([opening] 0 to 1): the crack grows, then the verse world splits
 * in two halves that slide apart over the storm.
 */
internal fun DrawScope.splitStage(a: AngelArt, opening: Float, section: Float, time: Float, energy: Float) {
    val w = size.width
    val slide = ((opening - .45f) / .55f).coerceIn(0f, 1f)
    val offset = w / 2 * slide * slide
    if (offset > 0f) stormStage(a, time, energy)
    for (half in 0..1) {
        translate(left = if (half == 0) -offset else offset) {
            clipRect(left = half * w / 2, right = (half + 1) * w / 2) {
                angelStage(a, false, section, time, energy)
            }
        }
    }
    val grow = (opening / .45f).coerceAtMost(1f)
    art(a.crack, Offset(w / 2, size.height * .5f), w * (.35f + 1.1f * grow), (.4f + .6f * grow) * (1f - slide))
}

internal fun DrawScope.angelStage(a: AngelArt, chorus: Boolean, section: Float, time: Float, energy: Float,
                                  closed: Float = 0f, cover: ImageBitmap? = null) {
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
    if (closed > 0f) introWings(a, cover, closed, phase, degrees)
    else for (side in 0..1) {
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
