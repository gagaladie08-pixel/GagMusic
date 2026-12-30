package com.gagmusic.app.ui.components

import kotlin.math.ceil
import kotlin.math.hypot
import kotlin.math.min

/** Single-line cursive: every letter is a list of pen strokes, so gloss can really be traced. */
internal class GlossGlyph(val advance: Float, val strokes: List<FloatArray>)

/** One stroke placed on the page: points as x, y pairs, with the distance run at each point. */
internal class GlossStroke(val points: FloatArray, val run: FloatArray) {
    val length get() = run.last()
}

internal class GlossWord(val strokes: List<GlossStroke>) {
    val length = strokes.fold(0f) { sum, stroke -> sum + stroke.length }
}

/** [unit] is the size of one font unit on screen, [step] the number of ruled lines per row. */
internal class GlossLayout(val words: List<GlossWord>, val unit: Float, val step: Int)

internal class GlossFont(private val glyphs: Map<Char, GlossGlyph>) {
    private fun plain(word: String) = word.replace('’', '\'').replace('‘', '\'').replace('“', '"').replace('”', '"')
        .replace('«', '"').replace('»', '"').replace('–', '-').replace('—', '-').replace("…", "...")

    fun supports(text: String) = text.all { it.isWhitespace() || plain(it.toString()).all(glyphs::containsKey) }

    /**
     * Places [text] on a page [width] wide with [ruledLines] lines [ruled] apart. Rows are centred on x = 0;
     * y = 0 is the first ruled line. The writing is as large as the page allows.
     */
    fun layout(text: String, width: Float, ruled: Float, ruledLines: Int): GlossLayout {
        val words = Regex("\\S+").findAll(text).map { plain(it.value) }.toList()
        val widths = words.map { word -> word.fold(0f) { sum, c -> sum + (glyphs[c]?.advance ?: 0f) } }
        var step = 5
        var unit: Float
        var rows: List<List<Int>>
        while (true) {
            // A very long word shrinks the whole line rather than leaving the page.
            unit = min(step * ruled / ROW, width / (widths.maxOrNull() ?: 1f).coerceAtLeast(1f))
            val result = mutableListOf<MutableList<Int>>()
            var used = 0f
            widths.forEachIndexed { index, wide ->
                if (result.isEmpty() || used + SPACE + wide > width / unit) {
                    result += mutableListOf(index)
                    used = wide
                } else {
                    result.last() += index
                    used += SPACE + wide
                }
            }
            rows = result
            if (step <= 2 || rows.size * step <= ruledLines - 2) break
            step--
        }
        // Still too tall at the smallest step: shrink until the rows fit.
        val room = (ruledLines - 2) * ruled
        val tall = rows.size * step * ruled
        val squeeze = if (tall > room) room / tall else 1f
        unit *= squeeze
        val pitch = step * ruled * squeeze
        val first = ruled * ceil(((ruledLines - 1) * ruled - (rows.size - 1) * pitch) / 2f / ruled)
        val placed = arrayOfNulls<GlossWord>(words.size)
        rows.forEachIndexed { row, indices ->
            var x = -(indices.fold(0f) { sum, i -> sum + widths[i] } + SPACE * (indices.size - 1)) * unit / 2f
            val baseline = first + row * pitch
            indices.forEach { i ->
                val strokes = mutableListOf<GlossStroke>()
                words[i].forEach { c ->
                    val glyph = glyphs[c] ?: return@forEach
                    glyph.strokes.forEach { strokes += smooth(it, x, baseline, unit) }
                    x += glyph.advance * unit
                }
                placed[i] = GlossWord(strokes)
                x += SPACE * unit
            }
        }
        return GlossLayout(placed.map { it!! }, unit, step)
    }

    /** Catmull-Rom through the glyph's corners, so that loops stay round at any size. */
    private fun smooth(raw: FloatArray, x: Float, baseline: Float, unit: Float): GlossStroke {
        val count = raw.size / 2
        fun px(i: Int) = x + raw[i.coerceIn(0, count - 1) * 2] * unit
        fun py(i: Int) = baseline + (raw[i.coerceIn(0, count - 1) * 2 + 1] - BASELINE) * unit
        val points = ArrayList<Float>()
        for (i in 0 until count - 1) for (part in 0 until PARTS) {
            val t = part / PARTS.toFloat()
            fun curve(a: Float, b: Float, c: Float, d: Float) =
                .5f * (2 * b + (c - a) * t + (2 * a - 5 * b + 4 * c - d) * t * t + (3 * b - a - 3 * c + d) * t * t * t)
            points += curve(px(i - 1), px(i), px(i + 1), px(i + 2))
            points += curve(py(i - 1), py(i), py(i + 1), py(i + 2))
        }
        points += px(count - 1)
        points += py(count - 1)
        val result = points.toFloatArray()
        val run = FloatArray(result.size / 2)
        for (i in 1 until run.size) run[i] = run[i - 1] + hypot(result[i * 2] - result[i * 2 - 2], result[i * 2 + 1] - result[i * 2 - 1])
        return GlossStroke(result, run)
    }

    companion object {
        private const val SPACE = 8f
        private const val ROW = 27f
        private const val BASELINE = 9f
        private const val PARTS = 6

        /** One letter per line: code, advance, then the strokes, separated by tabs. */
        fun parse(rows: List<String>) = GlossFont(rows.filter { it.isNotBlank() }.associate { row ->
            val (code, advance, strokes) = row.split('\t')
            code.toInt().toChar() to GlossGlyph(advance.toFloat(), strokes.split('|').filter { it.isNotBlank() }.map { stroke ->
                stroke.split(' ').flatMap { pair -> pair.split(',').map(String::toFloat) }.toFloatArray()
            })
        })
    }
}

/** The part of [stroke] already traced after [distance], ending exactly under the pen. */
internal fun traced(stroke: GlossStroke, distance: Float): FloatArray {
    if (distance >= stroke.length) return stroke.points
    var i = 1
    while (i < stroke.run.size - 1 && stroke.run[i] < distance) i++
    val span = stroke.run[i] - stroke.run[i - 1]
    val t = if (span > 0f) ((distance - stroke.run[i - 1]) / span).coerceIn(0f, 1f) else 1f
    val out = stroke.points.copyOf((i + 1) * 2)
    for (axis in 0..1) {
        val from = stroke.points[(i - 1) * 2 + axis]
        out[i * 2 + axis] = from + (stroke.points[i * 2 + axis] - from) * t
    }
    return out
}
