package com.novastats.app

import androidx.room.withTransaction
import com.novastats.app.data.db.entity.ScrobbleEntity
import com.novastats.app.data.db.entity.ScrobbleStatus
import com.novastats.app.domain.ScrobbleRules
import com.novastats.app.service.AchievementNotifier
import com.novastats.app.service.EnrichmentWorker
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay

/** A song the host's player has just validated. */
data class HostPlay(
    val title: String,
    val artist: String,
    val album: String?,
    val durationMs: Long,
    val albumArtist: String?,
    val startedAt: Long,
    val validatedAt: Long,
)

/**
 * Stats' own recording of what the host's player really plays: a listen is written when validated,
 * then its listened time follows the player. Work runs on the application scope, so it survives the service.
 */
class HostRecorder(private val app: NovaStatsApp) {
    class Listen internal constructor(internal val id: CompletableDeferred<Long?>, internal val durationMs: Long)

    // Conflated: a burst of listens asks for one rebuild, and a running rebuild is never cancelled.
    private val rebuildRequests = Channel<Unit>(Channel.CONFLATED)

    init {
        app.launchIoTask {
            for (request in rebuildRequests) {
                delay(REBUILD_DEBOUNCE_MS)
                rebuildRequests.tryReceive()
                runCatching {
                    val news = app.rebuilder.rebuildAll(fullBillboard = false)
                    runCatching { AchievementNotifier.notify(app, news) }
                    EnrichmentWorker.enqueue(app)
                }
            }
        }
    }

    fun record(play: HostPlay, listenedMs: Long): Listen {
        val listen = Listen(CompletableDeferred(), play.durationMs)
        if (play.title.isBlank() || play.artist.isBlank()) {
            listen.id.complete(null)
            return listen
        }
        app.launchIoTask {
            val id = runCatching { insert(play, cap(listenedMs, play.durationMs)) }.getOrNull()
            listen.id.complete(id)
            rebuildRequests.trySend(Unit)
        }
        return listen
    }

    /** The listened time only grows, so updates may arrive in any order. */
    fun update(listen: Listen, listenedMs: Long, endedAt: Long? = null) {
        app.launchIoTask {
            val id = listen.id.await() ?: return@launchIoTask
            app.database.scrobbleDao().extendListen(id, cap(listenedMs, listen.durationMs), endedAt)
            if (endedAt != null) rebuildRequests.trySend(Unit)
        }
    }

    private fun cap(listenedMs: Long, durationMs: Long) =
        ScrobbleRules.capListened(listenedMs, durationMs.takeIf { it > 0L })

    private suspend fun insert(play: HostPlay, listenedMs: Long): Long? = app.database.withTransaction {
        val resolved = app.library.resolve(
            rawTitleIn = play.title,
            rawArtistsIn = play.artist,
            rawAlbumIn = play.album,
            durationMs = play.durationMs.takeIf { it > 0L },
            albumArtist = play.albumArtist,
            useReaderAlbum = true,
        )
        val scrobbles = app.database.scrobbleDao()
        val id = scrobbles.insert(
            ScrobbleEntity(
                trackId = resolved.trackId,
                artistId = resolved.primaryArtistId,
                albumId = resolved.albumIdAt(play.startedAt),
                startedAt = play.startedAt,
                validatedAt = play.validatedAt,
                durationListenedMs = listenedMs,
                sourceApp = HOST_APP,
                detectionSource = "MEDIA_SESSION",
                confidenceScore = 100,
                status = ScrobbleStatus.CONFIRMED,
                rawTitle = play.title,
                rawArtist = play.artist,
                rawAlbum = play.album,
            )
        )
        if (id > 0L) id else scrobbles.findByTrackAndStart(resolved.trackId, play.startedAt)?.scrobbleId
    }

    private companion object {
        const val HOST_APP = "com.gagmusic.app"
        const val REBUILD_DEBOUNCE_MS = 3_000L
    }
}
