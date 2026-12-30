@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class, androidx.compose.foundation.ExperimentalFoundationApi::class)

package com.gagmusic.app.ui.components

import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.combinedClickable
import com.gagmusic.app.PlaybackUi
import com.gagmusic.app.data.durationLabel
import com.gagmusic.app.playback.RepeatMode
import com.gagmusic.app.playback.repeatTimesLabel
import com.gagmusic.app.ui.theme.LocalUniverse

/** Playback controls keep their touch targets; optional content yields space, never these buttons. */
@Composable
internal fun PlayerTransport(playback: PlaybackUi, compactHeight: Boolean = false,
                             onSeek: (Long) -> Unit, onToggle: () -> Unit, onPrevious: () -> Unit,
                             onNext: () -> Unit, onRepeat: () -> Unit, onQueue: () -> Unit,
                             onRepeatTimes: () -> Unit = {},
                             /** False leaves only the play button and a read-only timeline (a Listening Party guest). */
                             commands: Boolean = true,
                             showsPause: Boolean = playback.playing) {
    var seek by remember(playback.currentId) { mutableStateOf<Float?>(null) }
    BoxWithConstraints(Modifier.fillMaxWidth().testTag("player_transport")) {
        val availableWidth = maxWidth
        val compact = compactHeight || maxWidth < 320.dp
        val playSize = if (compact) 56.dp else 68.dp
        val skipSize = if (compact) 48.dp else 52.dp
        val separateExtras = maxWidth < 96.dp + skipSize * 2 + playSize
        val compactTimeline = compactHeight || LocalDensity.current.fontScale > 1.3f
        val value = seek ?: playback.position.toFloat().coerceIn(0f, playback.duration.toFloat().coerceAtLeast(1f))
        val slider: @Composable (Modifier) -> Unit = { modifier ->
            Slider(value = value, onValueChange = { seek = it }, onValueChangeFinished = { seek?.let { onSeek(it.toLong()) }; seek = null },
                valueRange = 0f..playback.duration.toFloat().coerceAtLeast(1f), enabled = commands && playback.duration > 0,
                modifier = modifier.testTag("player_seek"),
                thumb = { ThemedThumb() },
                track = { ThemedTrack(if (playback.duration > 0) value / playback.duration else 0f) })
        }
        Column(Modifier.fillMaxWidth()) {
            if (compactTimeline) Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(durationLabel(value.toLong()), Modifier.widthIn(max = availableWidth / 4), style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                slider(Modifier.weight(1f).padding(horizontal = 4.dp))
                Text(durationLabel(playback.duration), Modifier.widthIn(max = availableWidth / 4), style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            } else {
                slider(Modifier.fillMaxWidth())
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(durationLabel(value.toLong()), style = MaterialTheme.typography.labelSmall, maxLines = 1)
                    Text(durationLabel(playback.duration), style = MaterialTheme.typography.labelSmall, maxLines = 1)
                }
            }
            if (commands && separateExtras) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                RepeatControl(playback, onRepeat, onRepeatTimes)
                QueueControl(onQueue)
            }
            Row(Modifier.fillMaxWidth().padding(top = if (compact) 4.dp else 8.dp).testTag("player_controls"),
                horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
                if (commands && !separateExtras) RepeatControl(playback, onRepeat, onRepeatTimes)
                if (commands) IconButton(onPrevious, Modifier.size(skipSize).themedChrome().testTag("player_previous")) { Icon(Icons.Outlined.SkipPrevious, "Précédent", Modifier.size(32.dp)) }
                FilledIconButton(onToggle, Modifier.size(playSize).testTag("player_toggle"), shape = controlShape(LocalUniverse.current.id)) {
                    Icon(if (showsPause) Icons.Outlined.Pause else Icons.Outlined.PlayArrow, if (showsPause) "Pause" else "Lecture", Modifier.size(36.dp))
                }
                if (commands) IconButton(onNext, Modifier.size(skipSize).themedChrome().testTag("player_next")) { Icon(Icons.Outlined.SkipNext, "Suivant", Modifier.size(32.dp)) }
                if (commands && !separateExtras) QueueControl(onQueue)
            }
        }
    }
}

/**
 * One button, five states. A tap moves to the next mode; a long press opens the
 * "repeat N times" chooser without forcing the user through the cycle.
 */
@Composable
private fun RepeatControl(playback: PlaybackUi, onRepeat: () -> Unit, onRepeatTimes: () -> Unit) {
    val mode = playback.repeatMode
    val active = mode != RepeatMode.OFF
    Box(Modifier.size(48.dp).themedChrome().testTag("player_repeat")
        .combinedClickable(
            onClick = onRepeat,
            onLongClick = onRepeatTimes,
            onLongClickLabel = "Choisir le nombre de répétitions",
            role = androidx.compose.ui.semantics.Role.Button,
        ),
        contentAlignment = Alignment.Center) {
        Icon(
            when (mode) {
                RepeatMode.ONE -> Icons.Outlined.RepeatOne
                RepeatMode.SHUFFLE -> Icons.Outlined.Shuffle
                RepeatMode.TIMES -> Icons.Outlined.RepeatOne
                else -> Icons.Outlined.Repeat
            },
            contentDescription = when (mode) {
                RepeatMode.OFF -> "Répétition désactivée"
                RepeatMode.ALL -> "Répétition : toute la file"
                RepeatMode.SHUFFLE -> "Aléatoire activé"
                RepeatMode.ONE -> "Répétition : ce titre"
                RepeatMode.TIMES -> repeatTimesLabel(playback.repeatTimes)
            },
            tint = if (active) LocalUniverse.current.accent else LocalUniverse.current.text,
        )
        // The count is the only state that cannot be read from the icon alone.
        if (mode == RepeatMode.TIMES) Text(
            "${playback.repeatTimes}",
            modifier = Modifier.align(Alignment.BottomEnd).padding(end = 2.dp, bottom = 2.dp).testTag("player_repeat_times"),
            style = MaterialTheme.typography.labelSmall,
            color = LocalUniverse.current.accent,
        )
    }
}

@Composable
private fun QueueControl(onQueue: () -> Unit) {
    IconButton(onQueue, Modifier.size(48.dp).themedChrome().testTag("player_queue")) { Icon(Icons.Outlined.QueueMusic, "File d’attente") }
}
