package com.gagmusic.app.ui.components

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.unit.dp
import com.gagmusic.app.ui.theme.*
import kotlin.math.*

/** One silhouette per theme for the player buttons and the seek thumb. */
internal fun controlShape(id: String): Shape = when (id) {
    "cyber" -> CutCornerShape(topStartPercent = 30, bottomEndPercent = 30)
    "villain" -> CutCornerShape(0.dp)
    "venom" -> CutCornerShape(topEndPercent = 50, bottomStartPercent = 50)
    "queen" -> RoundedCornerShape(topStartPercent = 50, topEndPercent = 50, bottomStartPercent = 15, bottomEndPercent = 15)
    "y2k" -> RoundedCornerShape(50, 50, 10, 50)
    "velvet" -> RoundedCornerShape(topStartPercent = 45, bottomEndPercent = 45)
    "cloud" -> RoundedCornerShape(42)
    "chaos" -> CutCornerShape(12)
    "survivor" -> CutCornerShape(50)
    "rainbow" -> CutCornerShape(28)
    "revolution" -> RoundedCornerShape(8)
    "african" -> CutCornerShape(topStartPercent = 50, topEndPercent = 50)
    "angel" -> RoundedCornerShape(50, 50, 30, 30)
    else -> CircleShape
}

@Composable
internal fun Modifier.themedChrome(): Modifier {
    val t = LocalUniverse.current
    val shape = controlShape(t.id)
    return background(t.surface.copy(alpha = .6f), shape)
        .border(1.dp, Brush.linearGradient(listOf(t.primary, t.accent)), shape)
}

/** The slanted, uneven frame of the bottom bar, for themes whose player shape is a plain square. */
private val slantedShape = GenericShape { size, _ ->
    val w = size.width; val h = size.height
    moveTo(0f, h * .10f); lineTo(w * .20f, 0f); lineTo(w * .95f, h * .05f); lineTo(w, h * .85f)
    lineTo(w * .75f, h); lineTo(w * .05f, h * .93f); close()
}

/** A lighter frame for the main buttons of the Artists tab; the player keeps [themedChrome]. */
@Composable
internal fun Modifier.themedFrame(): Modifier {
    val t = LocalUniverse.current
    val shape = if (t.id == "villain") slantedShape else controlShape(t.id)
    return background(t.primary.copy(alpha = .14f), shape).border(1.dp, t.text.copy(alpha = .45f), shape)
}

@Composable
internal fun ThemedThumb() {
    val t = LocalUniverse.current
    Box(Modifier.size(20.dp).background(t.accent, controlShape(t.id)).border(2.dp, t.text, controlShape(t.id)))
}

/** Seek line: waves, steps or a straight stroke, always with a visible unplayed part. */
@Composable
internal fun ThemedTrack(fraction: Float) {
    val t = LocalUniverse.current
    Canvas(Modifier.fillMaxWidth().height(14.dp)) {
        fun y(x: Float): Float {
            val u = x / 9.dp.toPx()
            val wave = when (t.id) {
                "disco", "cloud", "y2k", "velvet", "angel" -> sin(u)
                "venom", "villain", "african" -> abs(u % 2f - 1f) * 2f - 1f
                "cyber", "chaos" -> if (u.toInt() % 3 == 0) .7f else -.2f
                else -> 0f
            }
            return center.y + wave * 3.dp.toPx()
        }
        fun line(end: Float, brush: Brush) {
            val path = Path().apply {
                moveTo(0f, y(0f))
                var x = 0f
                while (x < end) { x = min(end, x + 2.dp.toPx()); lineTo(x, y(x)) }
            }
            drawPath(path, brush, style = androidx.compose.ui.graphics.drawscope.Stroke(t.curveWidth.coerceAtLeast(3f).dp.toPx()))
        }
        line(size.width, SolidColor(t.text.copy(alpha = .35f)))
        line(size.width * fraction.coerceIn(0f, 1f), Brush.horizontalGradient(listOf(t.primary, t.accent)))
    }
}
