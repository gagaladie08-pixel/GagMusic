package com.gagmusic.app.ui.components

import com.gagmusic.app.data.LyricLine

/** The parts of « Un seul jour d'été », read from the synced lyrics only. A missing part is skipped. */
internal enum class SolaraKind { INTRO, VERSE1, PRE1, CHORUS1, VERSE2, PRE2, CHORUS2, BRIDGE, VERSE3, CHORUS3, SILENCE, OUTRO }

internal data class SolaraPart(val kind: SolaraKind, val from: Long, val to: Long, val lines: List<Int> = emptyList())

private const val PAUSE_MS = 4_000L
private const val SILENCE_MS = 8_000L
private const val LINE_MS = 4_500L
private const val MAX_PRE_LINES = 6
private const val MIN_CHORUS_LINES = 2
private const val VERSE_LINES_FOR_PRE = 4
private const val CARVED_PRE_LINES = 3

private enum class Nature { VERSE, PRE, CHORUS }

private data class Section(val nature: Nature, val lines: List<Int>)

private data class Block(val kind: SolaraKind, val lines: List<Int>)

private val titleExtras = Regex("\\(.*?\\)|\\[.*?]| - .*$")
private val notWords = Regex("[^\\p{L}\\p{N}]+")

internal fun solaraPlan(lines: List<LyricLine>, title: String): List<SolaraPart> {
    val sung = lines.indices.filter { lines[it].text.isNotBlank() }
    if (sung.isEmpty()) return listOf(SolaraPart(SolaraKind.INTRO, 0L, Long.MAX_VALUE))
    val sections = carvePre(splitPre(lines, cutSections(lines, sung), plain(title.replace(titleExtras, ""))), lines)
    return assemble(lines, label(sections))
}

private fun plain(text: String) = " " + text.lowercase().replace(notWords, " ").trim() + " "

private fun sings(line: LyricLine, title: String) = title.isNotBlank() && plain(line.text).contains(title)

/** When the singing of line [i] stops. */
private fun end(lines: List<LyricLine>, i: Int): Long {
    val line = lines[i]
    val next = lines.getOrNull(i + 1)
    if (next != null && next.text.isBlank()) return next.timeMs
    val guess = line.timeMs + LINE_MS
    return line.endMs ?: minOf(guess, next?.timeMs ?: guess)
}

private fun gap(lines: List<LyricLine>, before: Int, after: Int) = lines[after].timeMs - end(lines, before)

/** Verses are cut at every pause; repeated lines only at long silences, so a breath keeps one chorus. */
private fun cutSections(lines: List<LyricLine>, sung: List<Int>): List<Section> {
    val sections = mutableListOf<Pair<Nature, MutableList<Int>>>()
    sung.forEach { i ->
        val nature = if (isChorus(lines, i)) Nature.CHORUS else Nature.VERSE
        val limit = if (nature == Nature.CHORUS) SILENCE_MS else PAUSE_MS
        val last = sections.lastOrNull()
        if (last == null || last.first != nature || gap(lines, last.second.last(), i) >= limit) {
            sections.add(nature to mutableListOf(i))
        } else last.second.add(i)
    }
    return sections.map { Section(it.first, it.second) }
}

/** A repeated pre-chorus looks like a chorus: a pause or the sung title tells them apart. */
private fun splitPre(lines: List<LyricLine>, sections: List<Section>, title: String): List<Section> =
    sections.flatMapIndexed { n, section ->
        if (section.nature != Nature.CHORUS) return@flatMapIndexed listOf(section)
        val members = section.lines
        val cut = preCut(lines, members, title)
        val next = sections.getOrNull(n + 1)
        val leadsToTitle = next?.nature == Nature.CHORUS && members.size <= MAX_PRE_LINES &&
            members.none { sings(lines[it], title) } && next.lines.any { sings(lines[it], title) }
        when {
            cut != null -> listOf(Section(Nature.PRE, members.take(cut)), Section(Nature.CHORUS, members.drop(cut)))
            leadsToTitle -> listOf(Section(Nature.PRE, members))
            else -> listOf(section)
        }
    }

/** Number of pre-chorus lines at the head of a repeated section, or null when it is all chorus. */
private fun preCut(lines: List<LyricLine>, members: List<Int>, title: String): Int? {
    val longest = minOf(MAX_PRE_LINES, members.size - MIN_CHORUS_LINES)
    val titled = members.indexOfFirst { sings(lines[it], title) }
    val paused = (1..longest).firstOrNull { gap(lines, members[it - 1], members[it]) >= PAUSE_MS }
    if (paused != null && (titled < 0 || titled >= paused)) return paused
    return titled.takeIf { it in MIN_CHORUS_LINES..longest }
}

