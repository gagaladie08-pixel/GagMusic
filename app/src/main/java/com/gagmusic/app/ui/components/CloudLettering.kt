package com.gagmusic.app.ui.components

import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import kotlin.math.*

private fun overshoot(t: Float) = 1f + 2.7f * (t - 1f).pow(3) + 1.7f * (t - 1f).pow(2)

private class CloudLetter(val char: String, val x: Float, val row: Int, val width: Float, val word: Int, val index: Int, val count: Int)

/** Wraps the words into centred rows, shrinking the type until they fit. */
private fun rows(paint: Paint, words: List<String>, width: Float, largest: Float): Pair<List<CloudLetter>, Int> {
    var size = largest
    while (true) {
        paint.textSize = size
        val wide = words.map { paint.measureText(it) + it.length * size * .05f }
        val lines = mutableListOf(mutableListOf<Int>())
        var used = 0f
        wide.forEachIndexed { i, w ->
            if (lines.last().isNotEmpty() && used + size * .35f + w > width) { lines += mutableListOf<Int>(); used = 0f }
            used += (if (lines.last().isEmpty()) 0f else size * .35f) + w
            lines.last() += i
        }
        if ((lines.size <= 3 && wide.all { it <= width }) || size < largest * .4f) {
            val letters = mutableListOf<CloudLetter>()
            lines.forEachIndexed { row, ids ->
                var x = -(ids.sumOf { wide[it].toDouble() }.toFloat() + size * .35f * (ids.size - 1)) / 2f
                ids.forEach { i ->
                    words[i].forEachIndexed { n, c ->
                        val w = paint.measureText(c.toString())
                        letters += CloudLetter(c.toString(), x + w / 2f, row, w, i, n, words[i].length)
                        x += w + size * .05f
                    }
                    x += size * .35f
                }
            }
            return letters to lines.size
        }
        size *= .9f
    }
}

