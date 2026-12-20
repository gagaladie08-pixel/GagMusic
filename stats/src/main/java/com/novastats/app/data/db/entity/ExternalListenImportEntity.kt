package com.novastats.app.data.db.entity

import androidx.room.ColumnInfo
import androidx.room.Entity

/** Idempotency record linking a durable GagMusic event to its imported NovaStats scrobble. */
@Entity(tableName = "external_listen_imports", primaryKeys = ["source_app", "source_event_id"])
data class ExternalListenImportEntity(
    @ColumnInfo(name = "source_app") val sourceApp: String,
    @ColumnInfo(name = "source_event_id") val sourceEventId: Long,
    @ColumnInfo(name = "scrobble_id") val scrobbleId: Long?,
    @ColumnInfo(name = "imported_at") val importedAt: Long,
)
