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

internal class AngelArt(val white: ImageBitmap, val black: ImageBitmap, val horns: ImageBitmap,
                        val feather: ImageBitmap, val darkFeather: ImageBitmap, val halo: ImageBitmap, val crack: ImageBitmap)

@Composable
internal fun rememberAngelArt() = AngelArt(
    ImageBitmap.imageResource(R.drawable.angel_wings_white), ImageBitmap.imageResource(R.drawable.angel_wings_black),
    ImageBitmap.imageResource(R.drawable.angel_horns), ImageBitmap.imageResource(R.drawable.angel_feather_white),
    ImageBitmap.imageResource(R.drawable.angel_feather_black), ImageBitmap.imageResource(R.drawable.angel_halo),
    ImageBitmap.imageResource(R.drawable.angel_crack))

/** Draws [image] centred on [centre] at the given width, keeping its proportions. */
private fun DrawScope.art(image: ImageBitmap, centre: Offset, width: Float, alpha: Float = 1f, filter: ColorFilter? = null) {
    if (alpha <= .01f) return
    val height = width * image.height / image.width
    drawImage(image, dstOffset = IntOffset((centre.x - width / 2).toInt(), (centre.y - height / 2).toInt()),
        dstSize = IntSize(width.toInt(), height.toInt()), alpha = alpha.coerceAtMost(1f), colorFilter = filter)
}

/** The left half of a pair, its root (90 % across, 45 % down) pinned on [root]. */
private fun DrawScope.wing(image: ImageBitmap, root: Offset, length: Float, alpha: Float, filter: ColorFilter? = null) {
    if (alpha <= .01f) return
    val height = length * image.height / (image.width / 2)
    drawImage(image, srcOffset = IntOffset.Zero, srcSize = IntSize(image.width / 2, image.height),
        dstOffset = IntOffset((root.x - length * .9f).toInt(), (root.y - height * .45f).toInt()),
        dstSize = IntSize(length.toInt(), height.toInt()), alpha = alpha.coerceAtMost(1f), colorFilter = filter)
}

internal fun DrawScope.angelStage(a: AngelArt, chorus: Boolean, section: Float, time: Float, energy: Float) {
    val w = size.width
    val h = size.height
    val demon = if (chorus) section else 1f - section
    val red = Color(0xFFFF0044)
    drawRect(Brush.verticalGradient(listOf(Color.Black.copy(alpha = .25f + .25f * demon), Color.Black.copy(alpha = .35f + .25f * demon), Color.Black.copy(alpha = .75f))))
    val heart = Offset(w / 2, h * .4f)
    drawRect(Brush.radialGradient(listOf(lerp(Color(0xFFFFE9C0), red, demon).copy(alpha = .3f + energy * .25f), Color.Transparent), heart, w * .85f))
    // Two tall wings standing on each side of the lyrics, mirrored, each flapping around its root.
    val flap = sin(time * (if (chorus) 3f else 1.4f)) * 3f + energy * (if (chorus) 9f else 3f)
    val root = Offset(w * .2f, h * .65f)
    for (side in 0..1) {
        scale(if (side == 0) 1f else -1f, 1f, Offset(w / 2, h / 2)) {
            rotate(74f + flap, root) {
                wing(a.white, root, h * .56f * (1f + .05f * energy), 1f - demon)
                wing(a.black, root, h * .575f * (1f + .05f * energy), demon * .6f, ColorFilter.tint(red, BlendMode.SrcIn))
                wing(a.black, root, h * .56f * (1f + .05f * energy), demon)
            }
        }
    }
    art(a.halo, Offset(w / 2, h * .3f + sin(time * 1.5f) * h * .006f), w * .46f, 1f - demon)
    art(a.horns, Offset(w / 2, h * .29f + (1f - demon) * h * .08f), w * .42f, demon)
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
