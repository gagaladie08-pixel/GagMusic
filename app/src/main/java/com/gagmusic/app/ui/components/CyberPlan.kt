package com.gagmusic.app.ui.components

import com.gagmusic.app.data.LyricLine

/** The worlds of Cyber Nova's "awakening". */
internal enum class Nova { INTRO, VERSE, DRONE, CORE, CIRCUIT, STAR, PAUSE, OFF }

/** One world per lyric line. [chorus] says which lines belong to a refrain. */
internal fun cyberPlan(lines: List<LyricLine>, chorus: BooleanArray): Array<Nova> {
    val plan = Array(lines.size) { Nova.VERSE }
    val sung = lines.indices.filter { lines[it].text.isNotBlank() }
    // A single odd line between two refrain lines does not cut the refrain.
    val hot = BooleanArray(sung.size) { chorus[sung[it]] }
    for (i in 1 until sung.size - 1) if (chorus[sung[i - 1]] && chorus[sung[i + 1]]) hot[i] = true
    val blocks = mutableListOf<MutableList<Int>>()
    var verse = 0
    var inVerse = 0
    sung.forEachIndexed { i, line ->
        if (hot[i]) {
            if (i == 0 || !hot[i - 1]) blocks.add(mutableListOf())
            blocks.last().add(line)
        } else {
            // The view changes with every verse, and every four lines inside a long one.
            if (i > 0 && (hot[i - 1] || inVerse == 4)) { verse++; inVerse = 0 }
            inVerse++
            plan[line] = if (verse % 2 == 0) Nova.VERSE else Nova.DRONE
        }
    }
    blocks.forEachIndexed { n, block ->
        val world = when {
            n == blocks.lastIndex && n > 0 -> Nova.STAR
            n % 2 == 1 -> Nova.CIRCUIT
            else -> Nova.CORE
        }
        block.forEach { plan[it] = world }
    }
    // One refrain: its second half is the supernova. None: the last lines are.
    if (blocks.size == 1) blocks[0].drop(blocks[0].size / 2).forEach { plan[it] = Nova.STAR }
    if (blocks.isEmpty()) sung.takeLast(minOf(4, (sung.size + 3) / 4)).forEach { plan[it] = Nova.STAR }
    lines.forEachIndexed { i, line ->
        if (line.text.isBlank()) {
            val length = (lines.getOrNull(i + 1)?.timeMs ?: line.endMs ?: (line.timeMs + 5000L)) - line.timeMs
            // A short breath keeps the current world.
            plan[i] = if (length >= 3000L || i == 0) Nova.PAUSE else plan[i - 1]
        }
    }
    return plan
}
