package com.gagmusic.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.MyLocation
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.gagmusic.app.data.LyricLine
import com.gagmusic.app.enrichment.AutoLyricState
import com.gagmusic.app.enrichment.AutoLyricStatus
import com.gagmusic.app.ui.theme.LocalUniverse
import kotlin.math.abs

/** Padding lets the first and last rows reach the same center as all the other rows. */
private suspend fun LazyListState.centerLyric(index: Int) {
    if (layoutInfo.visibleItemsInfo.none { it.index == index }) scrollToItem(index)
    // Wait for wrapped text / the new active weight to be measured, then correct any rounding.
    repeat(2) {
        withFrameNanos { }
        val info = layoutInfo
        val row = info.visibleItemsInfo.firstOrNull { it.index == index } ?: return
        val delta = row.offset + row.size / 2f - (info.viewportStartOffset + info.viewportEndOffset) / 2f
        if (abs(delta) > 1f) animateScrollBy(delta)
    }
}

@Composable
internal fun LyricsBody(trackKey: String, text: String, timed: List<LyricLine>, active: Int, positionMs: Long,
                        playing: Boolean, automatic: AutoLyricState, modifier: Modifier = Modifier, onSeek: (Long) -> Unit) {
    LyricsBody(trackKey, text, timed, active, positionMs, playing, automatic, modifier, -1, true, onSeek)
}

/** [marked] outlines the line being edited; [followOnTap] false keeps the list still after a tap. */
@Composable
internal fun LyricsBody(trackKey: String, text: String, timed: List<LyricLine>, active: Int, positionMs: Long,
                        playing: Boolean, automatic: AutoLyricState, modifier: Modifier, marked: Int, followOnTap: Boolean, onSeek: (Long) -> Unit) {
    val list = rememberLazyListState()
    var follow by remember(trackKey, text) { mutableStateOf(true) }
    val dragged by list.interactionSource.collectIsDraggedAsState()
    LaunchedEffect(dragged) { if (dragged) follow = false }
    val universe = LocalUniverse.current
    val typography = MaterialTheme.typography.headlineSmall
    BoxWithConstraints(modifier.fillMaxWidth().testTag("lyrics_viewport")) {
        if (text.isBlank()) {
            Column(Modifier.fillMaxSize().padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                val loading = automatic.trackId == trackKey && automatic.status == AutoLyricStatus.LOADING
                if (loading) { CircularProgressIndicator(Modifier.size(28.dp)); Spacer(Modifier.height(18.dp)) }
                Text(if (loading) "Chargement des paroles…" else "Vos mots, votre musique", style = MaterialTheme.typography.titleLarge)
                Spacer(Modifier.height(12.dp))
                Text(if (automatic.trackId == trackKey && automatic.note.isNotBlank()) automatic.note else "Les recherches automatiques commencent dès qu’Internet est disponible. Les trois points permettent de choisir une autre version, d’importer un texte ou de traduire.", style = MaterialTheme.typography.bodyMedium)
            }
        } else {
            val height = maxHeight
            LaunchedEffect(trackKey, timed, active, follow, height, typography) {
                if (follow && timed.isNotEmpty()) list.centerLyric(active.coerceIn(0, timed.lastIndex))
            }
            LazyColumn(Modifier.fillMaxSize().testTag("lyrics_list"), state = list,
                contentPadding = PaddingValues(vertical = if (timed.isNotEmpty()) height / 2 else 24.dp)) {
                if (timed.isEmpty()) item { Text(text, style = typography, modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp)) }
                else itemsIndexed(timed, key = { index, _ -> index }) { index, line ->
                    val current = index == active
                    Box(Modifier.fillMaxWidth().testTag("lyric_line_$index").semantics { selected = current }
                        .background(if (index == marked) universe.accent.copy(alpha = .18f) else androidx.compose.ui.graphics.Color.Transparent)
                        .clickable { follow = followOnTap; onSeek(line.timeMs) }.padding(vertical = 12.dp)) {
                        KaraokeLine(line, current, positionMs, playing,
                            color = if (current && line.words.isEmpty()) universe.accent else universe.text.copy(alpha = if (current) .95f else .45f),
                            accent = universe.accent,
                            style = typography.copy(fontWeight = if (current) FontWeight.Bold else typography.fontWeight),
                            modifier = Modifier.fillMaxWidth().testTag("lyric_text_$index"))
                    }
                }
            }
            if (!follow && timed.isNotEmpty()) FilledTonalIconButton({ follow = true },
                Modifier.align(Alignment.BottomEnd).padding(8.dp).testTag("lyrics_recenter")) { Icon(Icons.Outlined.MyLocation, "Recentrer la ligne en cours") }
        }
    }
}
