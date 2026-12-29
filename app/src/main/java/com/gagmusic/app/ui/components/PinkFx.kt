package com.gagmusic.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.gagmusic.app.R
import java.text.Normalizer
import kotlin.math.*
import kotlin.random.Random

internal val PinkBubble = FontFamily(Font(R.font.rubikbubbles))
internal val PinkPixel = FontFamily(Font(R.font.pixelifysans))
internal val PinkPen = FontFamily(Font(R.font.pacifico))

/** Index of the phone key (0 to 11, row by row) that types [char]. */
internal fun pinkKey(char: Char): Int {
    val plain = Normalizer.normalize(char.toString(), Normalizer.Form.NFD).first().lowercaseChar()
    val group = listOf("abc", "def", "ghi", "jkl", "mno", "pqrs", "tuv", "wxyz").indexOfFirst { plain in it }
    return if (group < 0) 10 else group + 1
}

/** T9 typing: the new letter hesitates on its key; on a dying battery letters jumble. */
internal fun pinkTyped(text: String, typed: Int, draft: Boolean, time: Float): String {
    val shown = text.take(typed).toCharArray()
    if (time > 0f && draft) {
        val random = Random((time * 8).toInt())
        shown.indices.forEach { if (shown[it].isLetter() && random.nextFloat() < .08f) shown[it] = "#%*?@&".random(random) }
    } else if (typed in 1 until text.length && (time * 14).toInt() % 2 == 0) {
        val last = shown.last()
        val first = listOf("abc", "def", "ghi", "jkl", "mno", "pqrs", "tuv", "wxyz").firstOrNull { last.lowercaseChar() in it }?.first()
        if (first != null) shown[shown.lastIndex] = if (last.isUpperCase()) first.uppercaseChar() else first
    }
    return String(shown)
}

/** The line written by hand with a glitter gel pen, up to [typed] characters. */
@Composable
internal fun PinkHandwriting(text: String, typed: Int, modifier: Modifier = Modifier) {
    var layout by remember(text) { mutableStateOf<TextLayoutResult?>(null) }
    val size = if (text.length <= 40) 24 else 19
    Text(text, fontFamily = PinkPen, fontSize = size.sp, lineHeight = (size * 1.6f).sp, color = Color.White,
        textAlign = TextAlign.Center, onTextLayout = { layout = it },
        modifier = modifier.padding(horizontal = 24.dp).background(PinkHot, RoundedCornerShape(22.dp))
            .padding(horizontal = 18.dp, vertical = 8.dp)
            .drawWithContent {
                val result = layout ?: return@drawWithContent
                if (typed >= text.length) {
                    drawContent()
                } else if (typed > 0) {
                    val row = result.getLineForOffset(typed)
                    val x = result.getHorizontalPosition(typed, true)
                    val path = Path()
                    if (row > 0) path.addRect(Rect(0f, 0f, this.size.width, result.getLineTop(row)))
                    path.addRect(Rect(0f, result.getLineTop(row), x, result.getLineBottom(row)))
                    clipPath(path) { this@drawWithContent.drawContent() }
                    pinkSpark(Offset(x, (result.getLineTop(row) + result.getLineBottom(row)) / 2), 10.dp.toPx(), Color(0xFFFFF2A8))
                }
            })
}

