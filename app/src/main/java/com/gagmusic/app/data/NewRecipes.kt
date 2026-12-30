package com.gagmusic.app.data

import java.time.Instant
import java.time.temporal.ChronoUnit
import kotlin.random.Random

/** Passerelle, Odyssée Nova et Caméléon. */

private fun SmartLibrary.ageOf(event: ListenEvent) =
    ChronoUnit.DAYS.between(Instant.ofEpochMilli(event.at).atZone(zone).toLocalDate(), today)

private fun SmartLibrary.peopleOf(track: Track): List<String> =
    Constellation.peopleOf(track, choices).distinct().filter { it.isNotBlank() && it !in NOT_A_PERSON }

fun SmartLibrary.leadArtist(track: Track): String = peopleOf(track).firstOrNull() ?: track.artistKey

/** Ages of the listens seen from the day the current period of 10 days opened; null before [days] of data. */
private fun SmartLibrary.periodAges(days: Int): Pair<Long, Map<String, List<Long>>>? {
    val oldest = events.maxOfOrNull { ageOf(it) } ?: return null
    val opening = days - 1L
    if (oldest < opening) return null
    val offset = (oldest - opening) % 10
    return (oldest - opening) / 10 to events.groupBy({ it.trackId }, { ageOf(it) - offset })
        .mapValues { (_, ages) -> ages.filter { it >= 1 } }
}

// ---- Odyssée Nova ----

fun odyssey(all: List<Track>, library: SmartLibrary, finale: String = ""): List<Track> {
    val (period, ages) = library.periodAges(30) ?: return emptyList()
    fun total(t: Track) = ages[t.id].orEmpty().size
    fun month(t: Track) = ages[t.id].orEmpty().count { it <= 30 }
    val top = all.groupBy { library.leadArtist(it) }.mapValues { (_, l) -> l.sumOf { month(it) } }
        .filterValues { it > 0 }.entries.sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key })
        .take(15).map { it.key }
    val taken = mutableSetOf<String>()
    val perArtist = mutableMapOf<String, Int>()
    fun pick(pool: List<Track>, onePerArtist: Boolean = false): List<Track> {
        val act = mutableListOf<Track>()
        for (track in pool) {
            if (act.size >= 5) break
            val artist = library.leadArtist(track)
            if (track.id in taken || (perArtist[artist] ?: 0) >= 2) continue
            if (onePerArtist && act.any { library.leadArtist(it) == artist }) continue
            act.add(track); taken.add(track.id); perArtist[artist] = (perArtist[artist] ?: 0) + 1
        }
        return act
    }
    // The chosen conclusion is reserved first, so no earlier act can take it.
    val chosen = all.firstOrNull { it.id == finale }
    if (chosen != null) { taken.add(chosen.id); perArtist.merge(library.leadArtist(chosen), 1, Int::plus) }
    val peak = pick(all.filter { month(it) >= 15 }.sortedWith(
        compareByDescending<Track> { it.id in library.favourites }.thenByDescending { month(it) }.thenBy { it.id }))
        .sortedBy { month(it) }
    // One title per artist in the prologue, which leaves a place for that artist in the finale.
    val prologue = pick(all.filter { t -> month(t) >= 10 && ages[t.id].orEmpty().filter { it <= 30 }.distinct().size >= 5 }
        .sortedWith(compareByDescending<Track> { month(it) }.thenBy { it.id }), onePerArtist = true)
    val rise = pick(all.filter { total(it) < 3 && library.leadArtist(it) in top }
        .sortedWith(compareBy<Track>({ top.indexOf(library.leadArtist(it)) }, { total(it) }, { it.id })))
    val detour = pick(all.filter { total(it) < 3 && library.leadArtist(it) !in top }
        .sortedBy { it.id }.shuffled(Random(period)))
    val openers = prologue.map { library.leadArtist(it) }.toSet()
    val back = pick(all.filter { t -> library.leadArtist(t) in openers && total(t) >= 10 && ages[t.id].orEmpty().min() > 15 }
        .sortedWith(compareByDescending<Track> { total(it) }.thenBy { it.id }))
    val end = (back.take(if (chosen == null) 5 else 4).sortedBy { total(it) }) + listOfNotNull(chosen)
    val acts = listOf(prologue, rise, detour, peak, end)
    return if (acts.all { it.size >= 3 }) acts.flatten() else emptyList()
}

// ---- Caméléon ----

/** One reaction: [liked], scope "T" (title) or "A" (artist), and the day it was given. */
data class Reaction(val liked: Boolean, val scope: String, val key: String, val day: Long)

fun decodeReactions(raw: String): List<Reaction> = raw.split('\n').mapNotNull { line ->
    val p = line.split('\t')
    if (p.size != 4) null else p[3].toLongOrNull()?.let { Reaction(p[0] == "+", p[1], p[2], it) }
}

fun encodeReactions(list: List<Reaction>): String =
    list.joinToString("\n") { "${if (it.liked) "+" else "-"}\t${it.scope}\t${it.key}\t${it.day}" }

/** For one target: the latest sign wins; strength is how many times in a row. Two "less" are permanent. */
private fun verdicts(reactions: List<Reaction>, today: Long): Map<Pair<String, String>, Pair<Boolean, Int>> =
    reactions.groupBy { it.scope to it.key }.mapNotNull { (target, list) ->
        val last = list.last()
        val run = list.takeLastWhile { it.liked == last.liked }
        val permanent = !last.liked && run.size >= 2
        val strength = if (permanent) 2 else run.count { today - it.day < 30 }
        if (strength == 0) null else target to (last.liked to strength)
    }.toMap()

