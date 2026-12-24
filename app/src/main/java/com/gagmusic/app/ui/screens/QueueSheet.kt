@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class, androidx.compose.foundation.ExperimentalFoundationApi::class)

package com.gagmusic.app.ui.screens

import com.gagmusic.app.ui.rememberKeptListState
import com.gagmusic.app.ui.rememberKeptFlag
import com.gagmusic.app.ui.rememberKeptText
import com.gagmusic.app.ui.components.titleMarquee
import com.gagmusic.app.data.shownAlbum
import androidx.compose.foundation.layout.Row
import com.gagmusic.app.ui.components.LyricBadge
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode as AnimationRepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.gagmusic.app.data.Track
import com.gagmusic.app.data.durationLabel
import com.gagmusic.app.data.normalized
import com.gagmusic.app.data.totalDurationLabel
import com.gagmusic.app.playback.queueDuplicateIndices
import com.gagmusic.app.playback.queueEntries
import com.gagmusic.app.playback.queueStartTimes
import com.gagmusic.app.ui.components.Artwork
import com.gagmusic.app.ui.components.SearchField
import com.gagmusic.app.ui.theme.LocalUniverse
import com.gagmusic.app.ui.theme.ThemeSpec
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs

/**
 * The playing queue.
 *
 * Three gestures live on one row and must never fight each other:
 *  - tap plays the row;
 *  - a horizontal drag reveals an action (left = remove, right = play next) and a longer
 *    drag performs it directly, like Gmail or Spotify;
 *  - a long press picks the row up and a vertical drag reorders the queue live.
 *
 * Long press was chosen over "grab the handle" because a handle is a few dozen pixels
 * wide: on a phone a third of the attempts miss it, and a diagonal gesture then becomes
 * an accidental removal. The handle and the up/down buttons are gone; the equivalent is
 * still offered to screen readers as custom actions, which is the honest way to keep a
 * gesture-only feature accessible.
 */
