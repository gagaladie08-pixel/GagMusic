@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
package com.gagmusic.app.ui.screens

import com.gagmusic.app.ui.rememberKeptFlag
import com.gagmusic.app.ui.rememberKeptText
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.gagmusic.app.ui.rememberKeptListState
import com.gagmusic.app.ui.ListScreenKeys
import com.gagmusic.app.MainViewModel
import com.gagmusic.app.PlaybackUi
import com.gagmusic.app.data.*
import com.gagmusic.app.ui.components.*
import com.gagmusic.app.ui.theme.LocalUniverse
import kotlinx.coroutines.launch

data class TrackActions(
    val menu: (Track) -> Unit,
    val info: (Track) -> Unit,
    val add: (List<Track>) -> Unit,
    val delete: (List<Track>) -> Unit,
)

@Composable
fun TrackListScreen(
    title: String,
    tracks: List<Track>,
    data: LocalData,
    playback: PlaybackUi,
    vm: MainViewModel,
    actions: TrackActions,
    onBack: (() -> Unit)? = null,
    sourcePlaylist: String? = null,
    fixedOrder: Boolean = false,
    fullQueueWhenSearching: Boolean = false,
    header: LazyListScope.() -> Unit = {},
    extraActions: @Composable RowScope.() -> Unit = {},
    /**
     * Remembered scroll position for this screen. Every list used to share one key, so
     * leaving a twelve-track album for the nine-hundred-track library landed somewhere
     * arbitrary in the library. The caller knows which screen it is; the component does not.
     */
    screenKey: String = ListScreenKeys.LIBRARY,
    /** Set on playlist pages: a large header with the covers replaces the compact one. */
    hero: PlaylistHeroData? = null,
    onHeroShuffle: (List<Track>) -> Unit = {},
    below: @Composable (Track) -> Unit = {},
    /** Replaces the compact title row; receives the action that opens the search field. */
    banner: (LazyListScope.(() -> Unit) -> Unit)? = null,
    listState: androidx.compose.foundation.lazy.LazyListState? = null,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("gagmusic_lists", 0) }
    val key = if (title == "Bibliothèque") "library" else title
    var query by rememberKeptText("query:$screenKey")
    var searching by rememberKeptFlag("searching:$screenKey")
    var sort by remember(title) { mutableStateOf(runCatching { TrackSort.valueOf(prefs.getString("${key}_sort", "ADDED")!!) }.getOrDefault(TrackSort.ADDED)) }
    var descending by remember(title) { mutableStateOf(prefs.getBoolean("${key}_descending", true)) }
    var sortOpen by remember { mutableStateOf(false) }
    var selected by rememberSaveable(title) { mutableStateOf(emptySet<String>()) }
    // Listening counts are derived once per change of the history, not per row and not
    // per keystroke: sorting 900 tracks by plays on every character typed would be felt.
    val playCounts = remember(data.events) { data.events.groupingBy { it.trackId }.eachCount() }
    val filtered = remember(tracks, query, sort, descending, fixedOrder, playCounts) {
        val found = searchTracks(tracks, query)
        if (fixedOrder) found else sortTracks(found, sort, descending, playCounts)
    }
    val playable = filtered.filter { it.playable }
    // The rail follows what is on screen: sort by title on a shuffled list and the letters
    // would point to the wrong rows, so the buckets are read from [filtered] itself.
    // Only an alphabetical sort gets a rail, built from the field the list is sorted on.
    val railKey: ((Track) -> String)? = if (fixedOrder) null else when (sort) {
        TrackSort.TITLE -> { track -> track.title }
        TrackSort.ARTIST -> { track -> track.artist }
        TrackSort.ALBUM -> { track -> track.album }
        else -> null
    }
    val railBuckets = remember(filtered, sort, descending) {
        val found = railKey?.let { AlphabetIndex.buckets(filtered, it) }.orEmpty()
        if (descending) found.asReversed() else found
    }
    // The rail has its own column: rows stop before it, so it never covers their menu.
    val railSpace = if (railBuckets.isEmpty()) 0.dp else 28.dp
    val playQueue = if (fullQueueWhenSearching) tracks.filter { it.playable } else playable
    val chosen = tracks.filter { it.id in selected && it.playable }
    fun select(track: Track) { if (track.playable) selected = if (track.id in selected) selected - track.id else selected + track.id }
    val shownState = listState ?: rememberKeptListState(if (screenKey == ListScreenKeys.LIBRARY) screenKey
        else "$screenKey:${sourcePlaylist ?: tracks.firstOrNull()?.id}")
    val scope = rememberCoroutineScope()
    Box(Modifier.fillMaxSize()) {
    LazyColumn(Modifier.fillMaxSize().then(modifier).testTag("track_list"), state = shownState) {
        if (banner != null) banner { searching = !searching }
        else if (hero != null && selected.isEmpty()) item {
            PlaylistHero(hero, playQueue.isNotEmpty(), onBack, onPlay = { vm.play(playQueue, sourcePlaylist = sourcePlaylist) },
                onShuffle = { onHeroShuffle(playQueue) }, onSearch = { searching = !searching }, extraActions = extraActions)
        } else item {
            // One compact header instead of a display title then two full-width pills.
            // Four actions, ordered by how often they are used: play, shuffle, search,
            // sort. The words "Tout lire" and "Aléatoire" survive as content descriptions.
            Row(
                Modifier.fillMaxWidth().padding(start = 20.dp, end = 6.dp, top = 10.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (onBack != null && selected.isEmpty()) IconButton(onBack) { Icon(Icons.Outlined.ArrowBack, "Retour") }
                Column(Modifier.weight(1f)) {
                    Text(
                        if (selected.isEmpty()) title else "${chosen.size} sélectionné${if (chosen.size > 1) "s" else ""}",
                        style = MaterialTheme.typography.headlineMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.testTag("page_title"),
                    )
                    Text(
                        "${playable.size} morceaux · ${totalDurationLabel(playable.sumOf { it.durationMs })}",
                        style = MaterialTheme.typography.bodySmall,
                        color = LocalUniverse.current.text.copy(alpha = .8f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (selected.isEmpty()) {
                    CompactPlayActions(
                        enabled = playQueue.isNotEmpty(),
                        onPlay = { vm.play(playQueue, sourcePlaylist = sourcePlaylist) },
                        onShuffle = if (fixedOrder) null else { { vm.play(playQueue, shuffled = true, sourcePlaylist = sourcePlaylist) } },
                    )
                    IconButton({ searching = !searching }, Modifier.size(44.dp)) { Icon(Icons.Outlined.Search, "Rechercher") }
                    if (!fixedOrder) Box {
                        IconButton({ sortOpen = true }, Modifier.size(44.dp)) { Icon(Icons.Outlined.Sort, "Trier") }
                        DropdownMenu(sortOpen, { sortOpen = false }) {
                            TrackSort.entries.forEach { value -> DropdownMenuItem(text = { Text((if (sort == value) "✓ " else "") + value.label) }, onClick = {
                                sort = value; prefs.edit().putString("${key}_sort", value.name).apply(); sortOpen = false
                            }, modifier = Modifier.testTag("sort_${value.name}")) }
                            HorizontalDivider()
                            DropdownMenuItem(text = { Text(if (descending) "Décroissant ↓" else "Croissant ↑") }, onClick = {
                                descending = !descending; prefs.edit().putBoolean("${key}_descending", descending).apply(); sortOpen = false
                            })
                        }
                    }
                    extraActions()
                }
            }
        }
        if (searching) item { SearchField(query, { query = it; selected = emptySet() }) }
        if (selected.isNotEmpty()) item {
            SelectionBar(
                chosen = chosen,
                allSelected = selected.size == playable.size,
                onAll = { selected = if (selected.size == playable.size) emptySet() else playable.map { it.id }.toSet() },
                onClose = { selected = emptySet() },
                onAdd = { actions.add(chosen); selected = emptySet() },
                onNext = { vm.next(chosen); selected = emptySet() },
                // Hiding is irreversible only until you open "Morceaux masqués"; deleting the
                // files is not reversible at all. The safe action comes first and the visible
                // one, the destructive one keeps its own dialog and its own wording.
                onHide = { vm.hide(chosen); selected = emptySet() },
                onDelete = { actions.delete(chosen); selected = emptySet() },
            )
        }
        header()
        if (filtered.isEmpty()) item {
            EmptyState(if (query.isNotBlank()) "Aucun résultat" else "Votre collection commence ici", if (query.isNotBlank()) "Essayez un autre titre, artiste ou album." else "Ajoutez des fichiers musicaux sur le téléphone. Ils apparaîtront ici dès leur indexation par Android. Les fichiers de moins d’une minute restent intacts, mais ne sont pas affichés.")
        }
        items(filtered, key = { it.id }) { track ->
            Box(Modifier.padding(end = railSpace)) {
            TrackRow(track, track.id in data.favorites, playback.currentId == track.id,
                onPlay = { vm.play(playQueue, track, sourcePlaylist = sourcePlaylist) }, onFavorite = { vm.favorite(track) },
                onMenu = { actions.menu(track) }, onNext = { vm.next(listOf(track)) }, onInfo = { actions.info(track) },
                selected = track.id in selected, selecting = selected.isNotEmpty(), onSelect = { select(track) }, showAlbum = hero == null)
            }
            below(track)
        }
        item { Spacer(Modifier.height(24.dp)) }
    }
    val scrolledAway by remember { derivedStateOf { shownState.firstVisibleItemIndex > 0 } }
    if (hero != null && selected.isEmpty() && scrolledAway) PlaylistBar(hero, playQueue.isNotEmpty(), onBack,
        onPlay = { vm.play(playQueue, sourcePlaylist = sourcePlaylist) }, modifier = Modifier.align(Alignment.TopCenter))
    AlphabetRail(
        buckets = railBuckets,
        active = searching && query.isNotBlank(),
        onPick = { bucket ->
            // The list starts with the page title, then the search field and the selection
            // bar when they exist, then the play buttons: the tracks begin after all of
            // them. Getting this wrong by one scrolls to the previous letter's last row,
            // which looks like the rail is broken.
            val headerItems = 1 + (if (searching) 1 else 0) + (if (selected.isNotEmpty()) 1 else 0)
            val key = railKey ?: return@AlphabetRail
            val target = AlphabetIndex.positionOf(filtered, bucket, key) ?: return@AlphabetRail
            scope.launch { shownState.scrollToItem(headerItems + target) }
        },
        modifier = Modifier.align(Alignment.CenterEnd).padding(vertical = 12.dp),
    )
    // The page title, then the search field and selection bar when shown, come before the tracks.
    val playing = if (screenKey != ListScreenKeys.LIBRARY) -1 else filtered.indexOfFirst { it.id == playback.currentId }
    CurrentTrackButton(shownState,
        if (playing < 0) -1 else playing + 1 + (if (searching) 1 else 0) + (if (selected.isNotEmpty()) 1 else 0),
        Modifier.align(Alignment.BottomEnd).padding(end = 16.dp + railSpace, bottom = 16.dp), "library_jump_to_current")
    }
}

/**
 * The selection bar.
 *
 * It used to be four bare icons that appeared after the title had already vanished, with
 * no way to extend the selection and with "delete the files" sitting at the same visual
 * weight as "hide". It now says what is selected, how long it lasts and how much space it
 * takes; the reversible action comes before the destructive one; and the destructive one
 * keeps its own confirmation.
 */
@Composable
private fun SelectionBar(
    chosen: List<Track>,
    allSelected: Boolean,
    onAll: () -> Unit,
    onClose: () -> Unit,
    onAdd: () -> Unit,
    onNext: () -> Unit,
    onHide: () -> Unit,
    onDelete: () -> Unit,
) {
    val universe = LocalUniverse.current
    val size = remember(chosen) { chosen.sumOf { it.size } }
    Surface(color = universe.surface.copy(alpha = .97f), modifier = Modifier.fillMaxWidth().testTag("selection_bar")) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "${chosen.size} ${if (chosen.size == 1) "titre" else "titres"}",
                    style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier.weight(1f).testTag("selection_count"),
                )
                Text(
                    "· ${totalDurationLabel(chosen.sumOf { it.durationMs })} · ${fileSizeLabel(size)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = universe.text.copy(alpha = .7f),
                )
                IconButton(onClose, Modifier.size(40.dp)) { Icon(Icons.Outlined.Close, "Quitter la sélection") }
            }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                TextButton(onAll, Modifier.testTag("selection_all")) { Text(if (allSelected) "Tout désélectionner" else "Tout sélectionner") }
                Spacer(Modifier.weight(1f))
                IconButton(onAdd, Modifier.size(44.dp)) { Icon(Icons.Outlined.PlaylistAdd, "Ajouter la sélection à une playlist") }
                IconButton(onNext, Modifier.size(44.dp)) { Icon(Icons.Outlined.QueueMusic, "Lire la sélection ensuite") }
                IconButton(onHide, Modifier.size(44.dp).testTag("selection_hide")) { Icon(Icons.Outlined.VisibilityOff, "Cacher la sélection") }
                IconButton(onDelete, Modifier.size(44.dp).testTag("selection_delete")) {
                    Icon(Icons.Outlined.DeleteOutline, "Effacer les fichiers sélectionnés", tint = universe.primary)
                }
            }
        }
    }
}

/** "12,4 Mo": bytes are meaningful to the user only past a couple of megabytes. */
internal fun fileSizeLabel(bytes: Long): String {
    val mo = bytes / (1024.0 * 1024.0)
    return when {
        bytes <= 0L -> "0 Mo"
        mo >= 1000 -> "%.1f Go".format(java.util.Locale.getDefault(), mo / 1024.0)
        mo >= 10 -> "%.0f Mo".format(java.util.Locale.getDefault(), mo)
        mo >= 1 -> "%.1f Mo".format(java.util.Locale.getDefault(), mo)
        else -> "${(bytes / 1024).coerceAtLeast(1)} Ko"
    }
}
