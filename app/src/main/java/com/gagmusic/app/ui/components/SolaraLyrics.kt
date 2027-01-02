package com.gagmusic.app.ui.components

import android.graphics.*
import com.gagmusic.app.data.LyricLine
import kotlin.math.*

/** A word placed on screen; [born] goes from 0 to 1 as it is sung. */
internal class SolaraWord(val text: String, val x: Float, val y: Float, val size: Float, val width: Float, val born: Float)

private const val BIRTH_MS = 320f
private const val MAX_ROWS = 5
private const val ROW_HEIGHT = 1.3f

/** Where a line may be written; [height] limits it when it has to stay on an object. */
internal class SolaraBox(val face: Typeface, val width: Float, val centre: Float, val tallest: Float,
                         val height: Float = Float.MAX_VALUE)

/** Places the words of [line] in centred rows that always fit the screen: nothing is ever cut. */
internal fun solaraLayout(line: LyricLine, now: Long, until: Long, effects: Boolean, paint: Paint,
                          box: SolaraBox): List<SolaraWord> {
    val width = box.width
    val tallest = box.tallest
    val words = Regex("\\S+").findAll(line.text).toList()
    if (words.isEmpty()) return emptyList()
    var size = tallest
    var rows = wrap(words, paint, size, width)
    while ((rows.size > MAX_ROWS || rows.size * size * ROW_HEIGHT > box.height ||
            rows.any { rowWidth(it, paint, size) > width }) && size > tallest * .2f) {
        size *= .9f
        rows = wrap(words, paint, size, width)
    }
    val span = ((until - line.timeMs) * .7f).coerceIn(300f, 4_000f)
    // A boxed text is centred on its letters, not on its baselines.
    val drop = if (box.height == Float.MAX_VALUE) 0f else size * .35f
    var baseline = box.centre + drop - (rows.size - 1) * size * ROW_HEIGHT / 2f
    return rows.flatMap { row ->
        paint.textSize = size
        var x = (width - rowWidth(row, paint, size)) / 2f
        val y = baseline
        baseline += size * ROW_HEIGHT
        row.map { word ->
            val real = line.words.firstOrNull { word.range.first < it.endChar && word.range.last >= it.startChar }
            val start = real?.startMs ?: (line.timeMs + (span * word.range.first / line.text.length).toLong())
            val born = if (effects) ((now - start) / BIRTH_MS).coerceIn(0f, 1f) else 1f
            val wide = paint.measureText(word.value)
            SolaraWord(word.value, x, y, size, wide, born).also { x += wide + paint.measureText(" ") }
        }
    }
}

private fun rowWidth(row: List<MatchResult>, paint: Paint, size: Float): Float {
    paint.textSize = size
    return paint.measureText(row.joinToString(" ") { it.value })
}

private fun wrap(words: List<MatchResult>, paint: Paint, size: Float, width: Float): List<List<MatchResult>> {
    val rows = mutableListOf<MutableList<MatchResult>>()
    words.forEach { word ->
        val row = rows.lastOrNull()
        if (row != null && rowWidth(row + word, paint, size) <= width) row.add(word) else rows.add(mutableListOf(word))
    }
    return rows
}

/** The eight handwritings of the summer day. Every call fully resets the shared paint. */
internal class SolaraPen(private val canvas: Canvas, private val paint: Paint, private val time: Float, private val u: Float) {
    private fun ink(color: Int, alpha: Float, size: Float): Paint = paint.apply {
        shader = null; style = Paint.Style.FILL; clearShadowLayer()
        this.color = color
        this.alpha = (alpha.coerceIn(0f, 1f) * Color.alpha(color)).toInt()
        textSize = size
    }

    private fun put(word: SolaraWord, paint: Paint, dx: Float = 0f, dy: Float = 0f) =
        canvas.drawText(word.text, word.x + dx, word.y + dy, paint)

    /** Sand: the shadow is read first, then the word stands up. */
    fun sand(words: List<SolaraWord>) = words.filter { it.born > 0f }.forEach { word ->
        val rise = ((word.born - .35f) / .65f).coerceIn(0f, 1f)
        canvas.save()
        canvas.translate(word.x, word.y)
        canvas.skew(-.9f * (1f - rise * .6f), 0f)
        canvas.scale(1f, .55f)
        canvas.drawText(word.text, 0f, 0f, ink(0x90402000.toInt(), word.born * 2f, word.size))
        canvas.restore()
        if (rise <= 0f) return@forEach
        canvas.save()
        canvas.scale(1f, rise, word.x, word.y)
        put(word, ink(0xFFFFF3E0.toInt(), 1f, word.size).apply { setShadowLayer(6f * u, 2f * u, 3f * u, 0xFF6A3410.toInt()) })
        canvas.restore()
    }

    /** Under the point of light the words scorch, embers first. */
    fun burn(words: List<SolaraWord>) = words.filter { it.born > 0f }.forEach { word ->
        val ember = 1f - word.born
        put(word, ink(0xFF2A0D00.toInt(), word.born * 1.5f, word.size).apply {
            setShadowLayer((5f + 14f * ember) * u, 0f, 0f, if (ember > .02f) 0xFFFF6A00.toInt() else 0xB0FFE0A0.toInt())
        })
    }