/** Foil balloon letters (choruses, pink then gold) and soap bubbles (before a chorus). */
@Composable
internal fun CloudBalloonWords(words: List<String>, timing: List<Pair<Long, Float>>, now: Long, time: Float, leave: Float,
                               gold: Boolean, bubbles: Boolean, effects: Boolean, typeface: android.graphics.Typeface) {
    val paint = remember(typeface) {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.typeface = android.graphics.Typeface.create(typeface, android.graphics.Typeface.BOLD)
            textAlign = Paint.Align.CENTER
            strokeJoin = Paint.Join.ROUND
            strokeCap = Paint.Cap.ROUND
        }
    }
    Canvas(Modifier.fillMaxSize()) {
        val w = size.width
        val h = size.height
        val shown = words.map { it.uppercase() }
        val (letters, count) = rows(paint, shown, w * .86f, w * if (bubbles) .095f else .135f)
        val type = paint.textSize
        val pitch = type * if (bubbles) 1.75f else 1.3f
        val top = h * .64f - (count - 1) * pitch / 2f
        val alpha = ((1f - leave) * 255).toInt()
        if (bubbles) letters.groupBy { it.word }.forEach { (word, mine) ->
            val age = if (effects) ((now - timing[word].first) / 500f).coerceIn(0f, 1f) else 1f
            if (age <= 0f) return@forEach
            val left = w / 2 + mine.first().x - mine.first().width / 2
            val right = w / 2 + mine.last().x + mine.last().width / 2
            val centre = Offset((left + right) / 2, top + mine.first().row * pitch - type * .35f + (1f - age) * h * .12f)
            val box = Size((right - left + type * .6f) * overshoot(age), type * 1.5f * overshoot(age))
            val corner = CornerRadius(box.height / 2)
            val at = Offset(centre.x - box.width / 2, centre.y - box.height / 2)
            drawRoundRect(Color.White.copy(alpha = .28f * (1f - leave)), at, box, corner)
            drawRoundRect(Brush.sweepGradient(listOf(Color(0xFFB8F1FF), Color(0xFFFFC2E8), Color(0xFFFFF3B0), Color(0xFFB8F1FF)), centre),
                at, box, corner, 1f - leave, Stroke(w * .007f))
            drawCircle(Color.White.copy(alpha = .9f * (1f - leave)), type * .09f, at + Offset(box.height * .45f, box.height * .25f))
            // The bubble sheds sparks as it lands.
            if (age < 1f) repeat(8) {
                val a = it * PI.toFloat() / 4f
                val far = box.width * (.4f + age * .4f)
                drawCircle(Color.White.copy(alpha = 1f - age), w * .008f, centre + Offset(cos(a) * far, sin(a) * far * .6f))
            }
        }
        letters.forEach { letter ->
            val (start, length) = timing[letter.word]
            val born = start + (length * .8f * letter.index / letter.count).toLong()
            val age = if (effects) ((now - born) / 340f).coerceIn(0f, 1f) else 1f
            val grow = if (age <= 0f) 1f else overshoot(age)
            val x = w / 2 + letter.x
            val bob = if (effects) sin(time * 2.4f + letter.x * .02f) * type * .05f else 0f
            val y = top + letter.row * pitch + bob - leave * h * (.06f + .03f * (letter.x.toInt() and 3)) +
                (1f - age.coerceAtLeast(if (age <= 0f) 1f else 0f)) * type * .8f
            drawIntoCanvas { holder ->
                val canvas = holder.nativeCanvas
                canvas.save()
                canvas.scale(grow, grow * (1f + (1f - age) * if (age > 0f) .25f else 0f), x, y - type * .35f)
                canvas.rotate(if (age in .01f..1f) (1f - age) * 14f * (if (letter.index % 2 == 0) 1 else -1) else 0f, x, y)
                paint.shader = null
                fun layer(color: Int, extra: Float, dx: Float = 0f, dy: Float = 0f, fill: Boolean = false) {
                    paint.style = if (fill) Paint.Style.FILL else Paint.Style.FILL_AND_STROKE
                    paint.color = color
                    paint.alpha = (android.graphics.Color.alpha(color) * alpha) / 255
                    paint.strokeWidth = type * extra
                    canvas.drawText(letter.char, x + dx, y + dy, paint)
                }
                if (age <= 0f) {
                    // Not sung yet: a pale ghost so the line can be read ahead.
                    layer(0x66FFFFFF, .06f)
                } else if (bubbles) {
                    layer(0xFF8E1650.toInt(), .13f)
                    layer(0xFFFFFFFF.toInt(), 0f, fill = true)
                } else {
                    layer(0x55401030, .2f, type * .04f, type * .09f)
                    layer(if (gold) 0xFF8A5200.toInt() else 0xFF9C0F52.toInt(), .2f)
                    paint.shader = LinearGradient(0f, y - type, 0f, y + type * .1f,
                        if (gold) intArrayOf(0xFFFFF6C4.toInt(), 0xFFFFC23D.toInt(), 0xFFC27C0E.toInt(), 0xFFFFE08A.toInt())
                        else intArrayOf(0xFFFFD6EA.toInt(), 0xFFFF5FA8.toInt(), 0xFFD91C72.toInt(), 0xFFFF8CC4.toInt()),
                        null, Shader.TileMode.CLAMP)
                    layer(0xFFFFFFFF.toInt(), .11f)
                    paint.shader = null
                    layer(0xB3FFFFFF.toInt(), 0f, -type * .035f, -type * .045f, true)
                    paint.shader = LinearGradient(0f, y - type, 0f, y,
                        if (gold) intArrayOf(0x00FFD060, 0xFFE8A321.toInt()) else intArrayOf(0x00FF5FA8, 0xFFEE2F86.toInt()),
                        floatArrayOf(.25f, .55f), Shader.TileMode.CLAMP)
                    layer(0xFFFFFFFF.toInt(), 0f, fill = true)
                    paint.shader = null
                }
                canvas.restore()
            }
            if (gold && age >= 1f && (letter.index + letter.word) % 4 == 0) {
                val flash = max(0f, sin(time * 3f + letter.x))
                val spot = Offset(x - letter.width * .2f, y - type * .65f)
                drawLine(Color.White, spot - Offset(type * .14f * flash, 0f), spot + Offset(type * .14f * flash, 0f), w * .004f)
                drawLine(Color.White, spot - Offset(0f, type * .14f * flash), spot + Offset(0f, type * .14f * flash), w * .004f)
            }
        }
    }
}

