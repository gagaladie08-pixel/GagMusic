package com.gagmusic.app.data

import kotlin.math.abs
import kotlin.math.roundToLong

/**
 * The person's own timing corrections for one version of a song's lyrics. The saved text is never
 * rewritten: corrections are laid over it, and dropped as soon as the text changes.
 */
data class LyricFix(
    val source: Int,
    /** Stretches (above 1) or tightens the timings, for a gap that grows along the song. */
    val scale: Double = 1.0,
    val offsets: Map<Int, Long> = emptyMap(),
    /** The reference tap: the line's own time and the playback position where it was heard. */
    val anchorLine: Long = -1,
    val anchorAt: Long = 0,
) {
    fun apply(lines: List<LyricLine>): List<LyricLine> {
        var floor = 0L
        return lines.mapIndexed { index, line ->
            val offset = offsets[index] ?: 0L
            val time = ((line.timeMs * scale).roundToLong() + offset).coerceAtLeast(floor)
            floor = time
            // Words keep their place inside their line.
            fun move(at: Long) = time + ((at - line.timeMs) * scale).roundToLong()
            line.copy(timeMs = time, endMs = line.endMs?.let(::move),
                words = line.words.map { it.copy(startMs = move(it.startMs), endMs = it.endMs?.let(::move)) })
        }
    }

    /** "I hear line [index] now": returns the new correction and the new overall delay. */
    fun calibrate(lines: List<LyricLine>, index: Int, position: Long): Pair<LyricFix, Long> {
        val time = lines[index].timeMs
        val far = anchorLine >= 0 && abs(time - anchorLine) >= FAR
        val ratio = if (far) (position - anchorAt).toDouble() / (time - anchorLine) else 0.0
        // Far from the reference, two taps give the pace. Anything beyond 10 % is not a pace problem.
        val next = if (ratio in 0.9..1.1) copy(scale = ratio, offsets = offsets - index)
            else copy(offsets = offsets - index, anchorLine = time, anchorAt = position)
        return next to position - (time * next.scale).roundToLong()
    }

    /** Moves one line only, without letting it pass its neighbours. */
    fun nudge(lines: List<LyricLine>, index: Int, delta: Long): LyricFix {
        val shown = apply(lines)
        val now = shown[index].timeMs
        val low = if (index > 0) shown[index - 1].timeMs + GAP else 0L
        val high = if (index < shown.lastIndex) shown[index + 1].timeMs - GAP else Long.MAX_VALUE
        val target = if (delta < 0) maxOf(now + delta, minOf(low, now)) else minOf(now + delta, maxOf(high, now))
        return copy(offsets = offsets + (index to (offsets[index] ?: 0L) + target - now))
    }

    fun encode(): String = "$source;$scale;$anchorLine;$anchorAt;" + offsets.entries.joinToString(",") { "${it.key}:${it.value}" }

    companion object {
        private const val FAR = 30_000L
        private const val GAP = 50L

        /** The stored correction, or an empty one when it belongs to another text. */
        fun of(original: String, stored: String): LyricFix {
            val empty = LyricFix(original.hashCode())
            return runCatching {
                val parts = stored.split(";")
                if (parts[0].toInt() != empty.source) return empty
                LyricFix(empty.source, parts[1].toDouble(),
                    parts[4].split(",").filter { it.isNotEmpty() }.associate { it.substringBefore(":").toInt() to it.substringAfter(":").toLong() },
                    parts[2].toLong(), parts[3].toLong())
            }.getOrDefault(empty)
        }
    }
}
