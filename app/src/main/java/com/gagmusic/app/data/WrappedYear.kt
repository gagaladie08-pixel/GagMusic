package com.gagmusic.app.data

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime

data class Ranked<T>(val item: T, val count: Int)
data class Climb(val artist: String, val from: Int, val to: Int, val song: Track)
data class Fall(val song: Track, val before: Int, val after: Int, val months: List<Int>)

/** Everything lots 3 to 6 read about one year. */
class WrappedYear(val year: Int, events: List<ListenEvent>, tracks: Collection<Track>, private val zone: ZoneId = ZoneId.systemDefault()) {
    private val byId = tracks.associateBy { it.id }
    val library: List<Track> = tracks.toList()
    fun date(at: Long): ZonedDateTime = Instant.ofEpochMilli(at).atZone(zone)
    val heard: List<WrappedListen> = events.filter { date(it.at).year == year }.sortedBy { it.at }
        .mapNotNull { e -> byId[e.trackId]?.let { WrappedListen(it, e.at) } }

    private fun <K> rank(list: List<WrappedListen>, key: (WrappedListen) -> K): List<Ranked<List<WrappedListen>>> =
        list.groupBy(key).values.sortedWith(compareByDescending<List<WrappedListen>> { it.size }.thenBy { it.first().at })
            .map { Ranked(it, it.size) }

    fun songs(list: List<WrappedListen> = heard) = rank(list) { it.track.id }.map { Ranked(it.item.first().track, it.count) }
    fun artists(list: List<WrappedListen> = heard) = rank(list) { it.track.artist }.map { Ranked(it.item.first().track.artist, it.count) }
    fun albums(list: List<WrappedListen> = heard) = rank(list.filter { it.track.album.isNotBlank() }) { it.track.albumId }.map { Ranked(it.item.first().track, it.count) }
    fun songOf(artist: String): Track = songs(heard.filter { it.track.artist == artist }).first().item

    fun playlists(all: List<LocalPlaylist>, list: List<WrappedListen> = heard): List<Ranked<LocalPlaylist>> =
        all.map { p -> val ids = p.trackIds.toSet(); Ranked(p, list.count { it.track.id in ids }) }
            .filter { it.count > 0 }.sortedByDescending { it.count }

    /** The listening year cut in two at the middle of its first and last listens. */
    private val halves = if (heard.isEmpty()) emptyList<WrappedListen>() to emptyList() else {
        val middle = (heard.first().at + heard.last().at) / 2
        heard.partition { it.at <= middle }
    }

    /** Artists who gained the most places from the first half, least surprising first. */
    fun twists(): List<Climb> {
        val early = artists(halves.first).map { it.item }
        return artists().take(20).mapIndexed { i, a ->
            val from = early.indexOf(a.item).let { if (it < 0) early.size + 1 else it + 1 }
            Climb(a.item, from, i + 1, songOf(a.item))
        }.filter { it.from > it.to }.sortedByDescending { it.from - it.to }.take(5).reversed()
    }

    /** Former favourites heard less in the second half, smallest drop first. */
    fun falls(): List<Fall> {
        val late = songs(halves.second).associate { it.item.id to it.count }
        return songs(halves.first).map { s ->
            val months = (1..12).map { m -> heard.count { it.track.id == s.item.id && date(it.at).monthValue == m } }
            Fall(s.item, s.count, late[s.item.id] ?: 0, months)
        }.filter { it.before > it.after }.sortedByDescending { it.before - it.after }.take(5).reversed()
    }

    fun days(): List<LocalDate> = heard.map { date(it.at).toLocalDate() }.distinct().reversed()
    fun topOfDay(day: LocalDate) = songs(heard.filter { date(it.at).toLocalDate() == day }).take(10).map { it.item }
    fun month(m: Int) = heard.filter { date(it.at).monthValue == m }
    fun forgotten(): List<Track> {
        val played = heard.map { it.track.id }.toSet()
        return library.filter { !it.id.startsWith("nova:") && it.id !in played }.shuffled(kotlin.random.Random(year)).take(5)
    }
}