/** Cursive traced on misted glass (bridge) or joined star by star in the night (third verse). */
@Composable
internal fun CloudTracedWords(font: GlossFont, text: String, timing: List<Pair<Long, Float>>, now: Long, time: Float,
                              leave: Float, stars: Boolean, effects: Boolean) {
    val layouts = remember(text) { HashMap<Float, GlossLayout>() }
    Canvas(Modifier.fillMaxSize()) {
        val w = size.width
        val h = size.height
        val ruled = w * .047f
        val page = layouts.getOrPut(w) { font.layout(text, w * .82f, ruled, 22) }
        val origin = Offset(w / 2f, h * .3f - leave * h * .04f)
        val fade = 1f - leave
        if (!stars) {
            val pane = Offset(w * .05f, h * .34f)
            drawRoundRect(Color.White.copy(alpha = .16f * fade), pane, Size(w * .9f, h * .4f), CornerRadius(w * .08f))
            drawRoundRect(Color.White.copy(alpha = .4f * fade), pane, Size(w * .9f, h * .4f), CornerRadius(w * .08f), Stroke(w * .005f))
        }
        var tip: Offset? = null
        page.words.forEachIndexed { index, word ->
            val (start, length) = timing.getOrElse(index) { now to 1f }
            val done = if (effects) ((now - start) / length).coerceIn(0f, 1f) else 1f
            var left = word.length * done
            word.strokes.forEachIndexed { s, stroke ->
                if (left <= 0f) return@forEachIndexed
                val points = traced(stroke, left)
                left -= stroke.length
                val path = Path()
                path.moveTo(points[0] + origin.x, points[1] + origin.y)
                for (i in 1 until points.size / 2) path.lineTo(points[i * 2] + origin.x, points[i * 2 + 1] + origin.y)
                val end = origin + Offset(points[points.size - 2], points[points.size - 1])
                if (done < 1f) tip = end
                fun ink(color: Color, wide: Float) =
                    drawPath(path, color, fade, Stroke(page.unit * wide, cap = StrokeCap.Round, join = StrokeJoin.Round))
                if (stars) {
                    ink(Color(0x44BFA8FF), 4f)
                    ink(Color(0xFFE9E0FF), .8f)
                    var i = 0
                    while (i < points.size / 2) {
                        val spot = origin + Offset(points[i * 2], points[i * 2 + 1])
                        val twinkle = 1f + .5f * sin(time * 4f + i + s)
                        drawCircle(Color(0x55FFF1B8), page.unit * 2f * twinkle, spot, fade)
                        drawCircle(Color.White, page.unit * .8f * twinkle, spot, fade)
                        i += 7
                    }
                } else {
                    ink(Color(0x55403048), 3.4f)
                    ink(Color(0xCCFFFFFF), 2.4f)
                    ink(Color.White, 1.1f)
                    // A drop runs down from the wet letter.
                    if (s % 3 == 0 && done >= 1f) {
                        val low = (0 until points.size / 2).maxBy { points[it * 2 + 1] }
                        val from = origin + Offset(points[low * 2], points[low * 2 + 1])
                        val run = ((now - start - length) / 1800f).coerceIn(0f, 1f) * ruled * 2.2f
                        drawLine(Color.White.copy(alpha = .6f * fade), from, from + Offset(0f, run), page.unit, StrokeCap.Round)
                        drawCircle(Color.White.copy(alpha = .85f * fade), page.unit, from + Offset(0f, run))
                    }
                }
            }
        }
        tip?.let {
            drawCircle(if (stars) Color(0x77FFE9A8) else Color(0x55FFFFFF), page.unit * 6f, it, fade)
            drawCircle(Color.White, page.unit * 2f, it, fade)
        }
    }
}

