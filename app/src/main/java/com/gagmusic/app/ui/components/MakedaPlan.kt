package com.gagmusic.app.ui.components

import com.gagmusic.app.data.LyricLine

/** The stops of « La Route de Makeda ». */
internal enum class Stage { INTRO, DESERT, WIND, PARASOL, SEA, WAVES, DOORS, PALACE, AKSOUM, OUTRO, STELE, THREAD }

internal data class Part(val stage: Stage, val startMs: Long, val endMs: Long)

/**
 * Cuts a song into stops from its synced lines: choruses are repeated lines, the pre-chorus is the
 * last 8 s before one, gaps are silences. Whatever the song, the last chorus is Aksum.
 */
internal fun makedaPlan(lines: List<LyricLine>): List<Part> {
    val sung = lines.indices.filter { lines[it].text.isNotBlank() }
    if (sung.isEmpty()) return listOf(Part(Stage.INTRO, 0L, Long.MAX_VALUE))
    fun start(i: Int) = lines[i].timeMs
    fun end(i: Int): Long {
        val next = lines.getOrNull(i + 1)
        val guess = lines[i].endMs ?: if (next != null && next.text.isBlank()) next.timeMs else start(i) + 5_000L
        return if (next == null) guess else minOf(guess, next.timeMs)
    }
    val blocks = mutableListOf<MutableList<Int>>()
    val chorus = mutableListOf<Boolean>()
    sung.forEach { i ->
        val c = isChorus(lines, i)
        if (chorus.isEmpty() || chorus.last() != c) { blocks.add(mutableListOf()); chorus.add(c) }
        blocks.last().add(i)
    }
    val refrains = chorus.count { it }
    var refrain = 0
    var verse = 0
    val marks = mutableListOf<Pair<Long, Stage>>()
    if (start(sung.first()) >= 1_500L) marks += 0L to Stage.INTRO
    blocks.forEachIndexed { b, block ->
        if (chorus[b]) {
            marks += start(block.first()) to when {
                refrain == refrains - 1 -> Stage.AKSOUM
                refrain == 0 -> Stage.PARASOL
                else -> Stage.DOORS
            }
            refrain++
        } else {
            val stage = when {
                refrains == 0 && b == blocks.lastIndex && verse > 0 -> Stage.AKSOUM
                verse == 0 -> Stage.DESERT
                verse == 1 -> Stage.SEA
                else -> Stage.PALACE
            }
            verse++
            marks += start(block.first()) to stage
            if (b < blocks.lastIndex) {
                val from = start(blocks[b + 1].first()) - 8_000L
                // The pre-chorus never takes more than the second half of its verse.
                val pre = block.drop((block.size + 1) / 2).firstOrNull { start(it) >= from }
                if (pre != null) marks += start(pre) to (if (refrain == 0) Stage.WIND else Stage.WAVES)
            }
        }
    }
    sung.forEachIndexed { n, i ->
        val next = sung.getOrNull(n + 1) ?: return@forEachIndexed
        val gap = start(next) - end(i)
        if (gap >= 5_000L) {
            val back = marks.filter { it.first <= start(i) && it.second != Stage.STELE && it.second != Stage.THREAD }
                .maxByOrNull { it.first }?.second ?: Stage.DESERT
            marks += end(i) to (if (gap >= 9_000L) Stage.STELE else Stage.THREAD)
            // The voice comes back: the walk resumes where it stopped unless a new stop starts there.
            if (marks.none { it.first == start(next) }) marks += start(next) to back
        }
    }
    marks += end(sung.last()) + 1_000L to Stage.OUTRO
    val sorted = marks.sortedBy { it.first }
    return sorted.mapIndexed { n, m -> Part(m.second, m.first, sorted.getOrNull(n + 1)?.first ?: Long.MAX_VALUE) }
}

/** Index of the stop playing at [now]. */
internal fun makedaPartAt(parts: List<Part>, now: Long) = parts.indexOfLast { it.startMs <= now }.coerceAtLeast(0)
