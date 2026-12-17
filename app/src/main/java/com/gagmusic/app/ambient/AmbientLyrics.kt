package com.gagmusic.app.ambient

import com.gagmusic.app.data.LrcParser
import com.gagmusic.app.data.LyricLine
import com.gagmusic.app.data.LyricTiming
import com.gagmusic.app.data.SavedLyrics

/**
 * What the always-on screen is allowed to show, decided once and without invention.
 *
 * Pure on purpose: the rules that decide between "synchronised", "plain text but now", and
 * "nothing at all" are the whole difficulty of this screen, and they must be testable without a
 * device, a player or a database.
 */
enum class AmbientLyricKind {
    /** The file carries line timings: the current line can be followed. */
    TIMED,
    /** Text is known, but nobody wrote when each line starts. It scrolls at reading pace. */
    UNTIMED,
    /** No original text at all: the screen shows the track, not an empty rectangle. */
    NONE,
}

/** A track and the text that belongs to it as it will appear at this instant. */
data class AmbientScene(
    val kind: AmbientLyricKind,
    val lines: List<LyricLine> = emptyList(),
    /** Same line count as [lines] when the translation is kept in step, empty otherwise. */
    val translation: List<String> = emptyList(),
    val plain: String = "",
    val durationMs: Long = 0,
) {
    val hasLyrics: Boolean get() = kind != AmbientLyricKind.NONE
    val timed: Boolean get() = kind == AmbientLyricKind.TIMED
}

/**
 * The index of the line being sung at [positionMs].
 *
 * -1 means "before the first line", which the screen must render as a rest, not as a bug.
 * A binary search keeps this exact on a ten-minute song with hundreds of lines, and it is the
 * same rule the player already uses, so the two screens can never disagree.
 */
fun activeLineIndex(lines: List<LyricLine>, positionMs: Long): Int {
    if (lines.isEmpty()) return -1
    var low = 0
    var high = lines.lastIndex
    var found = -1
    while (low <= high) {
        val middle = (low + high) / 2
        if (lines[middle].timeMs <= positionMs) { found = middle; low = middle + 1 } else high = middle - 1
    }
    return found
}

/**
 * Where we are inside the current line, from 0 to 1.
 *
 * At word level when the provider supplied native word windows, at line level otherwise. The
 * end of the last line falls back to the track duration; when that is unknown the line counts
 * as complete rather than stalling forever.
 */
fun lineProgress(lines: List<LyricLine>, index: Int, positionMs: Long, durationMs: Long): Float {
    val line = lines.getOrNull(index) ?: return 0f
    val words = line.words
    if (words.isNotEmpty()) return words.last().progress(positionMs)
    val end = line.endMs
        ?: lines.getOrNull(index + 1)?.timeMs
        ?: durationMs.takeIf { it > line.timeMs }
        ?: return 1f
    if (end <= line.timeMs) return 1f
    return ((positionMs - line.timeMs).toDouble() / (end - line.timeMs)).toFloat().coerceIn(0f, 1f)
}

/**
 * Builds what the screen may show from what the library actually holds.
 *
 * The translation is only kept when it has the same number of lines as the original: a shifted
 * translation would put French words under the wrong verse, which is worse than no translation.
 */
fun ambientScene(lyrics: SavedLyrics?, durationMs: Long = 0): AmbientScene {
    if (lyrics == null || lyrics.original.isBlank()) return AmbientScene(AmbientLyricKind.NONE, durationMs = durationMs)

    // `decode` falls back to the raw LRC when the extra word timings no longer match the text,
    // so a stale payload can never desynchronise the screen.
    val lines = LyricTiming.decode(lyrics.original, lyrics.originalTiming).filter { it.text.isNotBlank() }
    if (lines.isEmpty()) {
        // No timecode anywhere: a poem, read at the pace of the song.
        return AmbientScene(AmbientLyricKind.UNTIMED, plain = lyrics.original.trim(), durationMs = durationMs)
    }
    val french = if (lyrics.french.isBlank()) emptyList() else LrcParser.parse(lyrics.french).map { it.text.trim() }
    return AmbientScene(
        kind = AmbientLyricKind.TIMED,
        lines = lines,
        translation = french.takeIf { it.size == lines.size } ?: emptyList(),
        durationMs = durationMs,
    )
}

/**
 * Which untimed line is being read at [positionMs], so the plain text still moves with the song.
 *
 * The pace is the one the track imposes — a long song reads its poem slower — and the last line
 * is held until the end instead of looping back.
 */
fun untimedFocus(plain: String, positionMs: Long, durationMs: Long): Pair<List<String>, Int> {
    val rows = plain.lines().map { it.trim() }.filter { it.isNotEmpty() }
    if (rows.isEmpty()) return emptyList<String>() to -1
    val span = durationMs.takeIf { it > 0 } ?: (rows.size * DEFAULT_READING_MS)
    val perLine = (span / rows.size).coerceAtLeast(1)
    return rows to ((positionMs / perLine).toInt()).coerceIn(0, rows.lastIndex)
}

/** Used only when a track has text but no duration at all; a sane reading pace, not a promise. */
private const val DEFAULT_READING_MS = 4_000L
