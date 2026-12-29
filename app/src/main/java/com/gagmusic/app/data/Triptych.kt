package com.gagmusic.app.data

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit

/**
 * Triptyque: for one artist, yesterday's passion, today's title and tomorrow's discovery.
 *
 * The past is replayed one day at a time from the listens, so nothing has to be stored.
 * Days are numbers: 0 is today, -1 yesterday. Only finished days are judged.
 */
const val TRIPTYCH_PASSION = 25
const val TRIPTYCH_PASSION_DAYS = 14L
const val TRIPTYCH_SILENCE = 8L
const val TRIPTYCH_WINDOW = 5L
const val TRIPTYCH_TODAY_TOTAL = 10
const val TRIPTYCH_TOMORROW_MAX = 1
const val TRIPTYCH_AGE = 10L
const val TRIPTYCH_ARTISTS = 5
const val TRIPTYCH_RETURN = 2

private class Panel(var track: Track, var since: Long, var done: Boolean = false)

private class Trio(val entered: Long, val past: Panel, val now: Panel, val next: Panel)

private class History(private val days: Map<String, Map<Long, Int>>) {
    fun on(track: Track, day: Long) = days[track.id]?.get(day) ?: 0
    fun between(track: Track, from: Long, to: Long) =
        days[track.id].orEmpty().entries.fold(0) { total, entry -> if (entry.key in from..to) total + entry.value else total }

    /** For each track, the best fortnight reached by each day it was heard; computed once. */
    private val peaks = mutableMapOf<String, java.util.TreeMap<Long, Int>>()

    private fun peaksOf(id: String) = peaks.getOrPut(id) {
        val played = days[id].orEmpty().toSortedMap()
        val order = played.keys.toList()
        val out = java.util.TreeMap<Long, Int>()
        var start = 0
        var total = 0
        var best = 0
        for (day in order) {
            total += played.getValue(day)
            while (day - order[start] >= TRIPTYCH_PASSION_DAYS) total -= played.getValue(order[start++])
            best = maxOf(best, total)
            out[day] = best
        }
        out
    }

    /** The strongest fortnight that had ended by [day], or 0 when it never made a passion. */
    fun passion(track: Track, day: Long): Int {
        val best = peaksOf(track.id).floorEntry(day)?.value ?: 0
        return if (best >= TRIPTYCH_PASSION) best else 0
    }

    /** A passion, then nothing from [from] minus eight days up to [to]. */
    fun abandoned(track: Track, from: Long, to: Long) =
        passion(track, from - TRIPTYCH_SILENCE - 1) > 0 && between(track, from - TRIPTYCH_SILENCE, to) == 0

    fun everyDay(track: Track, from: Long, atLeast: Int) =
        (from until from + TRIPTYCH_WINDOW).all { on(track, it) >= atLeast }
}

/** The titles that can be "today" over the five days before [day], the most played first. */
private fun History.moment(titles: List<Track>, day: Long): List<Track> {
    val from = day - TRIPTYCH_WINDOW
    return titles.filter { everyDay(it, from, 1) && between(it, from, day - 1) >= TRIPTYCH_TODAY_TOTAL }
        .sortedWith(compareByDescending<Track> { between(it, from, day - 1) }.thenBy { it.title }.thenBy { it.id })
}

private fun History.enter(titles: List<Track>, day: Long): Trio? {
    val from = day - TRIPTYCH_WINDOW
    for (now in moment(titles, day)) {
        val past = titles.filter { it.id != now.id && abandoned(it, from, day - 1) }
            .maxByOrNull { passion(it, from - TRIPTYCH_SILENCE - 1) } ?: continue
        val next = titles.filter { it.id != now.id && it.id != past.id }
            .filter { between(it, Long.MIN_VALUE, day - 1) <= TRIPTYCH_TOMORROW_MAX }
            .minByOrNull { between(it, Long.MIN_VALUE, day - 1) } ?: continue
        return Trio(day, Panel(past, day), Panel(now, day), Panel(next, day))
    }
    return null
}

/** Morning of [day]: what the five finished days change. True when the artist leaves. */
private fun History.review(trio: Trio, titles: List<Track>, day: Long): Boolean {
    val from = day - TRIPTYCH_WINDOW
    if (from >= trio.entered) {
        if (everyDay(trio.past.track, from, TRIPTYCH_RETURN)) trio.past.done = true
        if (between(trio.now.track, from, day - 1) == 0) trio.now.done = true
        if (everyDay(trio.next.track, from, TRIPTYCH_RETURN)) trio.next.done = true
        if (trio.past.done && trio.now.done && trio.next.done) return true
    }
    val shown = setOf(trio.past.track.id, trio.now.track.id, trio.next.track.id)
    val others = titles.filter { it.id !in shown }
    // A title keeps its place at least ten days. "Tomorrow" is never replaced for being heard.
    if (day - trio.now.since >= TRIPTYCH_AGE) {
        val better = moment(others, day).firstOrNull {
            between(it, from, day - 1) > between(trio.now.track, from, day - 1)
        }
        if (better != null) {
            trio.now.track = better
            trio.now.since = day
            trio.now.done = false
        }
    }
    if (day - trio.past.since >= TRIPTYCH_AGE) {
        val current = passion(trio.past.track, day - 1)
        val stronger = others.filter { it.id != trio.now.track.id && abandoned(it, day, day - 1) }
            .filter { passion(it, day - 1) > current }
            .maxByOrNull { passion(it, day - 1) }
        if (stronger != null) {
            trio.past.track = stronger
            trio.past.since = day
            trio.past.done = false
        }
    }
    return false
}

/** The trios on show today, each as yesterday, today, tomorrow. */
fun triptychs(
    tracks: List<Track>,
    events: List<ListenEvent>,
    today: LocalDate,
    zone: ZoneId,
    choices: CatalogChoices,
): List<List<Track>> {
    val days = mutableMapOf<String, MutableMap<Long, Int>>()
    for (event in events) {
        val day = -ChronoUnit.DAYS.between(Instant.ofEpochMilli(event.at).atZone(zone).toLocalDate(), today)
        val played = days.getOrPut(event.trackId) { mutableMapOf() }
        played[day] = (played[day] ?: 0) + 1
    }
    val history = History(days)
    // Only an artist with a passion somewhere can ever enter.
    val artists = tracks
        .groupBy { Constellation.peopleOf(it, choices).firstOrNull()?.artistNameKey() ?: it.artistKey }
        .filter { (name, titles) ->
            name.isNotBlank() && name !in NOT_A_PERSON && titles.size >= 3 && titles.any { history.passion(it, 0) > 0 }
        }
    if (artists.isEmpty()) return emptyList()
    val first = days.values.flatMap { it.keys }.minOrNull() ?: return emptyList()
    val shown = linkedMapOf<String, Trio>()
    for (day in first..0L) {
        val leaving = shown.filter { history.review(it.value, artists.getValue(it.key), day) }.keys
        leaving.toList().forEach { shown.remove(it) }
        if (shown.size >= TRIPTYCH_ARTISTS) continue
        val coming = artists.filterKeys { it !in shown && it !in leaving }
            .mapNotNull { (name, titles) -> history.enter(titles, day)?.let { name to it } }
            .sortedByDescending { history.between(it.second.now.track, day - TRIPTYCH_WINDOW, day - 1) }
        for ((name, trio) in coming) if (shown.size < TRIPTYCH_ARTISTS) shown[name] = trio
    }
    return shown.values.map { listOf(it.past.track, it.now.track, it.next.track) }
}
