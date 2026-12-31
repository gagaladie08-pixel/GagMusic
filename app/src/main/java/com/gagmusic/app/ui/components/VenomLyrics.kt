package com.gagmusic.app.ui.components

import android.graphics.*
import com.gagmusic.app.data.LyricLine
import kotlin.math.*

/** The ways Pink Venom writes: one for each moment of the song. */
internal enum class VenomHand { COLLAGE, CLAW, VENOM, SCALES, VEINS }

/** One word and how long ago it was sung, in seconds; negative while it is still to come. */
internal class VenomWord(val text: String, val age: Float)

private const val HOT = 0xFFFF0080.toInt()

/** A whole sung line cut into short rows: nothing is ever left out. */
internal fun venomRows(lines: List<LyricLine>, index: Int, now: Long, effects: Boolean, limit: Int = 15): List<List<VenomWord>> {
    val line = lines.getOrNull(index) ?: return emptyList()
    val text = line.text.trim()
    val words = Regex("\\S+").findAll(text).toList()
    if (words.isEmpty()) return emptyList()
    val next = lines.getOrNull(index + 1)?.timeMs ?: line.endMs ?: (line.timeMs + 4000L)
    val span = ((next - line.timeMs) * .7f).coerceIn(300f, 4000f)
    val offset = line.text.indexOf(text)
    val rows = mutableListOf<MutableList<VenomWord>>()
    var used = 0
    for (word in words) {
        val start = line.words.firstOrNull { word.range.first + offset < it.endChar && word.range.last + offset >= it.startChar }?.startMs
            ?: (line.timeMs + (span * word.range.first / text.length).toLong())
        if (rows.isEmpty() || used + word.value.length > limit) { rows.add(mutableListOf()); used = 0 }
        rows.last().add(VenomWord(word.value.uppercase(), if (effects) (now - start) / 1000f else 9f))
        used += word.value.length + 1
    }
    return rows
}

