package com.novastats.app

import android.content.Context
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine

/** One listen Stats counts, described well enough for the host to find the matching song. */
data class HostListen(
    val at: Long,
    val title: String,
    val rawTitle: String?,
    val rawArtist: String?,
    val artists: List<String>,
    val listenedMs: Long = 0,
)

data class HostListening(val listens: List<HostListen>, val photos: List<Pair<String, String>>)

/** What the embedding application may read from Stats. It can never write through this. */
object HostStats {
    fun observe(context: Context): Flow<HostListening> {
        val dao = (context.applicationContext as NovaStatsApp).database.hostDao()
        return combine(dao.listens(), dao.photos()) { rows, photos ->
            HostListening(
                rows.map { HostListen(it.at, it.title, it.rawTitle, it.rawArtist, it.artists?.split('\u001F').orEmpty(), it.listenedMs) },
                photos.map { it.name to it.photoUrl },
            )
        }
    }
}
