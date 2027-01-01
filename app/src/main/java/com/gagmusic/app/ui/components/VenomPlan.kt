package com.gagmusic.app.ui.components

import com.gagmusic.app.data.LyricLine

/** The parts of a Pink Venom song, read from the synced lyrics only. */
internal enum class VenomKind { INTRO, VERSE1, PRE1, CHORUS1, INTERLUDE, VERSE2, PRE2, CHORUS2, VERSE3, BRIDGE, OUTRO }

internal data class VenomPart(val kind: VenomKind, val from: Long, val to: Long, val lines: List<Int> = emptyList())

private const val BREAK_MS = 9000L
private const val LINE_MS = 4500L

/** Chorus = repeated lines; pre-chorus = the lines leading to it; bridge = what stands before a late chorus. */
internal fun venomPlan(lines: List<LyricLine>): List<VenomPart> {
    val sung = lines.indices.filter { lines[it].text.isNotBlank() }
    if (sung.isEmpty()) return listOf(VenomPart(VenomKind.INTRO, 0L, Long.MAX_VALUE))
    fun end(i: Int): Long {
        val line = lines[i]
        val next = lines.getOrNull(i + 1)
        if (next != null && next.text.isBlank()) return next.timeMs
        return line.endMs ?: minOf(line.timeMs + LINE_MS, next?.timeMs ?: (line.timeMs + LINE_MS))
    }
    fun pause(a: Int, b: Int) = lines[b].timeMs - end(a) >= 4000L || lines[b].timeMs - lines[a].timeMs >= BREAK_MS

    // Runs of lines of the same nature, cut at every real silence.
    val runs = mutableListOf<Pair<Boolean, MutableList<Int>>>()
    sung.forEachIndexed { n, i ->
        val chorus = isChorus(lines, i)
        val last = runs.lastOrNull()
        if (last == null || last.first != chorus || pause(sung[n - 1], i)) runs.add(chorus to mutableListOf(i))
        else last.second.add(i)
    }

    val blocks = mutableListOf<Pair<VenomKind, List<Int>>>()
    var choruses = 0
    var verses = 0
    runs.forEachIndexed { r, (chorus, members) ->
        if (chorus) {
            choruses++
            blocks.add((if (choruses == 1) VenomKind.CHORUS1 else VenomKind.CHORUS2) to members)
            return@forEachIndexed
        }
        val leads = runs.getOrNull(r + 1)?.first == true
        val pre = if (leads && members.size >= 4 && choruses < 2) minOf(3, members.size - 2) else 0
        val body = members.dropLast(pre)
        if (choruses >= 2) {
            if (!leads && body.size >= 6) {
                blocks.add(VenomKind.VERSE3 to body.take(body.size / 2))
                blocks.add(VenomKind.BRIDGE to body.drop(body.size / 2))
            } else blocks.add((if (leads) VenomKind.BRIDGE else VenomKind.VERSE3) to body)
        } else {
            val kind = if (verses == 0 && choruses == 0) VenomKind.VERSE1 else VenomKind.VERSE2
            verses++
            blocks.add(kind to body)
        }
        if (pre > 0) blocks.add((if (choruses == 0) VenomKind.PRE1 else VenomKind.PRE2) to members.takeLast(pre))
    }

    val parts = mutableListOf<VenomPart>()
    val first = lines[sung.first()].timeMs
    if (first > 0L) parts.add(VenomPart(VenomKind.INTRO, 0L, first))
    blocks.forEachIndexed { b, (kind, members) ->
        val from = lines[members.first()].timeMs
        val following = blocks.getOrNull(b + 1)
        val done = end(members.last())
        if (following == null) {
            parts.add(VenomPart(kind, from, done, members))
            parts.add(VenomPart(VenomKind.OUTRO, done, Long.MAX_VALUE))
        } else {
            val next = lines[following.second.first()].timeMs
            if (pause(members.last(), following.second.first()) && next > done) {
                parts.add(VenomPart(kind, from, done, members))
                parts.add(VenomPart(VenomKind.INTERLUDE, done, next))
            } else parts.add(VenomPart(kind, from, next, members))
        }
    }
    return parts
}