@Composable
fun QueueSheet(
    queue: List<String>,
    currentIndex: Int,
    byId: Map<String, Track>,
    positionMs: Long,
    repeatProgress: String?,
    onJump: (Int) -> Unit,
    onMove: (Int, Int) -> Unit,
    onRemove: (Int) -> Unit,
    onPlayNext: (Int) -> Unit,
    onCleanDuplicates: () -> Unit,
    onDismiss: () -> Unit,
) {
    val list = rememberKeptListState("queue")
    val scope = rememberCoroutineScope()
    val universe = LocalUniverse.current
    val haptics = LocalHapticFeedback.current
    val density = LocalDensity.current
    val entries = remember(queue) { queueEntries(queue) }
    val durations = remember(queue, byId) { queue.map { byId[it]?.durationMs ?: 0L } }

    // Arrival estimates are refreshed four times a minute: recomputing them on every
    // player tick would allocate a list three times a second for no visible difference.
    val clock by produceState(System.currentTimeMillis(), queue, currentIndex) {
        while (true) { delay(15_000); value = System.currentTimeMillis() }
    }
    val starts = remember(durations, currentIndex, positionMs / 15_000, clock / 15_000) {
        queueStartTimes(durations, currentIndex, positionMs, clock)
    }
    val remaining = remember(durations, currentIndex, positionMs) {
        if (currentIndex !in durations.indices) 0L
        else (durations[currentIndex] - positionMs).coerceAtLeast(0) + durations.drop(currentIndex + 1).sumOf { it }
    }
    val albums = remember(queue, byId) { queue.mapNotNull { byId[it]?.takeIf { t -> t.shownAlbum.isNotEmpty() }?.albumKey }.distinct().size }
    val duplicates = remember(queue, currentIndex) { queueDuplicateIndices(queue, currentIndex) }

    var searching by rememberKeptFlag("searching:queue")
    var query by rememberKeptText("query:queue")
    val rows: List<QueueItem> = remember(entries, query, searching, byId, currentIndex) {
        if (!searching || query.isBlank()) {
            entries.mapIndexed { index, entry -> QueueItem(index, entry.token, byId[entry.id], pinned = false) }
        } else {
            val q = query.normalized()
            val found = entries.mapIndexedNotNull { index, entry ->
                val track = byId[entry.id] ?: return@mapIndexedNotNull null
                if (q in track.title.normalized() || q in track.artist.normalized() || q in track.album.normalized())
                    QueueItem(index, entry.token, track, pinned = false) else null
            }
            // The playing track stays pinned at the top even when it does not match:
            // losing your place while searching the queue is what a search must never do.
            if (currentIndex in entries.indices && found.none { it.index == currentIndex })
                listOf(QueueItem(currentIndex, entries[currentIndex].token, byId[entries[currentIndex].id], pinned = true)) + found
            else found
        }
    }
    val grouped = !searching || query.isBlank()

    var picked by remember { mutableStateOf<Int?>(null) }
    var dragY by remember { mutableFloatStateOf(0f) }
    var scrolledAway by remember { mutableStateOf(false) }
    fun release() { picked = null; dragY = 0f }

    /** Moves the picked row under the finger; the rest of the list animates around it. */
    fun dragTo(centerY: Float) {
        val p = picked ?: return
        val info = list.layoutInfo.visibleItemsInfo
        if (info.isEmpty()) return
        val pickedInfo = info.firstOrNull { it.index == p } ?: return
        val hovered = info.minByOrNull { abs((it.offset + it.size / 2f) - centerY) } ?: return
        if (hovered.index == p) return
        // The dragged row jumps to its new slot with no placement animation, so the
        // translation has to absorb exactly the offset the layout just moved it by.
        val delta = if (hovered.index > p) (hovered.offset + hovered.size) - (pickedInfo.offset + pickedInfo.size)
        else hovered.offset - pickedInfo.offset
        onMove(p, hovered.index)
        picked = hovered.index
        dragY -= delta
        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
    }

    fun follow(centerY: Float) {
        val viewport = list.layoutInfo
        val edge = with(density) { 72.dp.toPx() }
        val step = when {
            centerY < viewport.viewportStartOffset + edge -> -18f
            centerY > viewport.viewportEndOffset - edge -> 18f
            else -> 0f
        }
        // Scrolling moves the layout, not the finger: the row must follow the content.
        if (step != 0f) dragY += list.dispatchRawDelta(step)
        dragTo(centerY)
    }

    LaunchedEffect(list) {
        snapshotFlow { list.firstVisibleItemIndex }.collect { scrolledAway = abs(it - currentIndex) > 2 }
    }

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            QueueHeader(
                count = queue.size,
                remainingMs = remaining,
                onSearch = { searching = !searching; if (!searching) query = "" },
                onDismiss = onDismiss,
            )
            if (searching) SearchField(query, { query = it }, "Titre, artiste ou album dans la file")
            if (queue.isEmpty()) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(Icons.Outlined.QueueMusic, null, Modifier.size(48.dp), tint = universe.text.copy(alpha = .5f))
                        Spacer(Modifier.height(12.dp))
                        Text("Aucun titre dans la file", style = MaterialTheme.typography.bodyMedium)
                    }
                }
            } else {
                LazyColumn(
                    state = list,
                    modifier = Modifier.weight(1f).testTag("queue_list"),
                    contentPadding = PaddingValues(bottom = 12.dp),
                ) {
                    items(rows, key = { it.token + if (it.pinned) ":pinned" else "" }) { row ->
                        val isPicked = picked == row.index && !row.pinned
                        val formatter = remember(clock / 60_000) { SimpleDateFormat("HH:mm", Locale.getDefault()) }
                        Column(
                            Modifier
                                .then(if (isPicked) Modifier else Modifier.animateItem())
                                .zIndex(if (isPicked) 1f else 0f),
                        ) {
                            // Section markers exist in the plain list only: a search result
                            // list grouped by "now" would be meaningless.
                            if (grouped) when (row.index) {
                                currentIndex -> NowMarker(first = row.index == 0)
                                currentIndex + 1 -> UpNextMarker(upcoming = rows.size - row.index - 1, remainingMs = remaining)
                            }
                            QueueRow(
                                token = row.token,
                                track = row.track,
                                position = row.index,
                                played = !row.pinned && row.index < currentIndex,
                                current = row.index == currentIndex,
                                pinned = row.pinned,
                                startLabel = if (row.pinned) null else starts.getOrNull(row.index)?.let { formatter.format(Date(it)) },
                                repeatProgress = if (row.index == currentIndex) repeatProgress else null,
                                query = if (searching) query else "",
                                picked = isPicked,
                                dragTranslation = if (isPicked) dragY else 0f,
                                onTap = {
                                    when {
                                        row.pinned -> { searching = false; query = ""; scope.launch { list.animateScrollToItem(currentIndex) } }
                                        searching -> { searching = false; query = ""; scope.launch { list.animateScrollToItem(row.index) } }
                                        else -> onJump(row.index)
                                    }
                                },
                                onPlayNow = { onJump(row.index) },
                                onPick = {
                                    if (!row.pinned) {
                                        picked = row.index; dragY = 0f
                                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                    }
                                },
                                onDrag = { deltaY ->
                                    dragY += deltaY
                                    val info = list.layoutInfo.visibleItemsInfo.firstOrNull { it.index == picked }
                                    if (info != null) follow(info.offset + dragY + info.size / 2f)
                                },
                                onDrop = { release() },
                                onCancel = { release() },
                                onRemove = { onRemove(row.index) },
                                onPlayNext = { onPlayNext(row.index) },
                                onMoveUp = { if (row.index > 0) onMove(row.index, row.index - 1) },
                                onMoveDown = { if (row.index < queue.lastIndex) onMove(row.index, row.index + 1) },
                            )
                        }
                    }
                    item(key = "queue_footer") {
                        Column(Modifier.fillMaxWidth().padding(top = 20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                            Text("Fin de la file", style = MaterialTheme.typography.labelLarge, color = universe.text.copy(alpha = .5f))
                            Spacer(Modifier.height(28.dp))
                        }
                    }
                }
                QueueSummaryBar(
                    count = queue.size,
                    albums = albums,
                    totalMs = durations.sumOf { it },
                    duplicates = duplicates.size,
                    onCleanDuplicates = onCleanDuplicates,
                )
            }
        }
        // Back to the playing row, exactly like the jump button of Namida's queue page.
        if (scrolledAway && currentIndex in queue.indices) {
            SmallFloatingActionButton(
                onClick = { scope.launch { list.animateScrollToItem(currentIndex) } },
                modifier = Modifier.align(Alignment.BottomEnd).padding(20.dp).testTag("queue_jump_to_current"),
                containerColor = universe.primary,
            ) { Icon(Icons.Outlined.NearMe, "Revenir au morceau en cours") }
        }
    }
}