/** Draws lyrics on the canvas; [u] is one 360th of the screen width. */
internal class VenomType(
    private val canvas: Canvas, face: Typeface, private val papers: List<Bitmap>, private val skin: Bitmap,
    private val w: Float, private val u: Float,
) {
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = face; textAlign = Paint.Align.LEFT }
    private val sheet = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val rough = DiscretePathEffect(3f * u, 1.3f * u)

    /**
     * Writes all [rows] between [top] and [bottom]. [leaving] goes from 0 to 1 while an old line falls off.
     * From [whiteFrom] down, the venom has reached the words: they turn pale to stay readable.
     */
    fun write(rows: List<List<VenomWord>>, hand: VenomHand, top: Float, bottom: Float, leaving: Float = 0f, whiteFrom: Float = Float.MAX_VALUE) {
        if (rows.isEmpty() || leaving >= 1f) return
        val height = min((bottom - top) / rows.size, 56f * u)
        var y = (top + bottom) / 2 - height * rows.size / 2 + height / 2
        var count = 0
        rows.forEach { row ->
            var size = height * if (hand == VenomHand.COLLAGE) .7f else .84f
            val gap = if (hand == VenomHand.COLLAGE) 20f * u else size * .24f
            text.textSize = size
            var widths = row.map { text.measureText(it.text) }
            val room = 326f * u - gap * (row.size - 1) - if (hand == VenomHand.COLLAGE) 14f * u else 0f
            if (widths.sum() > room) {
                size *= room / widths.sum()
                text.textSize = size
                widths = row.map { text.measureText(it.text) }
            }
            var x = w / 2 - (widths.sum() + gap * (row.size - 1)) / 2
            row.forEachIndexed { i, word ->
                if (word.age >= 0f) {
                    canvas.save()
                    if (leaving > 0f) {
                        val side = if (count % 2 == 0) -1f else 1f
                        canvas.translate(side * leaving * 30f * u, leaving * leaving * 160f * u)
                        canvas.rotate(side * leaving * 25f, x + widths[i] / 2, y)
                    }
                    val alpha = ((1f - leaving) * 255).toInt()
                    when (hand) {
                        VenomHand.COLLAGE -> collage(word, count, x, y, widths[i], size, alpha)
                        VenomHand.CLAW -> claw(word, x, y, widths[i], size, alpha)
                        VenomHand.VENOM -> venom(word, count, x, y, widths[i], size, alpha, y > whiteFrom)
                        VenomHand.SCALES -> scales(word, x, y, widths[i], size, alpha)
                        VenomHand.VEINS -> veins(word, x, y, widths[i], size, alpha)
                    }
                    canvas.restore()
                }
                x += widths[i] + gap
                count++
            }
            y += height
        }
    }

    private fun base(y: Float, size: Float) = y + size * .37f

    private fun stroke(color: Int, width: Float, alpha: Int) {
        text.style = Paint.Style.STROKE; text.strokeWidth = width; text.strokeJoin = Paint.Join.ROUND
        text.color = color; text.alpha = alpha
    }

    private fun solid(color: Int, alpha: Int) {
        text.style = Paint.Style.FILL; text.color = color; text.alpha = alpha
    }

    /** Each word is a scrap of poster slapped on the wall. */
    private fun collage(word: VenomWord, n: Int, x: Float, y: Float, wide: Float, size: Float, alpha: Int) {
        val t = venomEase(word.age / .22f)
        val tilt = floatArrayOf(-5f, 4f, -2.5f, 6f, -4f, 2f)[n % 6]
        val cx = x + wide / 2
        canvas.rotate(tilt + (1f - t) * 22f * if (n % 2 == 0) 1 else -1, cx, y)
        val zoom = 1f + (1f - t) * .9f + sin((word.age / .34f).coerceIn(0f, 1f) * 3.1416f) * .08f
        canvas.scale(zoom, zoom, cx, y)
        val style = floatArrayOf(0f, 1f, 0f, 2f, 1f)[n % 5].toInt()
        val box = RectF(x - 9f * u, y - size * .68f, x + wide + 9f * u, y + size * .68f)
        sheet.alpha = (alpha * .5f * (word.age / .08f).coerceIn(0f, 1f)).toInt()
        sheet.colorFilter = PorterDuffColorFilter(Color.BLACK, PorterDuff.Mode.SRC_IN)
        canvas.drawBitmap(papers[style], null, RectF(box.left + 3f * u, box.top + 5f * u, box.right + 3f * u, box.bottom + 5f * u), sheet)
        sheet.colorFilter = null
        sheet.alpha = (alpha * (word.age / .08f).coerceIn(0f, 1f)).toInt()
        canvas.drawBitmap(papers[style], null, box, sheet)
        solid(if (style == 0) 0xFF0C0808.toInt() else Color.WHITE, alpha)
        canvas.drawText(word.text, x, base(y, size), text)
    }

    private fun outlineOf(word: String, x: Float, y: Float, size: Float): Path {
        val path = Path()
        text.style = Paint.Style.FILL
        text.getTextPath(word, 0, word.length, x, base(y, size), path)
        return path
    }

    /** The letters are torn out of the wall from left to right, three claws leading. */
    private fun claw(word: VenomWord, x: Float, y: Float, wide: Float, size: Float, alpha: Int) {
        val t = (word.age / .38f).coerceIn(0f, 1f)
        val front = x - 6f * u + (wide + 14f * u) * t
        val path = outlineOf(word.text, x, y, size)
        canvas.save()
        canvas.clipRect(x - 12f * u, y - size, front, y + size)
        stroke(0xFF12020A.toInt(), 11f * u, alpha); canvas.drawText(word.text, x, base(y, size), text)
        val lips = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE; strokeWidth = 5f * u; color = 0xFFEDE5DA.toInt(); this.alpha = alpha; pathEffect = rough
        }
        canvas.drawPath(path, lips)
        solid(HOT, alpha); canvas.drawText(word.text, x + 2f * u, base(y, size) + 2f * u, text)
        solid(Color.WHITE, alpha); canvas.drawText(word.text, x, base(y, size), text)
        canvas.restore()
        if (t < 1f) {
            val scratch = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeWidth = 2.5f * u; color = 0xFFEDE5DA.toInt(); strokeCap = Paint.Cap.ROUND }
            for (k in -1..1) canvas.drawLine(front + k * 6f * u + 9f * u, y - size * .7f, front + k * 6f * u - 9f * u, y + size * .6f, scratch)
        }
    }

    /** Venom rises inside the empty letters, then a drop falls from the word. */
    private fun venom(word: VenomWord, n: Int, x: Float, y: Float, wide: Float, size: Float, alpha: Int, pale: Boolean) {
        val fill = (word.age / .42f).coerceIn(0f, 1f)
        val pop = 1f + sin((word.age / .3f).coerceIn(0f, 1f) * 3.1416f) * .14f
        canvas.scale(pop, pop, x + wide / 2, y)
        stroke(0xFF1E000F.toInt(), 8f * u, alpha); canvas.drawText(word.text, x, base(y, size), text)
        stroke(HOT, 1.5f * u, alpha); canvas.drawText(word.text, x, base(y, size), text)
        val level = y + size * .55f - size * 1.1f * venomEase(fill)
        val liquid = Path().apply {
            moveTo(x - 6f * u, y + size)
            var px = x - 6f * u
            lineTo(px, level)
            while (px < x + wide + 6f * u) { px += 5f * u; lineTo(px, level + sin(px * .09f / u + word.age * 14f) * 3f * u * (1f - fill)) }
            lineTo(px, y + size); close()
        }
        canvas.save()
        canvas.clipPath(liquid)
        text.shader = LinearGradient(0f, y - size * .5f, 0f, y + size * .5f,
            intArrayOf(if (pale) Color.WHITE else 0xFFFFD0E8.toInt(), if (pale) 0xFFFFE6F2.toInt() else 0xFFFF2E97.toInt(), if (pale) 0xFFFFC2E0.toInt() else 0xFFD1005C.toInt()),
            floatArrayOf(0f, .45f, 1f), Shader.TileMode.CLAMP)
        solid(Color.WHITE, alpha); canvas.drawText(word.text, x, base(y, size), text)
        text.shader = null
        canvas.restore()
        val fall = (word.age - .42f) / .75f
        if (fall > 0f && fall < 1f) {
            val dx = x + wide * (.2f + .6f * ((n * 37) % 10) / 10f)
            val start = base(y, size)
            val dy = start + 46f * u * fall * fall
            val drop = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = HOT; this.alpha = (alpha * (1f - fall)).toInt() }
            drop.strokeWidth = 2f * u
            canvas.drawLine(dx, start - 2f * u, dx, start + (dy - start) * .5f, drop)
            canvas.drawOval(dx - 3f * u, dy - 3f * u, dx + 3f * u, dy + 5f * u, drop)
        }
    }

    /** Snake-skin letters lighting up one after the other. */
    private fun scales(word: VenomWord, x: Float, y: Float, wide: Float, size: Float, alpha: Int) {
        val lit = (word.age / .05f).toInt().coerceIn(0, word.text.length)
        val t = venomEase(word.age / .25f)
        canvas.scale(1.5f - .5f * t, 1.5f - .5f * t, x + wide / 2, y)
        stroke(0xFF14000A.toInt(), 10f * u, alpha); canvas.drawText(word.text, x, base(y, size), text)
        stroke(HOT, 5f * u, alpha); canvas.drawText(word.text, x, base(y, size), text)
        text.shader = BitmapShader(skin, Shader.TileMode.MIRROR, Shader.TileMode.MIRROR)
        text.colorFilter = ColorMatrixColorFilter(ColorMatrix(floatArrayOf(
            2.6f, 0f, 0f, 0f, 90f, 0f, 2.6f, 0f, 0f, 80f, 0f, 0f, 2.6f, 0f, 90f, 0f, 0f, 0f, 1f, 0f)))
        solid(Color.WHITE, alpha); canvas.drawText(word.text, 0, lit, x, base(y, size), text)
        text.shader = null; text.colorFilter = null
        if (word.age < .35f && lit > 0) {
            val at = x + text.measureText(word.text, 0, lit)
            val spark = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFFFC8E4.toInt(); this.alpha = (alpha * (1f - word.age / .35f)).toInt() }
            canvas.drawCircle(at, y, 9f * u * (1f - word.age / .35f) + 2f * u, spark)
        }
    }

    /** A vein grows along the outline of each letter, then the word fills with light. */
    private fun veins(word: VenomWord, x: Float, y: Float, wide: Float, size: Float, alpha: Int) {
        val grown = (word.age / .65f).coerceIn(0f, 1f)
        val vein = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeWidth = 3f * u; color = HOT; this.alpha = alpha
        }
        stroke(0xAA12000A.toInt(), 8f * u, (alpha * grown).toInt()); canvas.drawText(word.text, x, base(y, size), text)
        val measure = PathMeasure(outlineOf(word.text, x, y, size), false)
        val piece = Path()
        val tip = FloatArray(2)
        var n = 0
        do {
            piece.rewind()
            measure.getSegment(0f, measure.length * grown, piece, true)
            canvas.drawPath(piece, vein)
            // A twig shoots out from the growing end.
            if (grown < 1f && measure.getPosTan(measure.length * grown, tip, null)) {
                val side = if (n % 2 == 0) 1f else -1f
                canvas.drawLine(tip[0], tip[1], tip[0] + side * 11f * u, tip[1] - 9f * u, vein)
            }
            n++
        } while (measure.nextContour())
        val light = ((word.age - .45f) / .35f).coerceIn(0f, 1f)
        solid(0xFFFFD7EB.toInt(), (alpha * light).toInt()); canvas.drawText(word.text, x, base(y, size), text)
    }
}
