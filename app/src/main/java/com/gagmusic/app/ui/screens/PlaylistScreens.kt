@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
package com.gagmusic.app.ui.screens

import com.gagmusic.app.ui.rememberKeptGridState
import com.gagmusic.app.ui.rememberKeptFlag
import com.gagmusic.app.ui.rememberKeptText
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.gagmusic.app.MainViewModel
import com.gagmusic.app.PlaybackUi
import com.gagmusic.app.data.*
import com.gagmusic.app.ui.ListScreenKeys
import com.gagmusic.app.ui.components.*
import com.gagmusic.app.ui.theme.LocalUniverse

@Composable
fun PlaylistIndex(
    tracks: List<Track>,
    data: LocalData,
    vm: MainViewModel,
    onOpen: (String) -> Unit,
    onCreate: () -> Unit,
) {
    val prefs = LocalContext.current.getSharedPreferences("gagmusic_lists", 0)
    var query by rememberKeptText("query:playlists")
    var searching by rememberKeptFlag("searching:playlists")
    var sort by remember { mutableIntStateOf(prefs.getInt("playlist_sort", 0)) }
    var reverse by remember { mutableStateOf(prefs.getBoolean("playlist_reverse", false)) }
    var sortOpen by remember { mutableStateOf(false) }
    // Only classic lists are read here: a recipe holds no ids of its own and its counter comes
    // from the shared table below, never from a per-card computation while drawing.
    val contents = remember(data.playlists, tracks, data.hidden) {
        data.playlists.filterNot { it.isSmart }.associate { it.id to vm.contentsOf(it) }
    }
    // Smart playlists are not created and not named: they exist while their ingredients do.
    // Everything about them is published whole, computed off the main thread. This screen
    // draws it and nothing else: no computation, no comparison, no album grouping — asking for
    // any of that here is exactly what made the tab stop answering.
    val smartView by vm.smartView.collectAsStateWithLifecycle()
    val smartTable = smartView.table
    var kindFilter by rememberSaveable { mutableIntStateOf(prefs.getInt("playlist_filter", 0)) }
    val classics = data.playlists.filter { !it.isSmart }
    // A stored smart row is only a place to keep a pin, a cover and a scroll position. Its
    // recipe is drawn once, below, so showing the row as well drew every recipe twice — and
    // the row, which stores no tracks, read "0 titres" next to the real count.
    val filteredByKind = data.playlists.filterNot { it.isSmart }.filter { playlist ->
        when (kindFilter) { 1 -> true; 2 -> false; else -> true }
    }
    // The cards, ready and greyed, were decided with the results: one pass, one library,
    // published together. Drawing them cannot start a computation.
    val smartCards = smartView.cards
    val pendingCards = smartView.pending
    val present = smartCards.map { it.recipe } + pendingCards.map { it.recipe }
    // The kind filter only makes sense when both kinds are actually on screen.
    val bothKinds = classics.isNotEmpty() && present.isNotEmpty()
    val visiblePresent = smartCards.filter { card -> kindFilter != 1 && query.normalized() in card.title.normalized() }
    val visiblePending = pendingCards.filter { card -> kindFilter != 1 && query.normalized() in card.title.normalized() }
    val lists = filteredByKind.filter { query.normalized() in it.name.normalized() }.let { lists ->
        when (sort) {
            1 -> lists.sortedBy { it.createdAt }
            2 -> lists.sortedBy { contents[it.id].orEmpty().size }
            3 -> lists.sortedBy { contents[it.id].orEmpty().sumOf { track -> track.durationMs } }
            else -> lists.sortedBy { it.name.normalized() }
        }.let { if (reverse) it.reversed() else it }
    }
    var selected by rememberSaveable { mutableStateOf(emptySet<String>()) }
    var info by remember { mutableStateOf<String?>(null) }
    LazyVerticalGrid(GridCells.Fixed(2), Modifier.fillMaxSize(), state = rememberKeptGridState("playlists"), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(14.dp), contentPadding = PaddingValues(bottom = 24.dp)) {
        item(span = { GridItemSpan(2) }) {
            Column {
                val classic = classics.size
                PageTitle(
                    "Playlists",
                    buildString {
                        append("$classic classique(s)")
                        // Said plainly: these are not files or choices, they are what the library
                        // currently allows the recipes to produce.
                        // Counted once each, present or stored: the two are the same recipe.
                        if (smartCards.isNotEmpty()) append(" · ${smartCards.size} intelligente(s) disponible(s)")
                    },
                ) {
                    IconButton(onCreate, Modifier.testTag("playlist_create")) { Icon(Icons.Outlined.Add, "Créer une playlist") }
                    IconButton({ searching = !searching }) { Icon(Icons.Outlined.Search, "Rechercher") }
                    Box {
                        IconButton({ sortOpen = true }) { Icon(Icons.Outlined.Sort, "Trier les playlists") }
                        DropdownMenu(sortOpen, { sortOpen = false }) {
                            listOf("Nom", "Date de création", "Nombre de titres", "Durée").forEachIndexed { index, name -> DropdownMenuItem({ Text((if (sort == index) "✓ " else "") + name) }, { sort = index; prefs.edit().putInt("playlist_sort", index).apply(); sortOpen = false }) }
                            DropdownMenuItem({ Text(if (reverse) "Décroissant ↓" else "Croissant ↑") }, { reverse = !reverse; prefs.edit().putBoolean("playlist_reverse", reverse).apply(); sortOpen = false })
                        }
                    }
                }
                if (searching) SearchField(query, { query = it }, "Nom de la playlist")
                // The filters appear only when both kinds exist, as the design requires.
                // Three chips on one line at 20 dp margins is wider than a phone once the theme
                // grows the text. They scroll sideways instead of losing their last label, and
                // nothing is cut: a chip that ends off-screen reads as a broken button.
                if (bothKinds) Row(
                    Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 2.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    listOf("Toutes", "Classiques", "Intelligentes").forEachIndexed { index, label ->
                        FilterChip(
                            selected = kindFilter == index,
                            onClick = { kindFilter = index; prefs.edit().putInt("playlist_filter", index).apply() },
                            label = { Text(label, maxLines = 1) },
                            modifier = Modifier.testTag("playlist_filter_$index"),
                        )
                    }
                }
                if (selected.isNotEmpty()) Row(Modifier.padding(horizontal = 20.dp)) {
                    TextButton({ vm.next(lists.filter { it.id in selected }.flatMap { contents[it.id].orEmpty() }); selected = emptySet() }) { Text("Lire ensuite (${selected.size})") }
                    TextButton({ selected = emptySet() }) { Text("Quitter") }
                }
            }
        }
        items(lists, key = { it.id }) { playlist ->
            val available = contents[playlist.id].orEmpty()
            Box(Modifier.padding(start = if (lists.indexOf(playlist) % 2 == 0) 20.dp else 0.dp, end = if (lists.indexOf(playlist) % 2 != 0) 20.dp else 0.dp)) {
                EntityCard(playlist.name, "${available.size} titres · ${totalDurationLabel(available.sumOf { it.durationMs })}", playlist.cover ?: available.firstOrNull()?.artwork,
                    selected = playlist.id in selected,
                    onClick = { if (selected.isEmpty()) onOpen(playlist.id) else selected = if (playlist.id in selected) selected - playlist.id else selected + playlist.id },
                    onLongClick = { selected = selected + playlist.id }, onNext = { vm.next(available) }, onInfo = { info = "${playlist.name}\n${available.size} titres disponibles\n${playlist.trackIds.size - available.size} référence(s) non affichée(s)\nLes fichiers audio ne sont pas copiés." },
                    onPlay = { vm.play(available, sourcePlaylist = playlist.id) },
                    badge = when {
                        playlist.isSmart -> "Intelligente"
                        playlist.pinnedAt != null -> "Épinglée"
                        else -> null
                    })
            }
        }
        // One card per recipe whose conditions hold. Touching it opens it, the play button
        // starts it, and nothing about it is ever named or saved by hand.
        items(visiblePresent, key = { "present:${it.recipe.name}" }) { card ->
            val recipe = card.recipe
            val available = card.tracks
            val cardId = card.rowId
            val index = visiblePresent.indexOf(card)
            Box(Modifier.padding(start = if (index % 2 == 0) 20.dp else 0.dp, end = if (index % 2 != 0) 20.dp else 0.dp)) {
                EntityCard(
                    recipe.title,
                    "${available.size} titres · ${totalDurationLabel(available.sumOf { it.durationMs })}",
                    vm.smartCoverOf(recipe) ?: available.firstOrNull()?.artwork,
                    onClick = { onOpen(cardId ?: vm.ensureSmartPlaylist(recipe).id) },
                    onNext = { vm.next(available) },
                    onInfo = { info = "${recipe.title}\n${recipe.summary}\n${available.size} titre(s) calculé(s) maintenant, sans copie de fichier." },
                    onPlay = { vm.play(available, sourcePlaylist = cardId ?: vm.ensureSmartPlaylist(recipe).id) },
                    badge = "Intelligente",
                )
            }
        }
        // Greyed recipes come last, after every real card: they inform without taking the
        // place of what the listener actually built or can already play.
        if (kindFilter != 1) items(visiblePending, key = { "pending:${it.recipe.name}" }) { card ->
            val index = visiblePresent.size + visiblePending.indexOf(card)
            Box(Modifier.padding(start = if (index % 2 == 0) 20.dp else 0.dp, end = if (index % 2 != 0) 20.dp else 0.dp)) {
                SmartPendingTile(card)
            }
        }
        if (!smartView.ready) item(span = { GridItemSpan(2) }) {
            Row(Modifier.fillMaxWidth().padding(20.dp), verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                Spacer(Modifier.width(12.dp))
                Text("Préparation de vos playlists intelligentes…", style = MaterialTheme.typography.bodySmall)
            }
        }
        if (smartView.ready && lists.isEmpty() && visiblePresent.isEmpty() && visiblePending.isEmpty()) item(span = { GridItemSpan(2) }) { EmptyState(if (query.isBlank()) "Faites place à vos envies" else "Aucun résultat", "Créez une playlist, ajoutez vos morceaux et retrouvez-la hors ligne. Aucun fichier n’est copié.", Icons.Outlined.PlaylistAdd, action = { Button(onCreate) { Text("Créer une playlist") } }) }
        item(span = { GridItemSpan(2) }) { Notice("Les playlists intelligentes n’ont pas de nom à choisir et ne se créent pas : chacune porte le nom de sa recette et apparaît dès que votre bibliothèque a de quoi la remplir — le cœur, l’historique, les sorties regroupées. Elle disparaît d’elle-même si ces conditions ne tiennent plus, et ne copie aucun fichier.") }
    }
    info?.let { AlertDialog(onDismissRequest = { info = null }, title = { Text("Informations") }, text = { Text(it) }, confirmButton = { TextButton({ info = null }) { Text("Fermer") } }) }
}