/** Pre-chorus: every word bounces with the token. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun PinkBounceWords(text: String, time: Float, modifier: Modifier = Modifier) {
    FlowRow(modifier.fillMaxWidth().padding(horizontal = 24.dp), horizontalArrangement = Arrangement.Center) {
        text.split(' ').filter { it.isNotBlank() }.forEachIndexed { i, word ->
            Text(word, fontFamily = PinkBubble, fontSize = 26.sp, lineHeight = 36.sp, color = PinkHot,
                modifier = Modifier.padding(horizontal = 5.dp).graphicsLayer {
                    translationY = -abs(sin(time * 5f + i * .6f)) * 9.dp.toPx()
                })
        }
    }
}

private fun DrawScope.pinkSpark(at: Offset, radius: Float, color: Color) {
    drawLine(color, at - Offset(radius, 0f), at + Offset(radius, 0f), radius * .22f, StrokeCap.Round)
    drawLine(color, at - Offset(0f, radius), at + Offset(0f, radius), radius * .22f, StrokeCap.Round)
    drawCircle(Color.White, radius * .28f, at)
}

internal fun DrawScope.pinkHeap(count: Int) {
    val radius = size.width * .045f
    repeat(count) {
        val row = it / 12
        val at = Offset((it % 12 + .5f + (row % 2) * .4f) * size.width / 12f, size.height - radius * (.8f + row * 1.5f))
        val colour = listOf(Color(0xFFFF2F92), Color(0xFF5FB8FF), Color(0xFFFF8CC6))[(it * 7) % 3]
        drawCircle(Brush.radialGradient(listOf(Color.White, colour, lerp(colour, Color.Black, .3f)),
            at - Offset(radius * .35f, radius * .35f), radius * 1.5f), radius, at)
    }
}

/** Sticky pink strands left by the popped bubble. */
internal fun DrawScope.pinkStrands(progress: Float) {
    repeat(11) {
        val angle = it * 2f * PI.toFloat() / 11f
        val direction = Offset(cos(angle), sin(angle))
        val from = center + direction * (size.width * .7f * progress)
        val to = center + direction * (size.width * (.35f + .9f * progress))
        val bend = (from + to) / 2f + Offset(0f, size.height * .09f * progress)
        val path = Path().apply { moveTo(from.x, from.y); quadraticBezierTo(bend.x, bend.y, to.x, to.y) }
        drawPath(path, Color(0xFFFF5FAE), alpha = 1f - progress, style = Stroke(size.width * .03f * (1f - progress), cap = StrokeCap.Round))
    }
}

internal fun DrawScope.pinkEnvelope(centre: Offset, width: Float, tilt: Float) {
    rotate(tilt, centre) {
        val half = Offset(width / 2, width * .33f)
        val start = centre - half
        drawRect(Color.White, start, Size(width, width * .66f))
        drawRect(PinkHot, start, Size(width, width * .66f), style = Stroke(width * .04f))
        drawLine(PinkHot, start, centre, width * .04f)
        drawLine(PinkHot, start + Offset(width, 0f), centre, width * .04f)
        drawCircle(PinkHot, width * .08f, centre)
    }
}

/** The screen shuts down to a bright line, like an old display. */
internal fun DrawScope.pinkScreenOff(closed: Float) {
    if (closed <= 0f) return
    val band = size.height / 2 * closed
    drawRect(Color.Black, size = Size(size.width, band))
    drawRect(Color.Black, Offset(0f, size.height - band), Size(size.width, band))
    if (closed > .8f) drawLine(Color.White, Offset(size.width * .08f, size.height / 2), Offset(size.width * .92f, size.height / 2), 3.dp.toPx())
}

internal fun DrawScope.pinkKiss(at: Offset, width: Float, stamp: Float) {
    val w = width * (1.8f - .8f * stamp) / 2
    val h = w * .55f
    rotate(-14f, at) {
        val top = Path().apply {
            moveTo(at.x - w, at.y)
            quadraticBezierTo(at.x - w * .45f, at.y - h * 1.4f, at.x, at.y - h * .45f)
            quadraticBezierTo(at.x + w * .45f, at.y - h * 1.4f, at.x + w, at.y)
            quadraticBezierTo(at.x, at.y - h * .25f, at.x - w, at.y)
        }
        val bottom = Path().apply {
            moveTo(at.x - w, at.y)
            quadraticBezierTo(at.x, at.y + h * .2f, at.x + w, at.y)
            quadraticBezierTo(at.x, at.y + h * 1.7f, at.x - w, at.y)
        }
        drawPath(top, Color(0xFFC40063), alpha = stamp)
        drawPath(bottom, Color(0xFFE0207A), alpha = stamp)
    }
}

internal fun DrawScope.pinkSparkles(time: Float, area: Size) {
    listOf(.2f to .3f, .8f to .28f, .19f to .5f, .82f to .55f, .3f to .68f, .7f to .7f).forEachIndexed { i, (x, y) ->
        val glow = max(0f, sin(time * 4f + i * 1.7f))
        if (glow > 0f) pinkSpark(Offset(area.width * x, area.height * y), area.width * .045f * glow, Color.White)
    }
}
