package com.gagmusic.app.data

import java.time.Instant
import java.time.ZoneId

/** A listen shown in the Wrapped: the song and when it was heard. */
data class WrappedListen(val track: Track, val at: Long)

/** The opening chapters of a year, computed once from the listening history. */
data class WrappedStory(
    val year: Int,
    val trailer: List<Track>,
    val intro: WrappedListen?,
    /** First listen of each month, keyed 1..12; a month without listening has no entry. */
    val doors: Map<Int, WrappedListen>,
    /** Sum of the lengths of the songs listened to: an estimate, skipped endings included. */
    val minutes: Long,
    val listens: Int,
    val milestones: List<Pair<Int, WrappedListen>>,
    /** True when [minutes] is the time Nova Stats measured. */
    val measured: Boolean = false,
) {
    companion object {
        fun build(year: Int, events: List<ListenEvent>, tracks: Collection<Track>, zone: ZoneId = ZoneId.systemDefault()): WrappedStory {
            val byId = tracks.associateBy { it.id }
            fun date(at: Long) = Instant.ofEpochMilli(at).atZone(zone)
            val ofYear = events.asSequence().filter { date(it.at).year == year }.sortedBy { it.at }.toList()
            // A song that has left the library cannot be shown, but its listen still counts in the rank.
            val heard = ofYear.mapNotNull { e -> byId[e.trackId]?.let { WrappedListen(it, e.at) } }
            val doors = heard.groupBy { date(it.at).monthValue }.mapValues { it.value.first() }
            val ranked = heard.groupingBy { it.track.id }.eachCount().entries
                .sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key })
                .mapNotNull { byId[it.key] }
            // The trailer must not give the top five away; a small library falls back on what there is.
            val trailer = ranked.drop(5).take(10).ifEmpty { ranked.take(10) }.shuffled(kotlin.random.Random(year))
            val marks = listOf(100, 500) + (1000..ofYear.size step 1000)
            val milestones = marks.filter { it <= ofYear.size }.mapNotNull { n ->
                val e = ofYear[n - 1]
                byId[e.trackId]?.let { n to WrappedListen(it, e.at) }
            }
            return WrappedStory(
                year, trailer, heard.firstOrNull(), doors,
                ofYear.sumOf { byId[it.trackId]?.durationMs ?: 0L } / 60_000L, ofYear.size, milestones,
            )
        }
    }
}