/** The list before any reaction: 3 listens in 30 days, 2 per artist, 25 titles. */
fun chameleonBase(all: List<Track>, library: SmartLibrary): List<Track> {
    val (_, ages) = library.periodAges(15) ?: return emptyList()
    fun month(t: Track) = ages[t.id].orEmpty().count { it <= 30 }
    val used = mutableMapOf<String, Int>()
    return all.filter { month(it) >= 3 }.sortedWith(compareByDescending<Track> { month(it) }.thenBy { it.id })
        .filter { used.merge(library.leadArtist(it), 1, Int::plus)!! <= 2 }.take(25)
}

fun chameleon(all: List<Track>, library: SmartLibrary, raw: String): List<Track> {
    val base = chameleonBase(all, library)
    if (base.size < 10) return emptyList()
    val verdict = verdicts(decodeReactions(raw), library.today.toEpochDay())
    fun title(t: Track) = verdict["T" to t.id]
    fun artist(t: Track) = verdict["A" to library.leadArtist(t)]
    fun cap(t: Track) = artist(t).let { v ->
        when { v == null -> 2; v.first -> minOf(5, 2 + 2 * v.second); v.second == 1 -> 1; else -> 0 }
    }
    val plays = library.events.groupingBy { it.trackId }.eachCount()
    val liked = all.filter { title(it)?.first == true }
    val boosted = all.filter { artist(it)?.first == true }.sortedByDescending { plays[it.id] ?: 0 }
    val used = mutableMapOf<String, Int>()
    // Liked titles, then liked artists, then the base: the title always beats the artist.
    return (liked + boosted + base).distinctBy { it.id }.filter { t ->
        val who = library.leadArtist(t)
        val keep = title(t)?.first == true || (title(t)?.first != false && (used[who] ?: 0) < cap(t))
        if (keep) used.merge(who, 1, Int::plus)
        keep
    }.take(25)
}

// ---- Passerelle ----

data class Passage(val tracks: List<Track>, val links: List<String>)

/** Paths of 5 to 10 titles, shortest first, 2 titles per artist at most; feats are tried first. */
private fun paths(all: List<Track>, library: SmartLibrary, from: Track, to: Track, wanted: Int): List<List<Track>> {
    val people = all.associate { it.id to library.peopleOf(it).toSet() }
    val byPerson = mutableMapOf<String, MutableList<Track>>()
    all.forEach { t -> people.getValue(t.id).forEach { byPerson.getOrPut(it) { mutableListOf() }.add(t) } }
    val next = HashMap<String, List<Track>>()
    fun neighbours(t: Track) = next.getOrPut(t.id) {
        people.getValue(t.id).flatMap { byPerson[it].orEmpty() }.distinctBy { it.id }.filter { it.id != t.id }
            .sortedWith(compareBy<Track>({ if (people.getValue(it.id).size > 1) 0 else 1 }, { it.id }))
    }
    val found = mutableListOf<List<Track>>()
    var budget = 30_000
    val path = mutableListOf(from)
    val used = mutableMapOf(library.leadArtist(from) to 1)
    fun walk(length: Int) {
        for (t in neighbours(path.last())) {
            if (found.size >= wanted || budget-- <= 0) return
            val who = library.leadArtist(t)
            if ((used[who] ?: 0) >= 2 || path.any { it.id == t.id }) continue
            if ((t.id == to.id) != (path.size == length - 1)) continue
            path.add(t); used[who] = (used[who] ?: 0) + 1
            if (t.id == to.id) found.add(path.toList()) else walk(length)
            path.removeAt(path.lastIndex); used[who] = used.getValue(who) - 1
        }
    }
    for (length in 5..10) walk(length)
    return found
}

private fun links(tracks: List<Track>, library: SmartLibrary): List<String> = tracks.zipWithNext { a, b ->
    val shared = library.peopleOf(a).intersect(library.peopleOf(b).toSet()).firstOrNull().orEmpty()
    val feat = library.peopleOf(a).size > 1 || library.peopleOf(b).size > 1
    "${a.title} → ${b.title} : ${if (feat) "feat" else "même artiste"} ($shared)"
}

/** Blank ids mean "Surprends-moi". [turn] is the "Autre chemin" counter. */
fun passage(all: List<Track>, library: SmartLibrary, fromId: String = "", toId: String = "", turn: Int = 0): Passage {
    fun result(list: List<Track>) = Passage(list, links(list, library))
    if (fromId.isNotBlank() && toId.isNotBlank()) {
        val from = all.firstOrNull { it.id == fromId } ?: return result(emptyList())
        val to = all.firstOrNull { it.id == toId } ?: return result(emptyList())
        val found = paths(all, library, from, to, turn + 1)
        return result(if (found.isEmpty()) emptyList() else found[turn % found.size])
    }
    val history = library.events.groupBy { it.trackId }
    val targets = all.filter { t -> history[t.id].orEmpty().let { e -> e.size >= 5 && e.minOf { library.ageOf(it) } >= 30 } }
        .sortedBy { it.id }
    val starts = all.filter { history[it.id].orEmpty().any { e -> library.ageOf(e) < 30 } }
        .sortedByDescending { history.getValue(it.id).size }.take(3)
    for (i in 0 until minOf(targets.size, 5)) {
        val to = targets[(turn + i) % targets.size]
        for (from in starts) paths(all, library, from, to, 1).firstOrNull()?.let { return result(it) }
    }
    return result(emptyList())
}
