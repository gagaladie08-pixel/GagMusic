package com.gagmusic.app.ui.components

import android.graphics.*
import kotlin.math.*

internal enum class SolaraPassage { FADE, SHADOWS, GLARE, WAVE, VAPOUR, ECLIPSE, DIAMOND, FOOTPRINTS, SUNSET, THREAD }

internal fun solaraPassage(from: SolaraKind, to: SolaraKind) = when {
    from == SolaraKind.PRE2 && to == SolaraKind.CHORUS2 -> SolaraPassage.THREAD
    to == SolaraKind.VERSE1 && from == SolaraKind.INTRO -> SolaraPassage.SHADOWS
    to == SolaraKind.CHORUS1 -> SolaraPassage.GLARE
    from == SolaraKind.CHORUS1 -> SolaraPassage.WAVE
    to == SolaraKind.PRE2 -> SolaraPassage.VAPOUR
    to == SolaraKind.BRIDGE -> SolaraPassage.ECLIPSE
    from == SolaraKind.BRIDGE -> SolaraPassage.DIAMOND
    to == SolaraKind.CHORUS3 -> SolaraPassage.FOOTPRINTS
    to == SolaraKind.OUTRO -> SolaraPassage.SUNSET
    else -> SolaraPassage.FADE
}

/** Draws the new scene over the frozen end of the previous one; [t] goes from 0 to 1. */
internal fun solaraCross(canvas: Canvas, passage: SolaraPassage, t: Float, sun: PointF, wave: Bitmap,
                         old: () -> Unit, new: () -> Unit) {
    val w = canvas.width.toFloat()
    val h = canvas.height.toFloat()
    val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    fun fade(alpha: Float, draw: () -> Unit) {
        val layer = canvas.saveLayerAlpha(0f, 0f, w, h, (alpha.coerceIn(0f, 1f) * 255).toInt())
        draw()
        canvas.restoreToCount(layer)
    }
    fun within(path: Path, draw: () -> Unit) {
        canvas.save(); canvas.clipPath(path); draw(); canvas.restore()
    }
    when (passage) {
        SolaraPassage.WAVE -> {
            val tall = wave.height * w / wave.width
            val front = -tall / 2 + t * (h + tall)
            old()
            canvas.save(); canvas.clipRect(0f, 0f, w, front); new(); canvas.restore()
            canvas.drawBitmap(wave, null, RectF(0f, front - tall / 2, w, front + tall / 2), paint)
        }
        SolaraPassage.ECLIPSE -> {
            val radius = t * t * hypot(w, h)
            old()
            within(Path().apply { addCircle(sun.x, sun.y, radius, Path.Direction.CW) }, new)
            paint.style = Paint.Style.STROKE; paint.strokeWidth = w * .05f; paint.color = Color.BLACK
            canvas.drawCircle(sun.x, sun.y, radius, paint)
        }
        SolaraPassage.FOOTPRINTS -> {
            val steps = Path()
            repeat(7) { i ->
                val grown = ((t * 1.6f - i * .1f) / .6f).coerceIn(0f, 1f)
                val x = w * (if (i % 2 == 0) .36f else .64f)
                steps.addOval(RectF(x, h * (.92f - i * .14f), x, h * (.92f - i * .14f)).apply {
                    inset(-w * .9f * grown * grown - w * .06f * min(1f, grown * 4f), -w * 1.1f * grown * grown - w * .1f * min(1f, grown * 4f))
                }, Path.Direction.CW)
            }
            old()
            within(steps, new)
        }
        else -> {
            old()
            fade(t, new)
            overlay(canvas, paint, passage, t, sun)
        }
    }
}

private fun overlay(canvas: Canvas, paint: Paint, passage: SolaraPassage, t: Float, sun: PointF) {
    val w = canvas.width.toFloat()
    val h = canvas.height.toFloat()
    val peak = sin(t * PI.toFloat())
    fun glow(x: Float, y: Float, radius: Float, color: Int, alpha: Float) {
        if (radius <= 0f) return
        paint.shader = RadialGradient(x, y, radius, color, color and 0x00FFFFFF, Shader.TileMode.CLAMP)
        paint.alpha = (alpha.coerceIn(0f, 1f) * 255).toInt()
        canvas.drawCircle(x, y, radius, paint)
        paint.shader = null
    }
    when (passage) {
        SolaraPassage.GLARE -> glow(sun.x, sun.y, hypot(w, h) * peak, Color.WHITE, peak)
        SolaraPassage.SHADOWS -> repeat(9) { i ->
            val angle = i * 2.4f
            val far = (1f - t) * w
            glow(w / 2 + cos(angle) * far, h / 2 + sin(angle) * far * 1.5f, w * .35f, 0xFF3A1800.toInt(), peak)
        }
        SolaraPassage.VAPOUR -> repeat(14) { i ->
            glow(w * ((i * .37f) % 1f), h * (1.1f - t * (.6f + (i % 5) * .15f)), w * .3f, Color.WHITE, peak * .7f)
        }
        SolaraPassage.DIAMOND -> {
            paint.style = Paint.Style.STROKE; paint.strokeWidth = w * .012f; paint.color = 0xFFFFF4D0.toInt()
            paint.alpha = (peak * 255).toInt()
            canvas.drawCircle(sun.x, sun.y, w * .24f, paint)
            paint.style = Paint.Style.FILL
            glow(sun.x + w * .17f, sun.y - w * .17f, w * .9f * peak, Color.WHITE, peak)
        }
        SolaraPassage.SUNSET -> glow(w / 2, h * .56f, w * peak, 0xFFFF7A20.toInt(), peak)
        SolaraPassage.THREAD -> thread(canvas, paint, t, sun)
        else -> Unit
    }
}

/** The gold thread of the pre-chorus runs on from the sun to the water, where the first foam line is born. */
private fun thread(canvas: Canvas, paint: Paint, t: Float, sun: PointF) {
    val w = canvas.width.toFloat()
    val h = canvas.height.toFloat()
    val whole = Path().apply { moveTo(sun.x, sun.y); cubicTo(sun.x + w * .45f, h * .45f, -w * .1f, h * .58f, w * .5f, h * .72f) }
    val measure = PathMeasure(whole, false)
    val drawn = Path()
    measure.getSegment(0f, measure.length * min(1f, t * 1.4f), drawn, true)
    paint.style = Paint.Style.STROKE
    paint.strokeWidth = w * .008f
    paint.color = 0xFFFFD45A.toInt()
    paint.alpha = ((1f - t * t * t) * 255).toInt()
    paint.setShadowLayer(w * .025f, 0f, 0f, 0xFFFFA020.toInt())
    canvas.drawPath(drawn, paint)
    paint.clearShadowLayer()
}