@Composable
fun PlaylistDetail(playlist: LocalPlaylist, tracks: List<Track>, data: LocalData, playback: PlaybackUi, vm: MainViewModel, actions: TrackActions, onBack: () -> Unit, onAddTracks: () -> Unit, onCover: () -> Unit, onDelete: () -> Unit) {
    var menu by remember { mutableStateOf(false) }
    var rename by remember { mutableStateOf(false) }
    var newName by remember(playlist.name) { mutableStateOf(playlist.name) }
    var reorder by remember { mutableStateOf(false) }
    // A smart list has no order and no membership of its own: its titles are computed from the
    // library every time it is opened, so reordering and manual removal would have nothing to act on.
    val smart = playlist.smart
    // The published table first: it is already computed off the main thread. A recipe with
    // settings of its own has no entry there and is computed for itself.
    val smartView by vm.smartView.collectAsStateWithLifecycle()
    val smartResults = smartView.table
    val smartResult = remember(smart, smartResults) { smart?.let { spec -> vm.smartResultFor(spec, smartResults) } }
    val byId = remember(tracks, data.hidden) { playableTracks(tracks, data.hidden).associateBy { it.id } }
    val available = remember(playlist.trackIds, byId, smartResult) {
        smartResult?.tracks ?: playlist.trackIds.mapNotNull { byId[it] }
    }
    val missing = if (smart != null) 0 else playlist.trackIds.count { id -> data.hidden.let { id !in it } && tracks.none { it.id == id } }
    val renewal = if (smart?.recipe?.name != "SIGNATURE_NOVA") null else remember(data.events) {
        data.events.minOfOrNull { it.at }?.let { first ->
            val day = java.time.Instant.ofEpochMilli(first).atZone(java.time.ZoneId.systemDefault()).toLocalDate()
            signatureRenewalDays(java.time.temporal.ChronoUnit.DAYS.between(day, java.time.LocalDate.now()))
        }
    }
    val hero = PlaylistHeroData(
        name = playlist.name,
        // A cover the person chose stands alone; otherwise the first albums melt together.
        arts = playlist.cover?.let { listOf(it) } ?: available.mapNotNull { it.artwork?.takeIf { art -> art.isNotEmpty() } }.distinct().take(4),
        count = "${available.size} titre${if (available.size > 1) "s" else ""} · ${totalDurationLabel(available.sumOf { it.durationMs })}",
        renewal = renewal?.let { "Renouvelée dans $it jour${if (it > 1) "s" else ""}" },
        onKeepCopy = if (smart == null) null else ({
            val date = java.time.LocalDate.now().format(java.time.format.DateTimeFormatter.ofPattern("d MMM", java.util.Locale.FRENCH))
            vm.savePlaylist(playlist.copy(id = java.util.UUID.randomUUID().toString(), name = "${playlist.name} · $date",
                trackIds = available.map { it.id }, createdAt = System.currentTimeMillis(), pinnedAt = null, smart = null))
            vm.message("Copie gardée dans vos playlists")
        }),
    )
    TrackListScreen(if (smart != null) "Playlist intelligente" else "Playlist", available, data, playback, vm, actions, onBack = onBack, sourcePlaylist = playlist.id, fixedOrder = true, screenKey = ListScreenKeys.playlist(playlist.id),
        hero = hero,
        // A computed list keeps refusing the shuffle mode: its copy is mixed once instead.
        onHeroShuffle = { queue -> if (smart == null) vm.play(queue, shuffled = true, sourcePlaylist = playlist.id) else vm.play(queue.shuffled(), sourcePlaylist = playlist.id) },
        below = { track -> if (smart?.recipe == com.gagmusic.app.data.SmartRecipe.CAMELEON) ReactionButtons(playlist, track, vm) },
        extraActions = {
            Box {
                IconButton({ menu = true }) { Icon(Icons.Outlined.MoreVert, "Actions de la playlist") }
                DropdownMenu(menu, { menu = false }) {
                    // A recipe carries its own name: renaming it would break the one thing the
                    // user recognises, and duplicating it would create a second identical card.
                    if (smart == null) DropdownMenuItem({ Text("Renommer") }, { menu = false; rename = true })
                    if (smart == null) DropdownMenuItem({ Text("Réorganiser les morceaux") }, { menu = false; reorder = true })
                    else DropdownMenuItem({ Text("Recalculer maintenant") }, { menu = false; vm.message("${smartResults[smart.recipe]?.tracks?.size ?: 0} titre(s) recalculés") })
                    DropdownMenuItem({ Text("Choisir une couverture locale") }, { menu = false; onCover() })
                    DropdownMenuItem({ Text(if (playlist.pinnedAt != null) "Désépingler de l’Accueil" else "Épingler à l’Accueil") }, { menu = false; vm.savePlaylist(playlist.copy(pinnedAt = if (playlist.pinnedAt != null) null else System.currentTimeMillis())) })
                    if (smart == null) DropdownMenuItem({ Text("Dupliquer") }, { menu = false
                        vm.savePlaylist(playlist.copy(id = java.util.UUID.randomUUID().toString(), name = playlist.name + " — copie", createdAt = System.currentTimeMillis(), pinnedAt = null))
                        vm.message("Copie créée") })
                    // Deleting a recipe is meaningless: it disappears when its ingredients do.
                    if (smart == null) DropdownMenuItem({ Text("Supprimer la playlist") }, { menu = false; onDelete() })
                }
            }
        }, header = {
            item {
                Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    if (playlist.pinnedAt != null) Text("Épinglée à l’Accueil", style = MaterialTheme.typography.bodySmall)
                    if (smartResult != null) {
                        if (smartResult.note.isNotBlank()) Text(smartResult.note, style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center)
                    } else OutlinedButton(onAddTracks, Modifier.padding(vertical = 8.dp)) { Icon(Icons.Outlined.PlaylistAdd, null); Spacer(Modifier.width(8.dp)); Text("Ajouter des morceaux") }
                }
            }
            if (smart != null) item { NewRecipeControls(playlist, available, tracks, vm) }
            if (missing > 0) item { Notice("$missing référence(s) non disponible(s) ou hors filtre. Elles restent enregistrées sans être proposées à la lecture.") }
        })
    if (rename) AlertDialog(onDismissRequest = { rename = false }, title = { Text("Renommer la playlist") }, text = { OutlinedTextField(newName, { newName = it.take(100) }, singleLine = true, label = { Text("Nom") }) }, confirmButton = { TextButton({ vm.savePlaylist(playlist.copy(name = newName.trim())); rename = false }, enabled = newName.isNotBlank()) { Text("Enregistrer") } }, dismissButton = { TextButton({ rename = false }) { Text("Annuler") } })
    if (reorder) ReorderSheet(playlist, tracks, { reorder = false }) { ids -> vm.savePlaylist(playlist.copy(trackIds = ids)); reorder = false }
}

