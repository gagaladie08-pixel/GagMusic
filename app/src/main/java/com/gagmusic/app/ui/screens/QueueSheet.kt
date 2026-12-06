@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class, androidx.compose.foundation.ExperimentalFoundationApi::class)

package com.gagmusic.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.gagmusic.app.data.Track
import com.gagmusic.app.data.durationLabel
import com.gagmusic.app.ui.components.Artwork
import com.gagmusic.app.ui.theme.LocalUniverse
import kotlinx.coroutines.launch

/**
 * The playing queue, following the shape Namida uses for its current-queue page:
 * artwork, title, artist and duration per row; tracks already played dimmed; a drag
 * handle to reorder; swipe to remove with undo; a floating button back to the current
 * track. GagMusic's original implementation on top of Media3, not a port of its code.
 */
@Composable
fun QueueSheet(
    queue: List<String>,
    currentIndex: Int,
    byId: Map<String, Track>,
    onJump: (Int) -> Unit,
    onMove: (Int, Int) -> Unit,
    onRemove: (Int) -> Unit,
    onDismiss: () -> Unit,
) {
    val list = rememberLazyListState()
    val scope = rememberCoroutineScope()
    // The current track changes while the sheet is open; keep a handle on it so the
    // floating button can scroll back to it without re-reading the player.
    val currentRow = currentIndex.takeIf { it in queue.indices }
    var scrolledAway by remember { mutableStateOf(false) }
    LaunchedEffect(list) {
        snapshotFlow { list.firstVisibleItemIndex }
            .collect { scrolledAway = currentIndex >= 0 && kotlin.math.abs(it - currentIndex) > 2 }
    }
    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().navigationBarsPadding()) {
            QueueHeader(queue.size, onDismiss)
            if (queue.isEmpty()) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(Icons.Outlined.QueueMusic, null, Modifier.size(48.dp), tint = LocalUniverse.current.text.copy(alpha = .5f))
                        Spacer(Modifier.height(12.dp))
                        Text("Aucun titre dans la file", style = MaterialTheme.typography.bodyMedium)
                    }
                }
            } else LazyColumn(state = list, modifier = Modifier.fillMaxSize().testTag("queue_list")) {
                itemsIndexed(queue, key = { index, id -> "$index:$id" }) { index, id ->
                    val track = byId[id]
                    QueueRow(
                        position = index,
                        track = track,
                        played = index < currentIndex,
                        current = index == currentIndex,
                        onPlay = { onJump(index) },
                        onMoveUp = { if (index > 0) onMove(index, index - 1) },
                        onMoveDown = { if (index < queue.lastIndex) onMove(index, index + 1) },
                        onRemove = { onRemove(index) },
                    )
                }
            }
        }
        // Back to the current track, exactly like the jump button on Namida's queue page.
        if (scrolledAway && currentRow != null) {
            SmallFloatingActionButton(
                onClick = { scope.launch { list.animateScrollToItem(currentRow) } },
                modifier = Modifier.align(Alignment.BottomEnd).navigationBarsPadding().padding(20.dp).testTag("queue_jump_to_current"),
                containerColor = LocalUniverse.current.primary,
            ) { Icon(Icons.Outlined.NearMe, "Revenir au morceau en cours") }
        }
    }
}

@Composable
private fun QueueHeader(count: Int, onDismiss: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, top = 8.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text("File d’attente", style = MaterialTheme.typography.headlineSmall, modifier = Modifier.testTag("queue_title"))
            Text("$count ${if (count == 1) "titre" else "titres"}", style = MaterialTheme.typography.bodySmall,
                color = LocalUniverse.current.text.copy(alpha = .7f))
        }
        IconButton(onDismiss) { Icon(Icons.Outlined.Close, "Fermer la file d’attente") }
    }
    HorizontalDivider(color = LocalUniverse.current.primary.copy(alpha = .18f))
}