/** One row of the queue plus where it really sits, because search reorders the display. */
private data class QueueItem(val index: Int, val token: String, val track: Track?, val pinned: Boolean)

@Composable
private fun QueueHeader(count: Int, remainingMs: Long, onSearch: () -> Unit, onDismiss: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(start = 20.dp, end = 4.dp, top = 8.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text("File d’attente", style = MaterialTheme.typography.headlineSmall, modifier = Modifier.testTag("queue_title"))
            Text(
                "$count ${if (count == 1) "titre" else "titres"} · ${totalDurationLabel(remainingMs)} à venir",
                style = MaterialTheme.typography.bodySmall,
                color = LocalUniverse.current.text.copy(alpha = .7f),
            )
        }
        IconButton(onSearch) { Icon(Icons.Outlined.Search, "Rechercher dans la file") }
        IconButton(onDismiss) { Icon(Icons.Outlined.Close, "Fermer la file d’attente") }
    }
    HorizontalDivider(color = LocalUniverse.current.primary.copy(alpha = .18f))
}

/** Where the queue stops being history and becomes "what comes next". */
@Composable
private fun NowMarker(first: Boolean) {
    val universe = LocalUniverse.current
    val pulse by rememberInfiniteTransition(label = "now").animateFloat(
        0.4f, 1f,
        infiniteRepeatable(tween(1200, easing = FastOutSlowInEasing), AnimationRepeatMode.Reverse),
        label = "now_alpha",
    )
    Row(
        Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = if (first) 10.dp else 16.dp, bottom = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(7.dp).clip(CircleShape).background(universe.accent.copy(alpha = pulse)))
        Spacer(Modifier.width(8.dp))
        Text("MAINTENANT", style = MaterialTheme.typography.labelMedium, color = universe.accent)
    }
}