/**
 * A verified recipe that cannot produce anything yet.
 *
 * Greyed, never clickable, and it says why in one sentence — "dans 12 jours", "7 écoutes sur
 * 10". Shown in the same grid as the others so nothing is anonymously missing, but placed last
 * and muted so it never competes with a card that actually plays.
 */
@Composable
private fun SmartPendingTile(card: MainViewModel.SmartPendingCard) {
    val theme = LocalUniverse.current
    Column(Modifier.graphicsLayer(alpha = .55f)) {
        GagCard(Modifier.fillMaxWidth()) {
            Box(Modifier.padding(8.dp)) {
                Box(
                    Modifier.fillMaxWidth().aspectRatio(1f).clip(MaterialTheme.shapes.medium)
                        .background(theme.surface),
                    contentAlignment = Alignment.Center,
                ) { Icon(Icons.Outlined.Lock, null, tint = theme.primary.copy(alpha = .5f), modifier = Modifier.size(30.dp)) }
                Surface(Modifier.align(Alignment.TopEnd).padding(6.dp), color = theme.background.copy(alpha = .9f), shape = MaterialTheme.shapes.small) {
                    Text("Intelligente", Modifier.padding(horizontal = 7.dp, vertical = 3.dp), style = MaterialTheme.typography.labelSmall)
                }
            }
            Text(card.title, Modifier.padding(horizontal = 12.dp), style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(card.reason, Modifier.padding(start = 12.dp, end = 12.dp, top = 3.dp, bottom = 14.dp), style = MaterialTheme.typography.bodySmall, maxLines = 3, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun ReorderSheet(playlist: LocalPlaylist, tracks: List<Track>, onDismiss: () -> Unit, onSave: (List<String>) -> Unit) {
    var ids by remember { mutableStateOf(playlist.trackIds) }
    val titles = remember(tracks) { tracks.associate { it.id to it.title } }
    fun move(id: String, delta: Int) {
        val from = ids.indexOf(id)
        val to = from + delta
        if (from >= 0 && to in ids.indices) ids = ids.toMutableList().apply { add(to, removeAt(from)) }
    }
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.fillMaxHeight(.85f)) {
            Text("Réorganiser", Modifier.padding(horizontal = 20.dp), style = MaterialTheme.typography.titleLarge)
            Text("Utilisez la poignée ou les flèches. La file en cours ne change pas.", Modifier.padding(20.dp), style = MaterialTheme.typography.bodySmall)
            LazyColumn(Modifier.weight(1f)) {
                itemsIndexed(ids, key = { _, id -> id }) { index, id ->
                    val latestMove by rememberUpdatedState<(Int) -> Unit> { delta -> move(id, delta) }
                    Row(Modifier.fillMaxWidth().heightIn(min = 64.dp).padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                        var drag by remember { mutableFloatStateOf(0f) }
                        Icon(Icons.Outlined.DragHandle, "Déplacer ce morceau", Modifier.size(48.dp).padding(12.dp).pointerInput(id) {
                            detectDragGestures(onDragEnd = { drag = 0f }, onDragCancel = { drag = 0f }) { change, amount ->
                                change.consume(); drag += amount.y
                                if (drag > 60.dp.toPx()) { latestMove(1); drag = 0f }
                                if (drag < -60.dp.toPx()) { latestMove(-1); drag = 0f }
                            }
                        })
                        Text(titles[id] ?: "Référence non affichée", Modifier.weight(1f), maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                        IconButton({ move(id, -1) }, enabled = index > 0) { Icon(Icons.Outlined.ArrowUpward, "Monter") }
                        IconButton({ move(id, 1) }, enabled = index < ids.lastIndex) { Icon(Icons.Outlined.ArrowDownward, "Descendre") }
                    }
                }
            }
            Button({ onSave(ids) }, Modifier.fillMaxWidth().padding(20.dp)) { Text("Enregistrer l’ordre") }
        }
    }
}
