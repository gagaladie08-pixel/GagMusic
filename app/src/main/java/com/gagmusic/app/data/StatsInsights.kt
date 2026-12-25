package com.gagmusic.app.data

import com.novastats.app.HostListen
import com.novastats.app.HostListening
import com.novastats.app.domain.Dates
import com.novastats.app.domain.Period
import com.novastats.app.domain.TitleNormalizer
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** The periods offered on artists, cut exactly the way the Stats tab cuts them. */
enum class PlayPeriod(val label: String, internal val stats: Period) {
    WEEK("Semaine", Period.WEEKLY),
    MONTH("Mois", Period.MONTHLY),
    YEAR("Année", Period.YEARLY),
    ALL("Tout", Period.GLOBAL),
}

/**
 * The Stats tab's listening history, translated to GagMusic's songs.
 *
 * Artist figures come from every listen Stats knows, so they read the same on both sides. Song figures can
 * only concern songs that are in the library: a listen of a song that is no longer there matches nothing.
 */
class StatsInsights(
    /** Matched listens in GagMusic's own shape, for the smart playlists. */
    val events: List<ListenEvent>,
    private val artistTimes: Map<String, List<Long>>,
    private val photos: Map<String, String>,
    /** Every listen Stats knows, for the Wrapped; [outside] describes the songs that have no file here. */
    val history: List<ListenEvent> = events,
    val outside: List<Track> = emptyList(),
    private val listenedByYear: Map<Int, Long> = emptyMap(),
) {
    fun listenedMs(year: Int): Long = listenedByYear[year] ?: 0L

    /** The Stats photograph of an artist, or null: GagMusic then shows initials. */
    fun photo(artist: String): String? = photos[key(artist)]

    fun artistPlays(artist: String, period: PlayPeriod, today: LocalDate = LocalDate.now()): Int {
        val times = artistTimes[key(artist)] ?: return 0
        if (period == PlayPeriod.ALL) return times.size
        val range = Dates.statsRangeFor(period.stats, today)
        return times.count { it in range.fromMs..range.toMs }
    }

    fun trackPlays(period: PlayPeriod, today: LocalDate = LocalDate.now()): Map<String, Int> {
        val range = if (period == PlayPeriod.ALL) null else Dates.statsRangeFor(period.stats, today)
        return events.asSequence()
            .filter { range == null || it.at in range.fromMs..range.toMs }
            .groupingBy { it.trackId }.eachCount()
    }

    companion object {
        fun key(name: String): String = TitleNormalizer.normalizeKey(name)

        private fun pair(title: String, artist: String) = key(title) + "\u001F" + key(artist)

        private fun cleanTitle(title: String) = key(TitleNormalizer.normalizeTitle(title).title)

        private fun artistKeys(track: Track): Set<String> = buildSet {
            add(key(track.artist))
            TitleNormalizer.splitArtists(track.artist).forEach { add(key(it)) }
            TitleNormalizer.normalizeTitle(track.title).featuredArtists.forEach { add(key(it)) }
        }

        fun build(listening: HostListening, tracks: Collection<Track>, zone: ZoneId = ZoneId.systemDefault()): StatsInsights {
            // A fixed order, so that two copies of one song always resolve to the same file.
            val ordered = tracks.sortedBy { it.id }
            val exact = HashMap<String, String>()
            val byTitle = HashMap<String, MutableList<Pair<String, Set<String>>>>()
            val byCleanTitle = HashMap<String, MutableList<Pair<String, Set<String>>>>()
            ordered.forEach { track ->
                exact.putIfAbsent(pair(track.title, track.artist), track.id)
                val entry = track.id to artistKeys(track)
                byTitle.getOrPut(key(track.title)) { mutableListOf() }.add(entry)
                byCleanTitle.getOrPut(cleanTitle(track.title)) { mutableListOf() }.add(entry)
            }
            val resolved = HashMap<HostListen, String>()
            fun match(listen: HostListen): String? {
                // 1. The very strings GagMusic handed over. 2. The same title, one artist in common.
                // 3. The same title once "feat." and version notes are set aside.
                if (listen.rawTitle != null && listen.rawArtist != null) exact[pair(listen.rawTitle!!, listen.rawArtist!!)]?.let { return it }
                val artists = buildSet {
                    listen.artists.forEach { add(key(it)) }
                    listen.rawArtist?.let { raw -> TitleNormalizer.splitArtists(raw).forEach { add(key(it)) } }
                }
                fun among(candidates: List<Pair<String, Set<String>>>?) =
                    candidates?.firstOrNull { (_, keys) -> keys.any { it in artists } }?.first
                return among(byTitle[key(listen.rawTitle ?: listen.title)])
                    ?: among(byTitle[key(listen.title)])
                    ?: among(byCleanTitle[cleanTitle(listen.title)])
            }
            val events = ArrayList<ListenEvent>(listening.listens.size)
            val artistTimes = HashMap<String, MutableList<Long>>()
            val history = ArrayList<ListenEvent>(listening.listens.size)
            val outside = LinkedHashMap<String, Track>()
            val listenedByYear = HashMap<Int, Long>()
            listening.listens.forEach { listen ->
                listen.artists.map(::key).distinct().forEach { artistTimes.getOrPut(it) { mutableListOf() }.add(listen.at) }
                // One song is looked up once, however many times it was played.
                val lookup = listen.copy(at = 0L, listenedMs = 0L)
                val id = resolved.getOrPut(lookup) { match(listen).orEmpty() }
                val moment = Instant.ofEpochMilli(listen.at).atZone(zone)
                listenedByYear.merge(moment.year, listen.listenedMs, Long::plus)
                fun event(trackId: String) = ListenEvent(history.size + 1L, trackId, listen.at, zone.id, moment.toLocalDate().toString(), moment.hour)
                if (id.isNotEmpty()) {
                    events.add(event(id))
                    history.add(event(id))
                } else {
                    val artist = listen.rawArtist ?: listen.artists.joinToString(", ")
                    val key = "nova:" + pair(listen.title, artist)
                    outside.getOrPut(key) {
                        Track(key, listen.title, artist, "", key.hashCode().toLong(), key(artist), listen.listenedMs, 0L, 0, 0, "", 0L, "")
                    }
                    history.add(event(key))
                }
            }
            val photos = HashMap<String, String>()
            listening.photos.forEach { (name, url) -> photos.putIfAbsent(key(name), url) }
            return StatsInsights(events, artistTimes, photos, history, outside.values.toList(), listenedByYear)
        }
    }
}
