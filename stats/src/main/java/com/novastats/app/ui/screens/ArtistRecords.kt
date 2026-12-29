package com.novastats.app.ui.screens

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.platform.LocalContext
import com.novastats.app.NovaStatsApp
import com.novastats.app.domain.Period
import com.novastats.app.domain.RecordCatalog
import com.novastats.app.domain.RecordCategory

/** The record rankings this artist currently tops, one line each; empty without statistics. */
@Composable
fun rememberArtistRecords(name: String): List<String> {
    val db = (LocalContext.current.applicationContext as? NovaStatsApp)?.database
    val records by produceState(emptyList<String>(), db, name) {
        value = if (db == null) emptyList() else runCatching {
            val artist = db.artistDao().findByNameNoCase(name) ?: return@runCatching emptyList<String>()
            db.recordDao().heldNumberOnes(RecordCategory.ARTIST.dbName, artist.artistId).mapNotNull { row ->
                val def = RecordCatalog.byId(row.recordType) ?: return@mapNotNull null
                val period = Period.entries.firstOrNull { it.dbName == row.periodType }
                "${def.emoji} ${def.title}" + (period?.let { " · ${it.frLabel}" } ?: "")
            }.distinct()
        }.getOrDefault(emptyList())
    }
    return records
}
