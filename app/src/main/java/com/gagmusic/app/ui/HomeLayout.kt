package com.gagmusic.app.ui

import com.gagmusic.app.data.ListenEvent
import com.gagmusic.app.data.Track

/** The blocks of the home page, declared in their default order. */
enum class HomeSection(val label: String) {
    RESUME("Reprendre l’écoute"),
    LIBRARY("Bibliothèque et aléatoire"),
    RECENT("Écoutes récentes"),
    MIXES("Mixes"),
    PINNED("Éléments épinglés"),
    ADDED("Ajoutés récemment"),
    ARTIST("Artiste de la semaine"),
    REDISCOVER("À redécouvrir"),
}

/** Order and visibility chosen by the listener. A section added by a later version is appended. */
data class HomeLayout(val order: List<HomeSection> = HomeSection.entries.toList(), val hidden: Set<HomeSection> = emptySet()) {
    fun visible() = order.filterNot { it in hidden }
    fun toggle(section: HomeSection) = copy(hidden = if (section in hidden) hidden - section else hidden + section)
    fun move(section: HomeSection, step: Int): HomeLayout {
        val from = order.indexOf(section)
        val to = from + step
        if (from < 0 || to !in order.indices) return this
        return copy(order = order.toMutableList().apply { add(to, removeAt(from)) })
    }
    fun encodedOrder() = order.joinToString(",") { it.name }
    fun encodedHidden() = hidden.joinToString(",") { it.name }

    companion object {
        private fun sections(value: String?) = value.orEmpty().split(',').mapNotNull { name -> HomeSection.entries.firstOrNull { it.name == name } }
        fun decode(order: String?, hidden: String?) = HomeLayout((sections(order) + HomeSection.entries).distinct(), sections(hidden).toSet())
    }
}

/** The titles with the most validated listens over the last [days] days. */
fun mostPlayed(tracks: List<Track>, events: List<ListenEvent>, days: Long = 30, size: Int = 30, now: Long = System.currentTimeMillis()): List<Track> {
    val since = now - days * 86_400_000L
    val counts = events.filter { it.at >= since }.groupingBy { it.trackId }.eachCount()
    return tracks.filter { it.id in counts }.sortedByDescending { counts[it.id] }.take(size)
}