@Composable
private fun UpNextMarker(upcoming: Int, remainingMs: Long) {
    val universe = LocalUniverse.current
    Row(
        Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 18.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        HorizontalDivider(Modifier.weight(1f), color = universe.text.copy(alpha = .18f))
        Text(
            "  À suivre · $upcoming ${if (upcoming == 1) "titre" else "titres"} · ${totalDurationLabel(remainingMs)}  ",
            style = MaterialTheme.typography.labelSmall,
            color = universe.text.copy(alpha = .65f),
        )
        HorizontalDivider(Modifier.weight(1f), color = universe.text.copy(alpha = .18f))
    }
}

@Composable
private fun QueueRow(
    token: String,
    track: Track?,
    position: Int,
    played: Boolean,
    current: Boolean,
    pinned: Boolean,
    startLabel: String?,
    repeatProgress: String?,
    query: String,
    picked: Boolean,
    dragTranslation: Float,
    onTap: () -> Unit,
    onPlayNow: () -> Unit,
    onPick: () -> Unit,
    onDrag: (Float) -> Unit,
    onDrop: () -> Unit,
    onCancel: () -> Unit,
    onRemove: () -> Unit,
    onPlayNext: () -> Unit,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
) {
    val universe = LocalUniverse.current
    val density = LocalDensity.current

    // Every callback is read through rememberUpdatedState: the row is keyed by [token] so
    // it survives a move, and a move changes every index the callbacks close over. A
    // stale index here would remove the wrong row.
    val tap by rememberUpdatedState(onTap)
    val playNow by rememberUpdatedState(onPlayNow)
    val pick by rememberUpdatedState(onPick)
    val drag by rememberUpdatedState(onDrag)
    val drop by rememberUpdatedState(onDrop)
    val cancel by rememberUpdatedState(onCancel)
    val remove by rememberUpdatedState(onRemove)
    val playNext by rememberUpdatedState(onPlayNext)
    val up by rememberUpdatedState(onMoveUp)
    val down by rememberUpdatedState(onMoveDown)
    val isPicked by rememberUpdatedState(picked)

    var offset by remember(token) { mutableFloatStateOf(0f) }
    var revealed by remember(token) { mutableIntStateOf(0) } // -1 remove, +1 play next
    val revealWidth = with(density) { 96.dp.toPx() }
    val actionWidth = with(density) { 168.dp.toPx() }
    val spine = albumSpineColor(track, universe)
    val pulse by rememberInfiniteTransition(label = "spine").animateFloat(
        0.45f, 1f,
        infiniteRepeatable(tween(1600, easing = FastOutSlowInEasing), AnimationRepeatMode.Reverse),
        label = "spine_alpha",
    )
    val accessible = Modifier.semantics {
        customActions = listOf(
            CustomAccessibilityAction("Retirer de la file") { remove(); true },
            CustomAccessibilityAction("Lire ensuite") { playNext(); true },
            CustomAccessibilityAction("Monter d’une position") { up(); true },
            CustomAccessibilityAction("Descendre d’une position") { down(); true },
        )
    }
    Box(
        Modifier
            .fillMaxWidth()
            .then(if (picked) Modifier.shadow(10.dp, RoundedCornerShape(10.dp)) else Modifier)
            .graphicsLayer { translationX = offset; translationY = dragTranslation }
            // Keyed by token only: a key that changes on pick-up would cancel the drag it just started.
            .pointerInput(token) {
                // Reorder owns the vertical axis after a long press; a plain scroll is not
                // consumed here, so the list keeps scrolling normally.
                detectDragGesturesAfterLongPress(
                    onDragStart = { pick() },
                    onDrag = { change, amount -> change.consume(); drag(amount.y) },
                    onDragEnd = { drop() },
                    onDragCancel = { cancel() },
                )
            }
            .pointerInput(token) {
                detectHorizontalDragGestures(
                    onDragStart = { if (revealed != 0) { offset = 0f; revealed = 0 } },
                    onDragEnd = {
                        when {
                            offset <= -actionWidth -> { remove(); offset = 0f; revealed = 0 }
                            offset >= actionWidth -> { playNext(); offset = 0f; revealed = 0 }
                            offset <= -revealWidth -> { revealed = -1; offset = -revealWidth }
                            offset >= revealWidth -> { revealed = 1; offset = revealWidth }
                            else -> { revealed = 0; offset = 0f }
                        }
                    },
                    onDragCancel = { offset = 0f; revealed = 0 },
                ) { change, amount ->
                    change.consume()
                    offset = (offset + amount).coerceIn(-actionWidth * 1.1f, actionWidth * 1.1f)
                }
            },
    ) {
        // Revealed behind the row: the left gesture shows "Retirer" on the right edge,
        // the right gesture shows "Lire ensuite" on the left edge.
        if (abs(offset) > 2f) {
            val removing = offset < 0
            val armed = abs(offset) >= actionWidth
            Row(
                Modifier.matchParentSize().background(universe.background).padding(horizontal = 18.dp),
                horizontalArrangement = if (removing) Arrangement.End else Arrangement.Start,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background((if (removing) universe.primary else universe.accent).copy(alpha = if (armed) .32f else .18f))
                        .clickable { if (removing) remove() else playNext() }
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(if (removing) Icons.Outlined.DeleteOutline else Icons.Outlined.PlaylistPlay, null, Modifier.size(20.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(
                        if (removing) (if (armed) "Relâchez pour retirer" else "Retirer")
                        else (if (armed) "Relâchez pour lire ensuite" else "Lire ensuite"),
                        style = MaterialTheme.typography.labelLarge,
                    )
                }
            }
        }
        Row(
            Modifier
                .fillMaxWidth()
                .background(if (picked) universe.surface else if (current) universe.primary.copy(alpha = .12f) else Color.Transparent)
                .drawBehind {
                    if (picked || current) {
                        // The vertical thread: one colour per album, pulsing on the playing row.
                        drawRoundRect(
                            color = spine.copy(alpha = if (current && !picked) pulse else .85f),
                            topLeft = Offset(0f, 12.dp.toPx()),
                            size = Size(3.dp.toPx(), size.height - 24.dp.toPx()),
                            cornerRadius = CornerRadius(1.5.dp.toPx()),
                        )
                    }
                }
                .clickable { if (revealed != 0) { offset = 0f; revealed = 0 } else tap() }
                .then(accessible)
                .alpha(if (played) .45f else 1f)
                .padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 8.dp)
                .testTag("queue_row_$position"),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.width(30.dp), contentAlignment = Alignment.Center) {
                if (current) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(Icons.Outlined.GraphicEq, "En lecture", Modifier.size(19.dp), tint = universe.accent)
                        if (repeatProgress != null) Text(
                            repeatProgress,
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
                            color = universe.accent,
                            modifier = Modifier.testTag("queue_repeat_progress"),
                        )
                    }
                } else Text("${position + 1}", style = MaterialTheme.typography.labelLarge, color = universe.text.copy(alpha = .6f))
            }
            Spacer(Modifier.width(8.dp))
            Artwork(track?.artwork, track?.title.orEmpty(), Modifier.size(48.dp))
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    highlight(track?.title ?: "Titre indisponible", query),
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    modifier = Modifier.titleMarquee(),
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    track?.let { LyricBadge(it.id) }
                    Text(
                        highlight(track?.artist.orEmpty(), query),
                        style = MaterialTheme.typography.bodySmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        color = universe.text.copy(alpha = .7f),
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    if (startLabel != null && query.isBlank()) Text(
                        " · $startLabel",
                        style = MaterialTheme.typography.labelSmall,
                        color = universe.accent.copy(alpha = .85f),
                        modifier = Modifier.testTag("queue_eta_$position"),
                    )
                    if (pinned) Text(" · en lecture", style = MaterialTheme.typography.labelSmall, color = universe.accent)
                }
            }
            if (query.isNotBlank()) {
                IconButton(playNow, Modifier.size(40.dp).testTag("queue_play_result_$position")) {
                    Icon(Icons.Outlined.PlayArrow, "Lire ${track?.title.orEmpty()}", Modifier.size(22.dp), tint = universe.accent)
                }
            } else track?.let {
                Text(
                    durationLabel(it.durationMs),
                    style = MaterialTheme.typography.labelSmall,
                    color = universe.text.copy(alpha = .6f),
                    modifier = Modifier.padding(horizontal = 4.dp),
                )
            }
        }
    }
}

