package com.gagmusic.app.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import com.gagmusic.app.R
import kotlin.math.*

internal class VelvetArt(val curtain: ImageBitmap, val frame: ImageBitmap, val fan: ImageBitmap, val lamp: ImageBitmap)

@Composable
internal fun rememberVelvetArt() = VelvetArt(
    ImageBitmap.imageResource(R.drawable.velvet_curtain), ImageBitmap.imageResource(R.drawable.velvet_frame),
    ImageBitmap.imageResource(R.drawable.velvet_fan), ImageBitmap.imageResource(R.drawable.velvet_lamp))

private fun DrawScope.image(image: ImageBitmap, x: Float, y: Float, width: Float, height: Float, alpha: Float = 1f) {
    if (alpha <= .01f) return
    drawImage(image, dstOffset = IntOffset(x.toInt(), y.toInt()), dstSize = IntSize(width.toInt(), height.toInt()),
        alpha = alpha.coerceAtMost(1f))
}

internal fun DrawScope.velvetStage(a: VelvetArt, chorus: Boolean, section: Float, time: Float, energy: Float) {
    val w = size.width
    val h = size.height
    val gold = Color(0xFFFFD27A)
    val opened = 1f - (1f - section).pow(3)
    drawRect(Brush.verticalGradient(listOf(Color(0x99100008), Color(0xB3200010), Color(0xE6100008))))
    // Curtains: closed at each change of section, then drawn back to the sides.
    val rest = if (chorus) .17f else .3f
    val curtain = w * (.95f + (rest - .95f) * opened)
    for (side in 0..1) scale(if (side == 0) 1f else -1f, 1f, Offset(w / 2, h / 2)) {
        image(a.curtain, sin(time * .9f) * w * .008f, 0f, curtain, h)
    }
    if (!chorus) {
        // Two follow-spots crossing over the lyrics.
        val lampHeight = h * .19f
        val lampWidth = lampHeight * a.lamp.width / a.lamp.height
        for (side in 0..1) scale(if (side == 0) 1f else -1f, 1f, Offset(w / 2, h / 2)) {
            val centre = Offset(w * .14f, h * .86f)
            val lens = centre + Offset(lampWidth * .25f, -lampHeight * .12f)
            val target = Offset(w * (.55f + .25f * sin(time * .9f + side * 2f)), h * .42f)
            val beam = Path().apply {
                moveTo(lens.x, lens.y); lineTo(target.x - w * .2f, target.y); lineTo(target.x + w * .2f, target.y); close()
            }
            drawPath(beam, Brush.linearGradient(listOf(gold.copy(alpha = .5f + energy * .2f), Color.Transparent), lens, target),
                blendMode = BlendMode.Screen)
            rotate(-45f + sin(time * .9f + side * 2f) * 8f, centre) {
                image(a.lamp, centre.x - lampWidth / 2, centre.y - lampHeight / 2, lampWidth, lampHeight)
            }
        }
        return
    }
    // The marquee drops in from above, its bulbs chasing.
    val left = w * .04f
    val top = h * .18f - (1f - opened) * h
    val width = w * .92f
    val height = h * .61f
    drawRect(Color(0xB31A0010), Offset(left + width * .09f, top + height * .06f),
        androidx.compose.ui.geometry.Size(width * .82f, height * .88f))
    image(a.frame, left, top, width, height)
    // Bulb positions as fractions of the frame picture.
    val bulbs = List(10) { Offset(.128f + it * .0827f, .027f) } + List(17) { Offset(.947f, .103f + it * .0498f) } +
        List(10) { Offset(.872f - it * .0827f, .971f) } + List(17) { Offset(.052f, .9f - it * .0498f) }
    val step = (time * 9f).toInt()
    bulbs.forEachIndexed { i, b ->
        if ((i + step) % 3 == 0) {
            val p = Offset(left + b.x * width, top + b.y * height)
            drawCircle(Brush.radialGradient(listOf(Color.White.copy(alpha = .9f), gold.copy(alpha = .35f), Color.Transparent),
                p, width * .05f), width * .05f, p, blendMode = BlendMode.Screen)
        }
    }
    // The feather fan opens at the foot of the stage and breathes with the music.
    val fanWidth = w * (1.04f + energy * .08f)
    val fanHeight = fanWidth * a.fan.height / a.fan.width
    val foot = Offset(w / 2, h * .99f)
    rotate(sin(time * 2f) * 2.5f, foot) {
        scale(.15f + .85f * opened, .6f + .4f * opened, foot) {
            image(a.fan, foot.x - fanWidth / 2, foot.y - fanHeight, fanWidth, fanHeight)
        }
    }
}
