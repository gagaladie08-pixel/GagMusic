package com.novastats.app.data.db.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.novastats.app.data.db.entity.ExternalListenImportEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface ExternalListenImportDao {
    @Query("SELECT COUNT(*) FROM external_listen_imports WHERE source_app = :sourceApp")
    suspend fun count(sourceApp: String): Int

    @Query("SELECT EXISTS(SELECT 1 FROM external_listen_imports WHERE source_app = :sourceApp AND source_event_id = :eventId)")
    suspend fun isImported(sourceApp: String, eventId: Long): Boolean

    @Query("SELECT COALESCE(MAX(source_event_id), 0) FROM external_listen_imports WHERE source_app = :sourceApp")
    fun highestImportedEventIdFlow(sourceApp: String): Flow<Long>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(event: ExternalListenImportEntity): Long
}
