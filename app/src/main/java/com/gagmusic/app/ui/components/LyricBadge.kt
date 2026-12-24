package com.gagmusic.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.gagmusic.app.data.LocalData
import com.gagmusic.app.data.Track
import com.gagmusic.app.data.timingQuality
import com.gagmusic.app.ui.theme.LocalUniverse

/** Track id to "are its lyrics synchronised?"; a track without lyrics is absent. */
val LocalLyricBadges = compositionLocalOf<Map<String, Boolean>> { emptyMap() }

/** Parses timings, so call it away from the main thread. */
fun lyricBadges(tracks: List<Track>, data: LocalData): Map<String, Boolean> = buildMap {
    tracks.forEach { track ->
        val lyrics = data.lyrics[track.id]?.takeIf { it.original.isNotBlank() }
            ?: data.automaticLyrics[track.id]?.forTrack(track)
        if (lyrics != null) put(track.id, lyrics.timingQuality() >= 2)
    }
}

/** "Paroles" in front of the artist: filled when synchronised, outlined for plain text. */
@Composable
fun LyricBadge(trackId: String) {
    val synced = LocalLyricBadges.current[trackId] ?: return
    val universe = LocalUniverse.current
    val shape = RoundedCornerShape(4.dp)
    Text(
        "Paroles",
        Modifier.padding(end = 6.dp)
            .background(if (synced) universe.accent else universe.accent.copy(alpha = 0f), shape)
            .border(1.dp, universe.accent, shape)
            .padding(horizontal = 4.dp)
            .testTag("lyric_badge")
            .semantics { contentDescription = if (synced) "Paroles synchronisées" else "Paroles en texte" },
        color = if (synced) universe.background else universe.accent,
        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp, lineHeight = 14.sp, letterSpacing = 0.sp),
        maxLines = 1,
    )
}
