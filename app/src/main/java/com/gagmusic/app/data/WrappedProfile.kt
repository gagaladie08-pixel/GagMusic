package com.gagmusic.app.data

import java.time.Instant
import java.time.ZoneId

/** A song of a ranking: how many times, and the day it happened when that matters. */
data class WrappedCount(val track: Track, val count: Int, val at: Long)

enum class ListenerStatus(val label: String, val why: String) {
    FAITHFUL("Le Fidèle", "Tes artistes préférés occupent l’essentiel de ton année."),
    EXPLORER("L’Explorateur", "Tu vas souvent vers des titres que tu n’avais pas encore joués."),
    OBSESSIVE("L’Obsessionnel", "Quand un titre te plaît, tu le répètes."),
    NIGHT_OWL("Le Noctambule", "Ta musique vit surtout la nuit."),
    CHAMELEON("Le Caméléon", "Tu passes d’un artiste à l’autre sans t’attacher à un seul."),
}

/** Lot 2, "Qui tu es". Skips are not recorded yet, so there is no "Zappeur" status. */
data class WrappedProfile(
    val status: ListenerStatus,
    /** Favourite song of each moment of the day that has listens. */
    val day: List<Pair<String, WrappedCount>>,
    val marathon: List<WrappedListen>,
    val marathonMinutes: Long,
    /** Most listens in a row, one entry per song, best first. */
    val loops: List<WrappedCount>,
    /** Most listens within one day, one entry per song, best first. */
    val obsessions: List<WrappedCount>,
) {
    companion object {
        private const val PAUSE_MS = 10 * 60_000L

        fun build(year: Int, events: List<ListenEvent>, tracks: Collection<Track>, zone: ZoneId = ZoneId.systemDefault()): WrappedProfile {
            val byId = tracks.associateBy { it.id }
            fun date(at: Long) = Instant.ofEpochMilli(at).atZone(zone)
            val heard = events.filter { date(it.at).year == year }.sortedBy { it.at }
                .mapNotNull { e -> byId[e.trackId]?.let { WrappedListen(it, e.at) } }
            fun best(counts: List<WrappedCount>) = counts.sortedWith(compareByDescending<WrappedCount> { it.count }.thenBy { it.at })
                .distinctBy { it.track.id }.take(5)

            // Runs of the same song, and sessions without a real pause.
            val runs = mutableListOf<MutableList<WrappedListen>>()
            val sessions = mutableListOf<MutableList<WrappedListen>>()
            for (listen in heard) {
                val last = sessions.lastOrNull()?.last()
                val paused = last == null || listen.at - last.at - last.track.durationMs > PAUSE_MS
                if (paused) sessions.add(mutableListOf(listen)) else sessions.last().add(listen)
                if (paused || last?.track?.id != listen.track.id) runs.add(mutableListOf(listen)) else runs.last().add(listen)
            }
            fun minutes(session: List<WrappedListen>) = session.sumOf { it.track.durationMs } / 60_000L
            val marathon = sessions.maxByOrNull { minutes(it) }.orEmpty()

            val loops = best(runs.filter { it.size > 1 }.map { WrappedCount(it.first().track, it.size, it.first().at) })
            val obsessions = best(
                heard.groupBy { it.track.id to date(it.at).toLocalDate() }.values
                    .map { WrappedCount(it.first().track, it.size, it.first().at) },
            )
            val day = listOf("Matin" to (5..11), "Après-midi" to (12..17), "Soir" to (18..21), "Nuit" to listOf(22, 23, 0, 1, 2, 3, 4))
                .mapNotNull { (name, hours) ->
                    val there = heard.filter { date(it.at).hour in hours }.groupBy { it.track.id }.values
                        .maxByOrNull { it.size } ?: return@mapNotNull null
                    name to WrappedCount(there.first().track, there.size, there.first().at)
                }
            return WrappedProfile(status(heard, obsessions, zone), day, marathon, minutes(marathon), loops, obsessions)
        }

        /** The first trait that clearly stands out wins; the order goes from the rarest to the most common. */
        private fun status(heard: List<WrappedListen>, obsessions: List<WrappedCount>, zone: ZoneId): ListenerStatus {
            if (heard.isEmpty()) return ListenerStatus.CHAMELEON
            val total = heard.size.toDouble()
            val night = heard.count { Instant.ofEpochMilli(it.at).atZone(zone).hour.let { h -> h >= 22 || h < 5 } } / total
            val artists = heard.groupingBy { it.track.artist }.eachCount().values.sortedDescending()
            val topShare = artists.take(3).sum() / total
            val distinct = heard.distinctBy { it.track.id }.size / total
            return when {
                night >= .35 -> ListenerStatus.NIGHT_OWL
                (obsessions.firstOrNull()?.count ?: 0) >= 10 -> ListenerStatus.OBSESSIVE
                distinct >= .5 -> ListenerStatus.EXPLORER
                topShare >= .5 && artists.size > 3 -> ListenerStatus.FAITHFUL
                else -> ListenerStatus.CHAMELEON
            }
        }
    }
}
