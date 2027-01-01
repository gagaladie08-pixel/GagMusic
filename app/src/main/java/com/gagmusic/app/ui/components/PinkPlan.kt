package com.gagmusic.app.ui.components

import com.gagmusic.app.data.LyricLine

/** The moments of « Allô, bubblegum ». */
internal enum class PinkStage { INTRO, SMS, TOKEN, MACHINE, DISCMAN, BRIDGE, VERSE3, TYPING, BREAK, OUTRO }

internal data class PinkPart(val stage: PinkStage, val startMs: Long, val endMs: Long)

/** A silence shorter than this goes unnoticed. */
private const val TYPING_GAP = 1_500L
/** From this silence on, the gumball machine runs empty. */
private const val BREAK_GAP = 5_000L

/**
 * Cuts a song from its synced lines: choruses are repeated lines, the pre-chorus is the last 8 s of
 * verses 1 and 2, the bridge comes after the second chorus. Silences only count when the lyrics say
 * when a line ends (end time or empty line).
 */
internal fun pinkPlan(lines: List<LyricLine>): List<PinkPart> {
    val sung = lines.indices.filter { lines[it].text.isNotBlank() }
    if (sung.isEmpty()) return listOf(PinkPart(PinkStage.INTRO, 0L, Long.MAX_VALUE))
    fun start(i: Int) = lines[i].timeMs
    fun end(i: Int): Long {
        val next = lines.getOrNull(i + 1) ?: return lines[i].endMs ?: (start(i) + 5_000L)
        val said = lines[i].endMs ?: next.timeMs
        return minOf(said, next.timeMs)
    }

    // A lone repeated line is not a chorus, a lone new line does not break one.
    val chorus = sung.map { isChorus(lines, it) }.toMutableList()
    fun runs(): List<IntRange> {
        val out = mutableListOf<IntRange>()
        var from = 0
        for (n in 1..chorus.size) if (n == chorus.size || chorus[n] != chorus[from]) { out += from until n; from = n }
        return out
    }
    runs().let { found ->
        found.forEachIndexed { b, r ->
            if (!chorus[r.first] && r.count() == 1 && b > 0 && b < found.lastIndex) chorus[r.first] = true
        }
    }
    val long = runs().any { chorus[it.first] && it.count() > 1 }
    if (long) runs().forEach { r -> if (chorus[r.first] && r.count() == 1) chorus[r.first] = false }

    val blocks = runs().map { r -> r.map { sung[it] } }
    val isRefrain = runs().map { chorus[it.first] }
    val refrains = isRefrain.count { it }
    val marks = mutableListOf<Pair<Long, PinkStage>>()
    if (start(sung.first()) >= TYPING_GAP) marks += 0L to PinkStage.INTRO
    var passed = 0
    blocks.forEachIndexed { b, block ->
        if (isRefrain[b]) {
            marks += start(block.first()) to PinkStage.MACHINE
            passed++
        } else if (passed < 2) {
            marks += start(block.first()) to (if (passed == 0) PinkStage.SMS else PinkStage.DISCMAN)
            if (b < blocks.lastIndex) {
                val from = start(blocks[b + 1].first()) - 8_000L
                // The pre-chorus never takes more than the second half of its verse.
                val pre = block.drop((block.size + 1) / 2).firstOrNull { start(it) >= from }
                if (pre != null) marks += start(pre) to PinkStage.TOKEN
            }
        } else if (refrains > 2) {
            // The block leading to the last chorus is the bridge.
            val leadsToLast = passed == refrains - 1
            if (leadsToLast && block.size >= 8) {
                // A long block (a rap, say) is a verse; only its last lines are the bridge.
                marks += start(block.first()) to PinkStage.VERSE3
                marks += start(block[block.size - 4]) to PinkStage.BRIDGE
            } else marks += start(block.first()) to (if (leadsToLast) PinkStage.BRIDGE else PinkStage.VERSE3)
        } else {
            // Two choruses only: bridge then verse 3, cut at the widest silence, else in the middle.
            marks += start(block.first()) to PinkStage.BRIDGE
            if (block.size >= 4) {
                val inner = 2..block.size - 2
                val widest = inner.maxByOrNull { start(block[it]) - end(block[it - 1]) }!!
                val cut = if (start(block[widest]) - end(block[widest - 1]) >= TYPING_GAP) widest else block.size / 2
                marks += start(block[cut]) to PinkStage.VERSE3
            }
        }
    }

    val scenes = marks.sortedBy { it.first }
    val pauses = mutableListOf<Pair<Long, PinkStage>>()
    sung.zipWithNext().forEach { (i, next) ->
        val from = end(i)
        val gap = start(next) - from
        val scene = scenes.lastOrNull { it.first <= start(i) }?.second ?: PinkStage.SMS
        val phone = scene == PinkStage.SMS || scene == PinkStage.VERSE3
        val pause = when {
            gap >= BREAK_GAP -> PinkStage.BREAK
            gap >= TYPING_GAP && phone -> PinkStage.TYPING
            else -> return@forEach
        }
        pauses += from to pause
        // The voice comes back: the scene resumes unless a new one starts right there.
        if (scenes.none { it.first == start(next) }) pauses += start(next) to scene
    }

    val all = (scenes + pauses + (end(sung.last()) + 1_000L to PinkStage.OUTRO)).sortedBy { it.first }
    return all.mapIndexed { n, m -> PinkPart(m.second, m.first, all.getOrNull(n + 1)?.first ?: Long.MAX_VALUE) }
}

/** Index of the part playing at [now]. */
internal fun pinkPartAt(parts: List<PinkPart>, now: Long) = parts.indexOfLast { it.startMs <= now }.coerceAtLeast(0)

/** Which chorus plays at [index] (1-based, 0 before the first), out of [total], and when it runs. */
internal data class PinkChorus(val number: Int, val total: Int, val startMs: Long, val endMs: Long) {
    /** 1: the gumballs fill the machine, 2: they overflow, 3: they build the cover. */
    val level get() = if (total >= 2 && number == total) 3 else if (number <= 1) 1 else 2
}

internal fun pinkChorusAt(parts: List<PinkPart>, index: Int): PinkChorus {
    var total = 0
    var number = 0
    var start = 0L
    var end = Long.MAX_VALUE
    var inside = false
    parts.forEachIndexed { i, part ->
        // A silence inside a chorus does not start another one.
        if (part.stage == PinkStage.BREAK || part.stage == PinkStage.TYPING) return@forEachIndexed
        if (part.stage == PinkStage.MACHINE) {
            if (!inside) { total++; if (i <= index) { number = total; start = part.startMs; end = Long.MAX_VALUE } }
            inside = true
        } else {
            if (inside && total == number && end == Long.MAX_VALUE) end = part.startMs
            inside = false
        }
    }
    return PinkChorus(number, total, start, end)
}