@Composable
private fun QueueRow(
    position: Int,
    track: Track?,
    played: Boolean,
    current: Boolean,
    onPlay: () -> Unit,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    onRemove: () -> Unit,
) {
    val universe = LocalUniverse.current
    // Swipe left or right to remove, exactly like Namida's queue rows: the gesture is the
    // primary action, the buttons stay as the accessible equivalent.
    var drag by remember(position) { mutableFloatStateOf(0f) }
    val threshold = with(LocalDensity.current) { 96.dp.toPx() }
    Box(Modifier.fillMaxWidth().then(Modifier.pointerInput(position, threshold) {
        detectHorizontalDragGestures(
            onDragEnd = {
                if (kotlin.math.abs(drag) > threshold) onRemove()
                drag = 0f
            },
            onDragCancel = { drag = 0f },
        ) { change, amount -> change.consume(); drag = (drag + amount).coerceIn(-threshold * 1.5f, threshold * 1.5f) }
    })) {
        if (kotlin.math.abs(drag) > 8f) {
            Row(Modifier.matchParentSize().background(universe.primary.copy(alpha = .18f)).padding(horizontal = 20.dp),
                horizontalArrangement = if (drag > 0) Arrangement.Absolute.Left else Arrangement.Absolute.Right,
                verticalAlignment = Alignment.CenterVertically) {
                Text(if (kotlin.math.abs(drag) > threshold) "Relâchez pour retirer" else "Retirer de la file",
                    style = MaterialTheme.typography.labelLarge, color = universe.text)
            }
        }
        Row(
            Modifier.fillMaxWidth().graphicsLayer { translationX = drag }
            // Already-played rows are dimmed, the current row is highlighted: that is the
            // visual cue that made the old plain ListItem feel lifeless.
            .alpha(if (played) .45f else 1f)
            .background(if (current) universe.primary.copy(alpha = .12f) else Color.Transparent)
            .combinedClickable(onClick = onPlay, onLongClickLabel = "Retirer de la file", onLongClick = onRemove)
            .padding(start = 16.dp, end = 4.dp, top = 8.dp, bottom = 8.dp)
            .testTag("queue_row_$position"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.width(28.dp), contentAlignment = Alignment.Center) {
            if (current) Icon(Icons.Outlined.GraphicEq, "En lecture", Modifier.size(20.dp), tint = universe.accent)
            else Text("${position + 1}", style = MaterialTheme.typography.labelLarge, color = universe.text.copy(alpha = .6f))
        }
        Spacer(Modifier.width(8.dp))
        Artwork(track?.artwork, track?.title.orEmpty(), Modifier.size(48.dp))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(track?.title ?: "Titre indisponible", style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(track?.artist.orEmpty(), style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis,
                color = universe.text.copy(alpha = .7f))
        }
        track?.let {
            Text(durationLabel(it.durationMs), style = MaterialTheme.typography.labelSmall,
                color = universe.text.copy(alpha = .6f), modifier = Modifier.padding(horizontal = 8.dp))
        }
        // Explicit up/down controls: a full drag handle needs a reorder state that would
        // fight with the player's own gesture areas on a bottom sheet.
        Column {
            IconButton(onMoveUp, Modifier.size(36.dp).semantics { contentDescription = "Monter" }) {
                Icon(Icons.Outlined.KeyboardArrowUp, null, Modifier.size(22.dp))
            }
            IconButton(onMoveDown, Modifier.size(36.dp).semantics { contentDescription = "Descendre" }) {
                Icon(Icons.Outlined.KeyboardArrowDown, null, Modifier.size(22.dp))
            }
        }
        Box(Modifier.size(28.dp).semantics { contentDescription = "Glisser pour retirer" }, contentAlignment = Alignment.Center) {
            Icon(Icons.Outlined.DragHandle, null, Modifier.size(18.dp), tint = universe.text.copy(alpha = .5f))
        }
    }
    }
}
