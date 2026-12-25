package com.novastats.app.data.db.dao

import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

data class HostListenRow(
    @androidx.room.ColumnInfo(name = "listened_ms") val listenedMs: Long,
    @ColumnInfo(name = "at") val at: Long,
    val title: String,
    @ColumnInfo(name = "raw_title") val rawTitle: String?,
    @ColumnInfo(name = "raw_artist") val rawArtist: String?,
    /** Every credited artist, separated by the unit separator (U+001F). */
    val artists: String?,
)

data class HostPhotoRow(val name: String, @ColumnInfo(name = "photo_url") val photoUrl: String)

/** Read-only views for the application that embeds Stats. No table, so no database migration. */
@Dao
interface HostDao {
    @Query(
        """
        SELECT s.started_at AS at, s.duration_listened_ms AS listened_ms, t.title AS title, s.raw_title AS raw_title, s.raw_artist AS raw_artist,
               IFNULL((SELECT GROUP_CONCAT(a.name, char(31)) FROM track_artists ta JOIN artists a ON a.artist_id = ta.artist_id
                       WHERE ta.track_id = s.track_id),
                      (SELECT name FROM artists WHERE artist_id = s.artist_id)) AS artists
        FROM scrobbles s JOIN tracks t ON t.track_id = s.track_id
        WHERE s.status = 'CONFIRMED'
        ORDER BY s.started_at
        """
    )
    fun listens(): Flow<List<HostListenRow>>

    @Query("SELECT name, photo_url FROM artists WHERE is_merged = 0 AND photo_url IS NOT NULL AND photo_url != ''")
    fun photos(): Flow<List<HostPhotoRow>>
}