private fun DrawScope.puffs(image: ImageBitmap, p: Float) {
    val w = size.width
    val h = size.height
    // Closed at the middle of the passage, then parting to each side.
    val closed = sin(p * PI.toFloat()).pow(.6f)
    drawRect(Color(0xFFF9DCEA), alpha = ((closed - .55f) / .45f).coerceIn(0f, 1f))
    repeat(14) {
        val side = if (it % 2 == 0) -1f else 1f
        val wide = w * 1.35f
        val x = w / 2 - wide / 2 + side * ((1f - closed) * w * 1.6f + w * .22f * closed)
        val y = h * (it / 2) / 6.2f - w * .25f
        picture(image, x, y, wide, (closed * 1.6f).coerceAtMost(1f))
    }
}

/** One passage for each new world. It hides the screen at [p] = .5, when the scenery changes behind it. */
internal fun DrawScope.cloudPassage(to: CloudPhase, from: CloudPhase, p: Float, puff: ImageBitmap) {
    if (p <= 0f || p >= 1f || to == from) return
    val w = size.width
    val h = size.height
    val peak = sin(p * PI.toFloat())
    val cover = ((peak - .6f) / .4f).coerceIn(0f, 1f)
    when {
        to == CloudPhase.Verse1 -> {
            // A diary page turns across the screen.
            val x = w - p * w * 2.6f
            drawRect(Brush.horizontalGradient(listOf(Color.Transparent, Color(0x66501030)), x - w * .18f, x),
                Offset(x - w * .18f, 0f), Size(w * .18f, h))
            drawRect(Color(0xFFFFF3E4), Offset(x, 0f), Size(w * 1.6f, h))
            repeat(16) { drawLine(Color(0x55C98AA0), Offset(x, h * (it + 2) / 19f), Offset(x + w * 1.6f, h * (it + 2) / 19f), w * .003f) }
        }
        to == CloudPhase.Chorus1 || to == CloudPhase.Verse2 -> puffs(puff, p)
        to == CloudPhase.Bridge -> {
            val top = h * (1f - p * 2.2f)
            drawRect(Brush.verticalGradient(listOf(Color.Transparent, Color(0xFF8F8794)), top, top + h * .35f),
                Offset(0f, top), Size(w, h * 1.6f), alpha = (peak * 1.4f).coerceAtMost(1f))
        }
        to == CloudPhase.Verse3 -> {
            drawRect(Color(0xFF1D1440), alpha = (peak * 1.25f).coerceAtMost(1f))
            repeat(50) { drawCircle(Color.White.copy(alpha = peak), w * .005f * (1 + it % 3), Offset(w * ((it * .377f) % 1f), h * ((it * .613f + p * .4f) % 1f))) }
        }
        to == CloudPhase.Pre2 || to == CloudPhase.Pre1 -> {
            drawRect(Color(0xFFE9C8F5), alpha = cover)
            repeat(40) {
                val r = w * (.04f + (it % 5) * .025f) * peak
                val spot = Offset(w * ((it * .381f) % 1f), h * (1.25f - p * 1.5f + ((it * .271f) % 1f) * .7f - .3f))
                drawCircle(Color.White.copy(alpha = .35f * peak), r, spot)
                drawCircle(Color(0xFFFFB9E1).copy(alpha = peak), r, spot, style = Stroke(w * .006f))
            }
        }
        to == CloudPhase.Chorus2 || to == CloudPhase.Outro -> {
            // A heart swells from the balloon until it fills the screen.
            val r = (if (p < .5f) p * 2f else 1f) * w * .14f
            drawRect(Color(0xFFFF6FAE), alpha = cover)
            val heart = Path().apply {
                val x = w / 2; val y = h * .45f
                moveTo(x, y + r * 8f)
                cubicTo(x - r * 14f, y - r, x - r * 6f, y - r * 10f, x, y - r * 4f)
                cubicTo(x + r * 6f, y - r * 10f, x + r * 14f, y - r, x, y + r * 8f)
            }
            drawPath(heart, Color(0xFFFF6FAE), alpha = (peak * 1.5f).coerceAtMost(1f))
            repeat(24) {
                val a = it * PI.toFloat() / 12f
                drawCircle(Color(0xFFFFF1B8).copy(alpha = peak), w * .012f, Offset(w / 2 + cos(a) * w * p, h * .45f + sin(a) * w * p))
            }
        }
        else -> drawRect(Color.White, alpha = peak)
    }
}