    /** Noon mirage: thin bands shifted by the heat, above a trembling reflection. */
    fun mirage(words: List<SolaraWord>, moving: Boolean) = words.filter { it.born > 0f }.forEach { word ->
        val top = word.y - word.size
        val band = word.size * 1.3f / BANDS
        repeat(BANDS) { i ->
            val shift = if (moving) sin(time * 4f + i * .5f + word.y) * 2.2f * u else 0f
            canvas.save()
            canvas.clipRect(0f, top + i * band, canvas.width.toFloat(), top + (i + 1) * band + 1f)
            put(word, ink(0xFFFFFFFF.toInt(), word.born, word.size).apply { setShadowLayer(5f * u, 0f, 2f * u, 0xFF00486A.toInt()) }, shift)
            canvas.restore()
        }
        canvas.save()
        canvas.scale(1f, -.6f, 0f, word.y + word.size * .2f)
        put(word, ink(0xFFFFFFFF.toInt(), word.born * .25f, word.size), if (moving) sin(time * 3f + word.x) * 5f * u else 0f)
        canvas.restore()
    }

    /** Water letters: [gone] from 0 to 1 makes them steam away. */
    fun water(words: List<SolaraWord>, gone: Float = 0f) = words.filter { it.born > 0f }.forEach { word ->
        val lift = -gone * 60f * u
        val drop = (1f - venomEase(word.born)) * -30f * u
        put(word, ink(0xE0CFF4FF.toInt(), word.born * (1f - gone), word.size).apply {
            setShadowLayer(4f * u + gone * 20f * u, 2f * u, 4f * u, 0xC0105070.toInt())
        }, 0f, lift + drop)
        put(word, ink(0xFFFFFFFF.toInt(), .8f * word.born * (1f - gone), word.size).apply {
            style = Paint.Style.STROKE; strokeWidth = u
        }, -u, lift + drop - u)
    }

    private fun gold(word: SolaraWord, size: Float) = ink(0xFFFFD45A.toInt(), 1f, size).apply {
        shader = LinearGradient(word.x, word.y - size, word.x + word.width, word.y,
            intArrayOf(0xFF8A5200.toInt(), 0xFFFFD45A.toInt(), 0xFFFFF6CC.toInt(), 0xFFD99A1E.toInt()), null, Shader.TileMode.MIRROR)
        setShadowLayer(4f * u, 0f, 3f * u, 0xE0200800.toInt())
    }

    /** Molten gold pouring from left to right. */
    fun thread(words: List<SolaraWord>) = words.filter { it.born > 0f }.forEach { word ->
        canvas.save()
        canvas.clipRect(word.x - 8f * u, word.y - word.size * 1.4f, word.x + word.width * word.born + 2f * u, word.y + word.size)
        put(word, gold(word, word.size))
        canvas.restore()
        canvas.drawLine(word.x, word.y + word.size * .16f, word.x + word.width * word.born, word.y + word.size * .16f,
            gold(word, word.size).apply { strokeWidth = 2.5f * u })
    }

    /** White sea foam, with small bubbles left under each word. */
    fun foam(words: List<SolaraWord>) = words.filter { it.born > 0f }.forEach { word ->
        put(word, ink(0xFFF4FBFF.toInt(), word.born, word.size).apply { setShadowLayer(9f * u, 0f, 2f * u, 0xFF3A1A08.toInt()) })
        repeat((word.width / (7f * u)).toInt()) { i ->
            val x = word.x + i * 7f * u + sin(i * 2.7f + word.x) * 3f * u
            val y = word.y + word.size * .18f + sin(i * 4.1f + time * 2f) * 3f * u
            canvas.drawCircle(x, y, (1f + i % 3 * .7f) * u, ink(0xFFFFFFFF.toInt(), .7f * word.born, 1f))
        }
    }

    /** The rolling edge of the wave that washes a line away. */
    fun crest(front: Float, centre: Float, tall: Float) = repeat(40) { i ->
        val y = centre - tall / 2f + tall * i / 40f
        val x = front + sin(i * .9f + time * 9f) * 9f * u
        canvas.drawCircle(x, y, (3f + i % 4 * 1.6f) * u, ink(0xFFFFFFFF.toInt(), .75f, 1f))
    }

    /** Eclipse: black letters ringed with the corona. */
    fun corona(words: List<SolaraWord>) = words.filter { it.born > 0f }.forEach { word ->
        put(word, ink(0xFFFFF1D0.toInt(), word.born, word.size).apply {
            style = Paint.Style.STROKE; strokeWidth = 3f * u; setShadowLayer(12f * u, 0f, 0f, 0xFFFF9A30.toInt())
        })
        put(word, ink(Color.BLACK, word.born, word.size))
    }

    /** Brown thread on the towel: each word is sewn from left to right, the needle leading. */
    fun embroidery(words: List<SolaraWord>) = words.filter { it.born > 0f }.forEach { word ->
        val tip = word.x + word.width * word.born
        canvas.save()
        canvas.clipRect(word.x - 6f * u, word.y - word.size * 1.4f, tip + 2f * u, word.y + word.size)
        put(word, ink(0xFF6E3416.toInt(), 1f, word.size).apply { setShadowLayer(u, u, 1.5f * u, 0x90503018.toInt()) })
        put(word, ink(0xFFC98A52.toInt(), 1f, word.size).apply {
            style = Paint.Style.STROKE; strokeWidth = 1.3f * u
            pathEffect = DashPathEffect(floatArrayOf(4f * u, 3f * u), 0f)
        })
        paint.pathEffect = null
        canvas.restore()
        if (word.born >= 1f) return@forEach
        val y = word.y - word.size * .35f
        canvas.drawLine(tip, y, tip + 11f * u, y - 17f * u, ink(0xFF8C8C94.toInt(), 1f, 1f).apply { strokeWidth = 2f * u })
    }

    private companion object { const val BANDS = 14 }
}
