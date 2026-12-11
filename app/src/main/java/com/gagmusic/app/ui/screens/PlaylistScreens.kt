@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
package com.gagmusic.app.ui.screens

import androidx.compose.foundation.clickable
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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
    /** Another screen asked for the smart tour; the flag is consumed by opening it. */
    smartRequest: Boolean = false,
    onSmartHandled: () -> Unit = {},
) {
    val prefs = LocalContext.current.getSharedPreferences("gagmusic_lists", 0)
    var query by rememberSaveable { mutableStateOf("") }
    var searching by rememberSaveable { mutableStateOf(false) }
    var sort by remember { mutableIntStateOf(prefs.getInt("playlist_sort", 0)) }
    var reverse by remember { mutableStateOf(prefs.getBoolean("playlist_reverse", false)) }
    var sortOpen by remember { mutableStateOf(false) }
    // A smart list holds no ids of its own: its tracks are computed when the card is drawn,
    // which is also what makes its counters always describe the library as it is now.
    val contents = remember(data.playlists, tracks, data.favorites, data.events, data.hidden, data.catalog) {
        data.playlists.associate { it.id to vm.contentsOf(it) }
    }
    var kindFilter by rememberSaveable { mutableIntStateOf(prefs.getInt("playlist_filter", 0)) }
    val bothKinds = data.playlists.any { it.isSmart } && data.playlists.any { !it.isSmart }
    val filteredByKind = data.playlists.filter { playlist ->
        when (kindFilter) { 1 -> !playlist.isSmart; 2 -> playlist.isSmart; else -> true }
    }
    val lists = filteredByKind.filter { query.normalized() in it.name.normalized() }.let { lists ->
        when (sort) {
            1 -> lists.sortedBy { it.createdAt }
            2 -> lists.sortedBy { contents[it.id].orEmpty().size }
            3 -> lists.sortedBy { contents[it.id].orEmpty().sumOf { track -> track.durationMs } }
            else -> lists.sortedBy { it.name.normalized() }
        }.let { if (reverse) it.reversed() else it }
    }
    var selected by remember { mutableStateOf(emptySet<String>()) }
    var info by remember { mutableStateOf<String?>(null) }
    // The creation tour the design fixes: name, then the recipe, then its settings, then a
    // preview of the tracks and their duration, then saving. Nothing is created before the end.
    var smartWizard by remember { mutableStateOf(false) }
    LaunchedEffect(smartRequest) {
        if (smartRequest) { smartWizard = true; onSmartHandled() }
    }
    LazyVerticalGrid(GridCells.Fixed(2), Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(14.dp), contentPadding = PaddingValues(bottom = 24.dp)) {
        item(span = { GridItemSpan(2) }) {
            Column {
                val classic = data.playlists.count { !it.isSmart }
                val smart = data.playlists.count { it.isSmart }
                PageTitle(
                    "Playlists",
                    buildString {
                        append("$classic classique(s)")
                        if (smart > 0) append(" · $smart intelligente(s)")
                    },
                ) {
                    var createMenu by remember { mutableStateOf(false) }
                    Box {
                        IconButton({ createMenu = true }, Modifier.testTag("playlist_create")) { Icon(Icons.Outlined.Add, "Créer une playlist") }
                        DropdownMenu(createMenu, { createMenu = false }) {
                            DropdownMenuItem({ Text("Playlist classique") }, { createMenu = false; onCreate() })
                            DropdownMenuItem({ Text("Playlist intelligente") }, { createMenu = false; smartWizard = true })
                        }
                    }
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
                if (bothKinds) Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 2.dp)) {
                    listOf("Toutes", "Classiques", "Intelligentes").forEachIndexed { index, label ->
                        FilterChip(
                            selected = kindFilter == index,
                            onClick = { kindFilter = index; prefs.edit().putInt("playlist_filter", index).apply() },
                            label = { Text(label) },
                            modifier = Modifier.padding(end = 8.dp).testTag("playlist_filter_$index"),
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
        if (lists.isEmpty()) item(span = { GridItemSpan(2) }) { EmptyState(if (query.isBlank()) "Faites place à vos envies" else "Aucun résultat", "Créez une playlist, ajoutez vos morceaux et retrouvez-la hors ligne. Aucun fichier n’est copié.", Icons.Outlined.PlaylistAdd, action = { Button(onCreate) { Text("Créer une playlist") } }) }
        item(span = { GridItemSpan(2) }) { Notice("Une playlist intelligente ne copie aucun fichier : elle recalcule ses titres à partir de vos règles, du cœur, de l’historique et de la bibliothèque. Les recettes dont la méthode de calcul n’est pas validée sont proposées avec leur explication et ne rendent aucun résultat inventé.") }
    }
    info?.let { AlertDialog(onDismissRequest = { info = null }, title = { Text("Informations") }, text = { Text(it) }, confirmButton = { TextButton({ info = null }) { Text("Fermer") } }) }
    if (smartWizard) SmartWizard(tracks, data, vm, onDismiss = { smartWizard = false }) { playlist ->
        smartWizard = false
        vm.savePlaylist(playlist)
        vm.message("Playlist intelligente créée · recalculée à chaque ouverture")
        onOpen(playlist.id)
    }
}

/**
 * Creating a smart playlist: name, recipe, settings, preview, save.
 *
 * The gallery shows every kept recipe. Those whose method is not validated stay visible with
 * their explanation, but cannot be chosen: removing them would hide decisions already taken,
 * and offering them would promise a list that would always be empty.
 */
@Composable
private fun SmartWizard(
    tracks: List<Track>,
    data: LocalData,
    vm: MainViewModel,
    onDismiss: () -> Unit,
    onConfirm: (LocalPlaylist) -> Unit,
) {
    var step by remember { mutableIntStateOf(0) }
    var name by remember { mutableStateOf("") }
    var recipe by remember { mutableStateOf<SmartRecipe?>(null) }
    var limit by remember { mutableStateOf("") }
    var seed by remember { mutableStateOf("") }
    var second by remember { mutableStateOf("") }
    val universe = LocalUniverse.current

    val spec = recipe?.let {
        SmartSpec(it, SmartParams(limit.trim().toIntOrNull(), seed.trim(), second.trim()))
    }
    val preview = remember(spec, tracks, data.favorites, data.events) {
        spec?.let { s ->
            SmartPlaylists.compute(
                s,
                SmartLibrary(tracks, data.favorites, data.events, albumGroups(tracks, data.catalog), data.hidden),
            )
        }
    }
    val artists = remember(tracks) { tracks.map { it.artist }.filter { it.isNotBlank() }.distinct().sorted() }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(when (step) { 0 -> "Nom de la playlist"; 1 -> "Choisir une recette"; else -> "Réglages et aperçu" }) },
        text = {
            Column(Modifier.heightIn(max = 480.dp).verticalScroll(rememberScrollState())) {
                when (step) {
                    0 -> OutlinedTextField(
                        name, { name = it.take(80) }, singleLine = true,
                        label = { Text("Nom") }, modifier = Modifier.fillMaxWidth().testTag("smart_name"),
                    )
                    1 -> {
                        Text("Dix-sept recettes sont retenues. Onze se calculent dès maintenant ; les autres attendent une méthode validée et ne produiront aucun résultat inventé.", style = MaterialTheme.typography.bodySmall)
                        Spacer(Modifier.height(8.dp))
                        SmartRecipe.available.forEach { value ->
                            Row(
                                Modifier.fillMaxWidth().clickable { recipe = value }.padding(vertical = 6.dp),
                                verticalAlignment = Alignment.Top,
                            ) {
                                RadioButton(recipe == value, { recipe = value })
                                Column(Modifier.weight(1f)) {
                                    Text(value.title, style = MaterialTheme.typography.titleSmall)
                                    Text(value.summary, style = MaterialTheme.typography.bodySmall, color = universe.text.copy(alpha = .72f))
                                }
                            }
                        }
                        Spacer(Modifier.height(10.dp))
                        Text("Retenues, en attente de méthode", style = MaterialTheme.typography.labelLarge)
                        SmartRecipe.later.forEach { value ->
                            Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.Top) {
                                Column(Modifier.weight(1f)) {
                                    Text(value.title, style = MaterialTheme.typography.titleSmall, color = universe.text.copy(alpha = .55f))
                                    Text(value.summary, style = MaterialTheme.typography.bodySmall, color = universe.text.copy(alpha = .5f))
                                }
                            }
                        }
                    }
                    else -> {
                        Text(recipe?.title.orEmpty(), style = MaterialTheme.typography.titleMedium)
                        Text(recipe?.summary.orEmpty(), style = MaterialTheme.typography.bodySmall)
                        Spacer(Modifier.height(10.dp))
                        OutlinedTextField(
                            limit, { limit = it.filter(Char::isDigit).take(3) }, singleLine = true,
                            label = { Text("Nombre maximal de titres (facultatif)") }, modifier = Modifier.fillMaxWidth(),
                        )
                        if (recipe == SmartRecipe.CONSTELLATION || recipe == SmartRecipe.TERRAIN_D_ENTENTE) {
                            Spacer(Modifier.height(8.dp))
                            ArtistPicker("Artiste de départ", seed, artists) { seed = it }
                        }
                        if (recipe == SmartRecipe.TERRAIN_D_ENTENTE) {
                            Spacer(Modifier.height(8.dp))
                            ArtistPicker("Second univers", second, artists) { second = it }
                        }
                        Spacer(Modifier.height(12.dp))
                        val result = preview
                        Text(
                            if (result == null) "" else "${result.tracks.size} titre(s) · ${totalDurationLabel(result.tracks.sumOf { it.durationMs })}",
                            style = MaterialTheme.typography.titleSmall,
                        )
                        if (result != null && result.note.isNotBlank()) Text(result.note, style = MaterialTheme.typography.bodySmall, color = universe.text.copy(alpha = .75f))
                        result?.tracks?.take(8)?.forEach { track ->
                            Text("• ${track.title} — ${track.artist}", style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        if ((result?.tracks?.size ?: 0) > 8) Text("… et ${result!!.tracks.size - 8} autre(s)", style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        },
        confirmButton = {
            when (step) {
                0 -> TextButton({ step = 1 }, enabled = name.isNotBlank()) { Text("Continuer") }
                1 -> TextButton({ step = 2 }, enabled = recipe != null) { Text("Continuer") }
                else -> TextButton({
                    val chosen = recipe ?: return@TextButton
                    onConfirm(LocalPlaylist(SmartPlaylists.newId(), name.trim(), emptyList(), System.currentTimeMillis(), smart = spec))
                }, Modifier.testTag("smart_save")) { Text("Enregistrer") }
            }
        },
        dismissButton = {
            if (step == 0) TextButton(onDismiss) { Text("Annuler") }
            else TextButton({ step -= 1 }) { Text("Retour") }
        },
    )
}

@Composable
private fun ArtistPicker(label: String, value: String, artists: List<String>, onPick: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        OutlinedButton({ open = true }, Modifier.fillMaxWidth()) {
            Text(if (value.isBlank()) label else "$label : $value", maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        DropdownMenu(open, { open = false }) {
            artists.take(60).forEach { artist ->
                DropdownMenuItem({ Text(artist, maxLines = 1) }, { onPick(artist); open = false })
            }
        }
    }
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
    val computed = remember(smart, tracks, data.favorites, data.events) {
        if (smart == null) emptyList<SmartResult>() else listOf(
            SmartPlaylists.compute(smart, SmartLibrary(tracks, data.favorites, data.events, albumGroups(tracks, data.catalog), data.hidden)),
        )
    }
    val smartResult = computed.firstOrNull()
    val byId = remember(tracks, data.hidden) { playableTracks(tracks, data.hidden).associateBy { it.id } }
    val available = remember(playlist.trackIds, byId, smartResult) {
        smartResult?.tracks ?: playlist.trackIds.mapNotNull { byId[it] }
    }
    val missing = if (smart != null) 0 else playlist.trackIds.count { id -> data.hidden.let { id !in it } && tracks.none { it.id == id } }
    TrackListScreen("Playlist", available, data, playback, vm, actions, onBack = onBack, sourcePlaylist = playlist.id, fixedOrder = true, screenKey = ListScreenKeys.playlist(playlist.id),
        extraActions = {
            Box {
                IconButton({ menu = true }) { Icon(Icons.Outlined.MoreVert, "Actions de la playlist") }
                DropdownMenu(menu, { menu = false }) {
                    DropdownMenuItem({ Text("Renommer") }, { menu = false; rename = true })
                    if (smart == null) DropdownMenuItem({ Text("Réorganiser les morceaux") }, { menu = false; reorder = true })
                    else DropdownMenuItem({ Text("Recalculer maintenant") }, { menu = false; vm.message("${SmartPlaylists.compute(smart, SmartLibrary(tracks, data.favorites, data.events, albumGroups(tracks, data.catalog), data.hidden)).tracks.size} titre(s) recalculés") })
                    DropdownMenuItem({ Text("Choisir une couverture locale") }, { menu = false; onCover() })
                    DropdownMenuItem({ Text(if (playlist.pinnedAt != null) "Désépingler de l’Accueil" else "Épingler à l’Accueil") }, { menu = false; vm.savePlaylist(playlist.copy(pinnedAt = if (playlist.pinnedAt != null) null else System.currentTimeMillis())) })
                    DropdownMenuItem({ Text("Dupliquer") }, { menu = false
                        // A duplicate keeps the recipe and its settings: that is what makes it useful.
                        vm.savePlaylist(playlist.copy(id = java.util.UUID.randomUUID().toString(), name = playlist.name + " — copie", createdAt = System.currentTimeMillis(), pinnedAt = null, trackIds = if (smart != null) emptyList() else playlist.trackIds))
                        vm.message("Copie créée") })
                    DropdownMenuItem({ Text("Supprimer la playlist") }, { menu = false; onDelete() })
                }
            }
        }, header = {
            item {
                Column(Modifier.fillMaxWidth().padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Artwork(playlist.cover ?: available.firstOrNull()?.artwork, playlist.name, Modifier.fillMaxWidth(.7f).aspectRatio(1f))
                    Spacer(Modifier.height(16.dp)); Text(playlist.name, style = MaterialTheme.typography.headlineMedium)
                    if (playlist.pinnedAt != null) Text("Épinglée à l’Accueil", style = MaterialTheme.typography.bodySmall)
                    if (smartResult != null) {
                        Text(
                            "${smartResult.tracks.size} titre(s) · ${totalDurationLabel(smartResult.tracks.sumOf { it.durationMs })} · recalculés à chaque ouverture",
                            style = MaterialTheme.typography.bodySmall,
                            textAlign = TextAlign.Center,
                        )
                        if (smartResult.note.isNotBlank()) Text(smartResult.note, style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 6.dp))
                    } else OutlinedButton(onAddTracks, Modifier.padding(top = 12.dp)) { Icon(Icons.Outlined.PlaylistAdd, null); Spacer(Modifier.width(8.dp)); Text("Ajouter des morceaux") }
                }
            }
            if (missing > 0) item { Notice("$missing référence(s) non disponible(s) ou hors filtre. Elles restent enregistrées sans être proposées à la lecture.") }
        })
    if (rename) AlertDialog(onDismissRequest = { rename = false }, title = { Text("Renommer la playlist") }, text = { OutlinedTextField(newName, { newName = it.take(100) }, singleLine = true, label = { Text("Nom") }) }, confirmButton = { TextButton({ vm.savePlaylist(playlist.copy(name = newName.trim())); rename = false }, enabled = newName.isNotBlank()) { Text("Enregistrer") } }, dismissButton = { TextButton({ rename = false }) { Text("Annuler") } })
    if (reorder) ReorderSheet(playlist, tracks, { reorder = false }) { ids -> vm.savePlaylist(playlist.copy(trackIds = ids)); reorder = false }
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