/** Without a repeated pre-chorus, the last lines of a long enough verse lead to the first two choruses. */
private fun carvePre(sections: List<Section>, lines: List<LyricLine>): List<Section> {
    var choruses = 0
    var carved = false
    return sections.flatMapIndexed { n, section ->
        if (section.nature == Nature.CHORUS) choruses++
        val next = sections.getOrNull(n + 1)
        val leads = section.nature == Nature.VERSE && next?.nature == Nature.CHORUS &&
            gap(lines, section.lines.last(), next.lines.first()) < SILENCE_MS
        carved = leads && choruses < 2 && section.lines.size >= VERSE_LINES_FOR_PRE
        if (!carved) return@flatMapIndexed listOf(section)
        val count = minOf(CARVED_PRE_LINES, section.lines.size - 2)
        listOf(Section(Nature.VERSE, section.lines.dropLast(count)), Section(Nature.PRE, section.lines.takeLast(count)))
    }
}

/** Names each section from the number of choruses already heard. */
private fun label(sections: List<Section>): List<Block> {
    var heard = 0
    return sections.mapIndexed { n, section ->
        val previous = sections.getOrNull(n - 1)?.nature
        if (section.nature == Nature.CHORUS && previous != Nature.CHORUS) heard++
        val kind = when (section.nature) {
            Nature.CHORUS -> chorusKind(heard)
            Nature.PRE -> if (heard == 0) SolaraKind.PRE1 else SolaraKind.PRE2
            Nature.VERSE -> verseKind(heard, sections, n)
        }
        Block(kind, section.lines)
    }
}

private fun chorusKind(number: Int) = when (number) {
    1 -> SolaraKind.CHORUS1
    2 -> SolaraKind.CHORUS2
    else -> SolaraKind.CHORUS3
}

private fun verseKind(heard: Int, sections: List<Section>, n: Int): SolaraKind {
    val chorusAhead = sections.drop(n + 1).any { it.nature == Nature.CHORUS }
    return when {
        heard == 0 -> SolaraKind.VERSE1
        heard == 1 -> SolaraKind.VERSE2
        heard == 2 -> bridgeOrVerse(sections, n, chorusAhead)
        chorusAhead -> SolaraKind.VERSE3
        else -> SolaraKind.OUTRO
    }
}

/** After chorus 2: a lone block before chorus 3 is the bridge; the blocks following it are verse 3. */
private fun bridgeOrVerse(sections: List<Section>, n: Int, chorusAhead: Boolean): SolaraKind {
    if (!chorusAhead) return SolaraKind.VERSE3
    val earlierVerse = sections.take(n).asReversed()
        .takeWhile { it.nature != Nature.CHORUS }.any { it.nature == Nature.VERSE }
    return if (earlierVerse) SolaraKind.VERSE3 else SolaraKind.BRIDGE
}

/** Gives every block its time span, inserting the intro, the long silences and the outro. */
private fun assemble(lines: List<LyricLine>, blocks: List<Block>): List<SolaraPart> {
    val parts = mutableListOf<SolaraPart>()
    val first = lines[blocks.first().lines.first()].timeMs
    if (first > 0L) parts.add(SolaraPart(SolaraKind.INTRO, 0L, first))
    blocks.forEachIndexed { n, block ->
        val from = lines[block.lines.first()].timeMs
        val done = end(lines, block.lines.last())
        val next = blocks.getOrNull(n + 1)?.let { lines[it.lines.first()].timeMs }
        val silent = next != null && next - done >= SILENCE_MS
        val to = if (next == null || silent) done else next
        add(parts, SolaraPart(block.kind, from, to, block.lines))
        if (next != null && silent) parts.add(SolaraPart(SolaraKind.SILENCE, done, next))
    }
    add(parts, SolaraPart(SolaraKind.OUTRO, end(lines, blocks.last().lines.last()), Long.MAX_VALUE))
    return parts
}

/** Neighbours of the same kind are one part. */
private fun add(parts: MutableList<SolaraPart>, part: SolaraPart) {
    val last = parts.lastOrNull()
    if (last?.kind != part.kind) parts.add(part)
    else parts[parts.lastIndex] = last.copy(to = part.to, lines = last.lines + part.lines)
}
