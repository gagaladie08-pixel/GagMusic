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

internal class AngelArt(val horns: ImageBitmap, val feather: ImageBitmap,
                        val darkFeather: ImageBitmap, val halo: ImageBitmap, val crack: ImageBitmap,
                        val storm: ImageBitmap, val umbrella: ImageBitmap)

@Composable
internal fun rememberAngelArt() = AngelArt(
    ImageBitmap.imageResource(R.drawable.angel_horns), ImageBitmap.imageResource(R.drawable.angel_feather_white),
    ImageBitmap.imageResource(R.drawable.angel_feather_black), ImageBitmap.imageResource(R.drawable.angel_halo),
    ImageBitmap.imageResource(R.drawable.angel_crack), ImageBitmap.imageResource(R.drawable.angel_storm),
    ImageBitmap.imageResource(R.drawable.angel_umbrella))

/** Draws [image] centred on [centre] at the given width, keeping its proportions. */
private fun DrawScope.art(image: ImageBitmap, centre: Offset, width: Float, alpha: Float = 1f, filter: ColorFilter? = null) {
    if (alpha <= .01f) return
    val height = width * image.height / image.width
    drawImage(image, dstOffset = IntOffset((centre.x - width / 2).toInt(), (centre.y - height / 2).toInt()),
        dstSize = IntSize(width.toInt(), height.toInt()), alpha = alpha.coerceAtMost(1f), colorFilter = filter)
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
internal fun DrawScope.splitStage(a: AngelArt, opening: Float, section: Float, time: Float, energy: Float,
                                  cover: ImageBitmap?) {
    val w = size.width
    val slide = ((opening - .45f) / .55f).coerceIn(0f, 1f)
    val offset = w / 2 * slide * slide
    if (offset > 0f) stormStage(a, time, energy)
    for (half in 0..1) {
        translate(left = if (half == 0) -offset else offset) {
            clipRect(left = half * w / 2, right = (half + 1) * w / 2) {
                drawRect(Color(0xFF0B0608))
                angelStage(a, false, section, time, energy, cover)
            }
        }
    }
    val grow = (opening / .45f).coerceAtMost(1f)
    art(a.crack, Offset(w / 2, size.height * .5f), w * (.35f + 1.1f * grow), (.4f + .6f * grow) * (1f - slide))
}

internal fun DrawScope.angelStage(a: AngelArt, chorus: Boolean, section: Float, time: Float, energy: Float,
                                  cover: ImageBitmap? = null) {
    val w = size.width
    val h = size.height
    val demon = if (chorus) section else 1f - section
    val red = Color(0xFFFF0044)
    drawRect(Brush.verticalGradient(listOf(Color.Black.copy(alpha = .25f + .25f * demon), Color.Black.copy(alpha = .35f + .25f * demon), Color.Black.copy(alpha = .75f))))
    val heart = Offset(w / 2, h * .4f)
    drawRect(Brush.radialGradient(listOf(lerp(Color(0xFFFFE9C0), red, demon).copy(alpha = .3f + energy * .25f), Color.Transparent), heart, w * .85f))
    if (cover != null) {
        val crop = minOf(cover.width, cover.height)
        val edge = (w * .56f).toInt()
        drawImage(cover, srcOffset = IntOffset((cover.width - crop) / 2, (cover.height - crop) / 2),
            srcSize = IntSize(crop, crop), dstOffset = IntOffset((w.toInt() - edge) / 2, (h * .4f).toInt() - edge / 2),
            dstSize = IntSize(edge, edge))
    }
    art(a.halo, Offset(w / 2, h * .17f + sin(time * 1.5f) * h * .006f), w * .42f, 1f - demon)
    art(a.horns, Offset(w / 2, h * .17f + (1f - demon) * h * .08f), w * .4f, demon)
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
