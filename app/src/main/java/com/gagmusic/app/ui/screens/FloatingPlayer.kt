package com.gagmusic.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.gagmusic.app.MainViewModel
import com.gagmusic.app.data.LrcParser
import com.gagmusic.app.data.LyricFix
import com.gagmusic.app.data.LyricTiming
import com.gagmusic.app.data.Track
import com.gagmusic.app.playback.PlayerPrefs
import com.gagmusic.app.ui.components.Artwork
import com.gagmusic.app.ui.components.lyricWindow
import com.gagmusic.app.ui.components.titleMarquee
import com.gagmusic.app.ui.theme.GagTheme
import com.gagmusic.app.ui.theme.LocalUniverse

/**
 * The small floating window: title on top, live lyrics (cover when there are none).
 * In picture-in-picture Android delivers no touches to the content, so the three
 * buttons are system actions there ([showControls] is false).
 */
@Composable
fun FloatingPlayer(vm: MainViewModel, showControls: Boolean) {
    val settings by vm.themes.state.collectAsStateWithLifecycle()
    val playback by vm.playback.collectAsStateWithLifecycle()
    val library by vm.repository.library.collectAsStateWithLifecycle()
    val data by vm.repository.data.collectAsStateWithLifecycle()
    val automatic by vm.automaticLyrics.state.collectAsStateWithLifecycle()
    val track = remember(library.tracks, playback.currentId) { library.tracks.firstOrNull { it.id == playback.currentId } }
    GagTheme(settings.universe, effects = false) {
        val t = LocalUniverse.current
        Column(
            Modifier.fillMaxSize().background(t.background).safeDrawingPadding().padding(6.dp).testTag("floating_player"),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(track?.title ?: "GagMusic", Modifier.titleMarquee(), style = MaterialTheme.typography.labelLarge, color = t.accent, maxLines = 1)
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                if (track != null) FloatingBody(track, playback.position, remember(track.id, data, automatic) { vm.lyricsFor(track.id) })
            }
            if (showControls) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                IconButton(vm::previous, Modifier.size(40.dp)) { Icon(Icons.Outlined.SkipPrevious, "Morceau précédent", tint = t.text) }
                IconButton(vm::toggle, Modifier.size(40.dp)) { Icon(if (playback.playing) Icons.Outlined.Pause else Icons.Outlined.PlayArrow, if (playback.playing) "Pause" else "Lecture", tint = t.text) }
                IconButton(vm::forward, Modifier.size(40.dp)) { Icon(Icons.Outlined.SkipNext, "Morceau suivant", tint = t.text) }
            }
        }
    }
}

@Composable
private fun FloatingBody(track: Track, position: Long, saved: com.gagmusic.app.data.SavedLyrics) {
    val t = LocalUniverse.current
    val context = LocalContext.current
    val prefs = remember { PlayerPrefs(context) }
    val delay = prefs.delay(track.id)
    val fix = prefs.fix(track.id)
    val timed = remember(saved.original, saved.originalTiming, fix) { LyricFix.of(saved.original, fix).apply(LyricTiming.decode(saved.original, saved.originalTiming)) }
    // Untimed lyrics cannot follow the song, so they fall back to the cover too.
    if (timed.isEmpty()) {
        Artwork(track.artwork, track.title, Modifier.fillMaxHeight().aspectRatio(1f, matchHeightConstraintsFirst = true))
        return
    }
    val window = lyricWindow(timed, LrcParser.activeIndex(timed, position - delay))
    BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
    // The 60 % window has room for the line before and larger text; the tiny one does not.
    val large = maxHeight > 260.dp
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        val previous = window.previous
        if (large && previous != null) Text(previous, Modifier.padding(bottom = 12.dp), style = MaterialTheme.typography.bodyLarge,
            color = t.text.copy(alpha = .5f), textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
        Text(window.current ?: "♪", style = if (large) MaterialTheme.typography.headlineSmall else MaterialTheme.typography.titleMedium, color = t.text,
            textAlign = TextAlign.Center, maxLines = 3, overflow = TextOverflow.Ellipsis)
        val next = window.next ?: if (window.current == null) timed.firstOrNull { it.text.isNotBlank() }?.text else null
        if (next != null) Text(next, Modifier.padding(top = if (large) 12.dp else 4.dp), style = if (large) MaterialTheme.typography.bodyLarge else MaterialTheme.typography.bodySmall,
            color = t.text.copy(alpha = .5f), textAlign = TextAlign.Center, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
    }
}