/** One colour per album, drawn from the active universe instead of hard-coded hues. */
private fun albumSpineColor(track: Track?, universe: ThemeSpec): Color {
    val palette = listOf(universe.primary, universe.secondary, universe.accent, universe.glow, universe.secondaryText)
    val key = track?.albumKey.orEmpty()
    return palette[abs(key.hashCode()) % palette.size]
}

/** The searched text stands out; no other styling is allowed to compete with it. */
@Composable
private fun highlight(text: String, query: String): AnnotatedString {
    if (query.isBlank()) return AnnotatedString(text)
    val start = text.normalized().indexOf(query.normalized())
    if (start < 0) return AnnotatedString(text)
    val accent = LocalUniverse.current.accent
    return buildAnnotatedString {
        append(text)
        addStyle(
            SpanStyle(color = accent, background = accent.copy(alpha = .14f)),
            start,
            (start + query.length).coerceAtMost(text.length),
        )
    }
}

@Composable
private fun QueueSummaryBar(count: Int, albums: Int, totalMs: Long, duplicates: Int, onCleanDuplicates: () -> Unit) {
    val universe = LocalUniverse.current
    Surface(color = universe.surface.copy(alpha = .97f), tonalElevation = 0.dp) {
        Column {
            HorizontalDivider(color = universe.primary.copy(alpha = .18f))
            Row(
                Modifier.fillMaxWidth().navigationBarsPadding().padding(start = 20.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    "$count ${if (count == 1) "titre" else "titres"} · ${totalDurationLabel(totalMs)} · $albums ${if (albums == 1) "album" else "albums"}",
                    style = MaterialTheme.typography.bodySmall,
                    color = universe.text.copy(alpha = .75f),
                    modifier = Modifier.weight(1f).testTag("queue_summary"),
                )
                TextButton(
                    onClick = onCleanDuplicates,
                    enabled = duplicates > 0,
                    modifier = Modifier.testTag("queue_clean_duplicates"),
                ) {
                    Icon(Icons.Outlined.CleaningServices, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(if (duplicates > 0) "Nettoyer ($duplicates)" else "Nettoyer")
                }
            }
        }
    }
}
