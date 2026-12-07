@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
package com.gagmusic.app.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.gagmusic.app.ui.rememberKeptListState
import com.gagmusic.app.MainViewModel
import com.gagmusic.app.PlaybackUi
import com.gagmusic.app.data.*
import com.gagmusic.app.ui.ListScreenKeys
import com.gagmusic.app.ui.components.*
import com.gagmusic.app.ui.theme.LocalUniverse
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.foundation.background

@Composable
fun CatalogScreen(artists: Boolean, tracks: List<Track>, data: LocalData, vm: MainViewModel, onArtist: (String) -> Unit, onAlbum: (String) -> Unit, onAdd: (List<Track>) -> Unit,
                  index: CatalogIndex? = null) {
    // Reuse the caller's derivation when it was already computed; fall back to a local one
    // so the screen still works on its own (previews, tests).
    val computed = remember(tracks, data.catalog, index) { index ?: CatalogIndex.of(tracks, data.catalog) }
    val artistList = computed.artists
    val albumList = computed.albums
    val preferences = LocalContext.current.getSharedPreferences("gagmusic_catalog", 0)
    val preferenceKey = if (artists) "artists_sort" else "albums_sort"
    var query by rememberSaveable(artists) { mutableStateOf("") }
    var searching by rememberSaveable(artists) { mutableStateOf(false) }
    var sortName by rememberSaveable(artists) { mutableStateOf(preferences.getString(preferenceKey, CatalogSort.NAME_ASC.name)!!) }
    val sort = runCatching { CatalogSort.valueOf(sortName) }.getOrDefault(CatalogSort.NAME_ASC)
    var sortOpen by remember { mutableStateOf(false) }
    var kindOpen by remember { mutableStateOf(false) }
    var kindName by rememberSaveable { mutableStateOf("ALL") }
    var selected by remember(artists) { mutableStateOf(emptySet<String>()) }
    var info by remember { mutableStateOf<String?>(null) }
    var grouping by remember { mutableStateOf(false) }
    val artistResults = sortCatalog(artistList.filter { query.normalized() in it.name.normalized() }, sort, { it.name }, { it.tracks.size })
    val albumResults = sortCatalog(albumList.filter { group ->
        group.kind !in setOf(ReleaseKind.SINGLE, ReleaseKind.COMPILATION) && (kindName == "ALL" || group.kind.name == kindName) &&
            group.editions.any { query.normalized() in (it.name + " " + it.artist).normalized() }
    }, sort, { it.name }, { it.tracks.size })
    val selectedAlbums = albumResults.filter { it.id in selected }
    val selectedTracks = (if (artists) artistResults.filter { it.id in selected }.flatMap { it.tracks } else selectedAlbums.flatMap { it.tracks }).distinctBy { it.id }
    fun select(id: String) { selected = if (id in selected) selected - id else selected + id }
    LazyVerticalGrid(GridCells.Fixed(2), Modifier.fillMaxSize().testTag(if (artists) "artist_catalog" else "album_catalog"), contentPadding = PaddingValues(bottom = 24.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        item(span = { GridItemSpan(2) }) {
            Column {
                PageTitle(if (selected.isEmpty()) if (artists) "Artistes" else "Albums" else "${selected.size} sélectionné(s)", "${if (artists) artistResults.size else albumResults.size} ${if (artists) "artistes" else "sorties locales"}") {
                    if (selected.isNotEmpty()) IconButton({ selected = emptySet() }) { Icon(Icons.Outlined.Close, "Quitter la sélection") }
                    else {
                        IconButton({ searching = !searching }) { Icon(Icons.Outlined.Search, "Rechercher") }
                        Box {
                            IconButton({ sortOpen = true }, Modifier.testTag("catalog_sort")) { Icon(Icons.Outlined.Sort, "Trier par nom ou nombre de titres") }
                            DropdownMenu(sortOpen, { sortOpen = false }) {
                                CatalogSort.entries.forEach { value -> DropdownMenuItem({ Text((if (sort == value) "✓ " else "") + value.label) }, {
                                    sortName = value.name; preferences.edit().putString(preferenceKey, value.name).apply(); sortOpen = false
                                }, modifier = Modifier.testTag("catalog_sort_${value.name}")) }
                            }
                        }
                        if (!artists) Box {
                            IconButton({ kindOpen = true }) { Icon(Icons.Outlined.FilterList, "Filtrer les types de sorties") }
                            DropdownMenu(kindOpen, { kindOpen = false }) {
                                DropdownMenuItem({ Text("Tous les types de cet index") }, { kindName = "ALL"; kindOpen = false; selected = emptySet() })
                                listOf(ReleaseKind.ALBUM, ReleaseKind.EP, ReleaseKind.MIXTAPE, ReleaseKind.UNKNOWN).forEach { value -> DropdownMenuItem({ Text(value.label) }, { kindName = value.name; kindOpen = false; selected = emptySet() }) }
                            }
                        }
                    }
                }
                if (searching) SearchField(query, { query = it; selected = emptySet() }, if (artists) "Nom de l’artiste" else "Album, édition ou artiste")
                if (!artists) Notice("Une carte par groupe d’éditions identifié ou confirmé. Relations demandées, identifiants locaux et preuves d’enregistrement partagées ; types lus dans les tags ou choisis localement : un album avec un seul fichier ne devient pas un single. Appui long sur plusieurs cartes pour regrouper leurs éditions.")
                if (selected.isNotEmpty()) Column(Modifier.padding(horizontal = 20.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton({ vm.next(selectedTracks); selected = emptySet() }) { Text("Lire ensuite") }
                        OutlinedButton({ onAdd(selectedTracks); selected = emptySet() }) { Text("Ajouter à une playlist") }
                    }
                    if (!artists && selectedAlbums.size > 1) TextButton({ grouping = true }, Modifier.testTag("group_editions")) { Text("Regrouper les éditions") }
                }
            }
        }
        if (artists) items(artistResults, key = { it.id }) { group ->
            Box(Modifier.padding(start = if (artistResults.indexOf(group) % 2 == 0) 20.dp else 0.dp, end = if (artistResults.indexOf(group) % 2 != 0) 20.dp else 0.dp)) {
                EntityCard(group.name, "${plural(group.tracks.size, "titre")} · ${plural(albumList.count { album -> album.editions.any { edition -> edition.tracks.any { song -> group.tracks.any { it.id == song.id } } } }, "sortie")}", artistNote(group, data).portrait, artist = true, selected = group.id in selected,
                    onClick = { if (selected.isNotEmpty()) select(group.id) else onArtist(group.id) }, onLongClick = { select(group.id) }, onNext = { vm.next(group.tracks) }, onInfo = { info = "${group.name}\n${group.tracks.size} morceaux locaux\n${totalDurationLabel(group.tracks.sumOf { it.durationMs })}" })
            }
        } else items(albumResults, key = { it.id }) { group ->
            Box(Modifier.padding(start = if (albumResults.indexOf(group) % 2 == 0) 20.dp else 0.dp, end = if (albumResults.indexOf(group) % 2 != 0) 20.dp else 0.dp)) {
                EntityCard(group.name, "${group.artist}\n${group.kind.label} · ${plural(group.tracks.size, "titre")} · ${plural(group.editions.size, "édition")}", group.artwork, selected = group.id in selected,
                    onClick = { if (selected.isNotEmpty()) select(group.id) else onAlbum(group.id) }, onLongClick = { select(group.id) }, onNext = { vm.next(group.tracks) }, onInfo = { info = albumInformation(group) }, onPlay = { vm.play(group.tracks) })
            }
        }
        if ((artists && artistResults.isEmpty()) || (!artists && albumResults.isEmpty())) item(span = { GridItemSpan(2) }) {
            EmptyState(if (query.isBlank()) "Aucun ${if (artists) "artiste" else "album"} local" else "Aucun résultat", "Les métadonnées de vos fichiers musicaux apparaîtront ici. Les types inconnus restent à préciser, sans classement inventé.", if (artists) Icons.Outlined.PersonOutline else Icons.Outlined.Album)
        }
    }
    if (grouping) GroupEditionsDialog(selectedAlbums, { grouping = false }) { original ->
        vm.groupEditions(selectedAlbums.flatMap { it.editions }.map { it.id }.toSet(), original) { id -> grouping = false; selected = emptySet(); onAlbum(id) }
    }
    info?.let { value -> AlertDialog(onDismissRequest = { info = null }, title = { Text("Informations locales") }, text = { Text(value) }, confirmButton = { TextButton({ info = null }) { Text("Fermer") } }) }
}

@Composable
fun ArtistDetail(group: ArtistGroup, data: LocalData, playback: PlaybackUi, vm: MainViewModel, actions: TrackActions, onBack: () -> Unit, onAlbum: (String) -> Unit, onLibrary: () -> Unit, onPortrait: () -> Unit, onBiography: () -> Unit, onPhotos: () -> Unit, allAlbums: List<AlbumGroup>) {
    val note = artistNote(group, data)
    val automatic by vm.automaticArtists.state.collectAsStateWithLifecycle()
    val universe = LocalUniverse.current
    val list = rememberLazyListState()
    val density = androidx.compose.ui.platform.LocalDensity.current

    // One collapsed state for the three blocks, remembered across visits.
    val openBlocks = rememberSaveable { mutableStateOf(listOf(true, true, false)) }
    fun toggleBlock(index: Int) {
        openBlocks.value = openBlocks.value.toMutableList().also { it[index] = !it[index] }
    }
    var biographyOpen by rememberSaveable { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf(false) }
    var noteEditing by remember { mutableStateOf(false) }
    var legacyOpen by remember { mutableStateOf(false) }

    val catalog = remember(group, allAlbums) { artistCatalog(group, allAlbums) }
    val counts = remember(data.events) { data.events.groupingBy { it.trackId }.eachCount() }
    val top = remember(group, counts) { group.tracks.filter { counts.getOrDefault(it.id, 0) > 0 }.sortedByDescending { counts[it.id] }.take(10) }
    val topSince = remember(data.events) { data.events.minByOrNull { it.at }?.localDate }
    val facts = remember(group, catalog) { artistFacts(group.tracks.size, catalog.releases.size, catalog.firstYear, catalog.lastYear) }
    val mergedKeys = remember(group) { (group.ids + group.id + group.legacyId).toSet() }
    val oldProfiles = remember(group, data) { group.tracks.map { it.artistKey }.distinct().filter { it !in mergedKeys && it in data.artists } }
    val hasBiography = note.biography.isNotBlank()
    val personalNote = note.source == "Note personnelle"
    val sourceLines = remember(note) { note.source.lineSequence().map { it.trim() }.filter { it.isNotBlank() }.toList() }
    val link = remember(note) { sourceLines.firstOrNull { it.startsWith("https://") && runCatching { com.gagmusic.app.enrichment.RemoteSafety.https(it) }.isSuccess } }

    // The banner collapses like a Material large top bar. `collapse` is the shared state
    // that shrinks it; the scroll itself is consumed by the banner so the list does not
    // scroll while the banner is still collapsing, then flows normally.
    val heroPx = with(density) { (ArtistHeroHeight - ArtistPinnedHeight).toPx() }.coerceAtLeast(1f)
    val topBarOffset = remember { mutableFloatStateOf(0f) }
    val heroScroll = remember(heroPx) {
        object : androidx.compose.ui.input.nestedscroll.NestedScrollConnection {
            override fun onPreScroll(available: androidx.compose.ui.geometry.Offset, source: androidx.compose.ui.input.nestedscroll.NestedScrollSource): androidx.compose.ui.geometry.Offset {
                val previous = topBarOffset.floatValue
                val next = (previous + available.y).coerceIn(-heroPx, 0f)
                topBarOffset.floatValue = next
                return androidx.compose.ui.geometry.Offset(0f, next - previous)
            }
        }
    }
    val collapse = (-topBarOffset.floatValue / heroPx).coerceIn(0f, 1f)
    val heightTrim = with(density) { (-topBarOffset.floatValue).toDp() }
    val sectionNumberFormat: (Int) -> String = { if (it == 1) "1 titre" else "$it titres" }

    Box(Modifier.fillMaxSize()) {
        LazyColumn(
            Modifier.fillMaxSize().nestedScroll(heroScroll).testTag("artist_page"),
            state = list,
        ) {
            item(key = "hero") {
                ArtistHero(
                    name = group.name, portrait = note.portrait, facts = facts, collapse = collapse,
                    onBack = onBack, onMenu = { menu = true },
                    caption = if (!hasBiography) "Sans biographie · vos textes restent hors ligne" else null,
                    heightTrim = heightTrim,
                )
            }
            item(key = "actions") {
                Column(Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, top = 6.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Button(
                            onClick = { vm.play(group.tracks) },
                            enabled = group.tracks.isNotEmpty(),
                            modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("artist_play"),
                        ) { Icon(Icons.Outlined.PlayArrow, null); Spacer(Modifier.width(6.dp)); Text("Tout lire") }
                        Spacer(Modifier.width(8.dp))
                        OutlinedButton(
                            onClick = { vm.play(group.tracks, shuffled = true) },
                            enabled = group.tracks.isNotEmpty(),
                            modifier = Modifier.size(48.dp).testTag("artist_shuffle"),
                            contentPadding = PaddingValues(0.dp),
                        ) { Icon(Icons.Outlined.Shuffle, "Aléatoire", Modifier.size(20.dp)) }
                        IconButton({ vm.next(group.tracks) }, Modifier.size(48.dp).testTag("artist_play_next")) {
                            Icon(Icons.Outlined.QueueMusic, "Lire ensuite")
                        }
                    }
                    if (group.ambiguousMbid) Text(
                        "Plusieurs identifiants MusicBrainz dans vos tags (${group.ids.size}). La biographie et le portrait suivent le plus fréquent ; vérifiez-les avant de les garder.",
                        style = MaterialTheme.typography.bodySmall,
                        color = universe.secondaryText,
                        modifier = Modifier.padding(top = 8.dp).testTag("artist_mbid_ambiguous"),
                    )
                }
            }
            item(key = "biography") {
                Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("À propos", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                        if (hasBiography) TextButton({ biographyOpen = !biographyOpen }) {
                            Text(if (biographyOpen) "Réduire" else "Lire la suite")
                        }
                    }
                    if (hasBiography) {
                        val short = note.biography.length <= 220
                        Text(
                            note.biography,
                            style = MaterialTheme.typography.bodyMedium,
                            maxLines = if (biographyOpen || short) Int.MAX_VALUE else 3,
                            overflow = TextOverflow.Ellipsis,
                            color = universe.text.copy(alpha = .9f),
                            modifier = Modifier.testTag("artist_biography"),
                        )
                        if (link != null) {
                            val handler = androidx.compose.ui.platform.LocalUriHandler.current
                            TextButton({ runCatching { handler.openUri(link) } }) { Text("Source : ${sourceLines.first().take(44)}…") }
                        } else if (note.source.isNotBlank()) Text(
                            sourceLines.first().take(120),
                            style = MaterialTheme.typography.labelSmall,
                            color = universe.text.copy(alpha = .55f),
                        )
                        Row {
                            TextButton({ editing = true }) {
                                Icon(Icons.Outlined.EditNote, null, Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Modifier")
                            }
                            if (note.portraitSource.isNotBlank()) TextButton({ biographyOpen = !biographyOpen }) { Text("Crédits des images") }
                        }
                    } else {
                        Text(
                            "Aucune biographie pour l’instant. Votre texte reste sur ce téléphone ; la recherche en ligne ne part que si vous la demandez.",
                            style = MaterialTheme.typography.bodySmall,
                            color = universe.text.copy(alpha = .65f),
                        )
                        Row {
                            TextButton({ editing = true }, Modifier.testTag("artist_write_bio")) {
                                Icon(Icons.Outlined.EditNote, null, Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Ajouter une biographie")
                            }
                            TextButton(onBiography) { Icon(Icons.Outlined.Search, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Chercher en ligne") }
                        }
                        automatic[group.id]?.let { status ->
                            if (status.loading) LinearProgressIndicator(Modifier.fillMaxWidth().testTag("automatic_artist_loading"))
                            if (biographyOpen && status.note.isNotBlank()) Text(status.note, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                    if (biographyOpen && note.portraitSource.isNotBlank()) CreditChip("Portrait", note.portraitSource)
                }
            }
            // A private note: no lock is taken, so an automatic research can still fill the
            // real biography later without erasing what the user wrote.
            item(key = "notes") {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Mes notes", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                    TextButton({ noteEditing = true }, Modifier.testTag("artist_note_edit")) {
                        Icon(Icons.Outlined.Notes, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(if (personalNote) "Modifier" else "Écrire une note")
                    }
                }
            }
            item(key = "albums_header") { ExpandableBlockHeader("Albums", catalog.albums.size, openBlocks.value[0]) { toggleBlock(0) } }
            if (openBlocks.value[0]) items(catalog.albums, key = { "album:${it.id}" }) { album ->
                ReleaseRow(album, onAlbum, { vm.play(album.tracks) }, { vm.next(album.tracks) })
            }
            if (catalog.singles.isNotEmpty()) {
                item(key = "singles_header") { ExpandableBlockHeader("Singles et EP", catalog.singles.size, openBlocks.value[1]) { toggleBlock(1) } }
                if (openBlocks.value[1]) items(catalog.singles, key = { "single:${it.id}" }) { album ->
                    ReleaseRow(album, onAlbum, { vm.play(album.tracks) }, { vm.next(album.tracks) })
                }
            }
            if (catalog.participations.isNotEmpty()) {
                item(key = "participations_header") { ExpandableBlockHeader("Participations", catalog.participations.size, openBlocks.value[2]) { toggleBlock(2) } }
                if (openBlocks.value[2]) items(catalog.participations, key = { "part:${it.id}" }) { album ->
                    ReleaseRow(album, onAlbum, { vm.play(album.tracks) }, { vm.next(album.tracks) }, compact = true)
                }
            }
            if (catalog.releases.isEmpty()) item(key = "no_releases") {
                Text(
                    "Aucune sortie identifiée pour l’instant. ${sectionNumberFormat(group.tracks.size)} restent accessibles par la bibliothèque de l’artiste.",
                    style = MaterialTheme.typography.bodySmall,
                    color = universe.text.copy(alpha = .65f),
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 10.dp),
                )
            }
            // The listening ranking is this app's own idea; it deserves a real block.
            if (top.isNotEmpty()) {
                item(key = "top_header") {
                    Column(Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 24.dp)) {
                        Text("Vos écoutes", style = MaterialTheme.typography.titleLarge)
                        Text(
                            "Classement personnel${if (topSince != null) " · depuis le $topSince" else ""}",
                            style = MaterialTheme.typography.labelSmall,
                            color = universe.text.copy(alpha = .65f),
                        )
                    }
                }
                itemsIndexed(top, key = { _, track -> "top:${track.id}" }) { index, track ->
                    val plays = counts[track.id] ?: 0
                    Row(
                        Modifier.fillMaxWidth().clickable { vm.play(top, track) }.padding(horizontal = 20.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            "${index + 1}",
                            style = MaterialTheme.typography.headlineSmall,
                            color = if (index < 3) universe.accent else universe.text.copy(alpha = .5f),
                            modifier = Modifier.width(34.dp),
                        )
                        Artwork(track.artwork, track.title, Modifier.size(44.dp))
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(track.title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(track.album, style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        Text(if (plays == 1) "1 écoute" else "$plays écoutes", style = MaterialTheme.typography.labelMedium, color = universe.accent)
                    }
                }
            }
            item(key = "footer") {
                Column(Modifier.fillMaxWidth().padding(20.dp)) {
                    if (oldProfiles.isNotEmpty()) TextButton({ legacyOpen = true }) { Text("Examiner les anciens profils de collaboration") }
                    OutlinedButton(onLibrary, Modifier.fillMaxWidth()) {
                        Icon(Icons.Outlined.LibraryMusic, null); Spacer(Modifier.width(8.dp)); Text("Bibliothèque de l’artiste")
                    }
                    Spacer(Modifier.height(10.dp))
                    Text(
                        "Biographies et portraits admissibles peuvent être recherchés pendant l’écoute, uniquement si vous l’avez autorisé. Vos choix manuels restent prioritaires ; sources et crédits sont conservés hors ligne.",
                        style = MaterialTheme.typography.labelSmall,
                        color = universe.text.copy(alpha = .5f),
                    )
                }
            }
        }
    }

    if (menu) ArtistActionsSheet(
        hasBiography = hasBiography,
        hasNote = personalNote,
        onDismiss = { menu = false },
        onPlayNext = { menu = false; vm.next(group.tracks) },
        onAdd = { menu = false; actions.add(group.tracks) },
        onBiography = { menu = false; onBiography() },
        onPhotos = { menu = false; onPhotos() },
        onPortrait = { menu = false; onPortrait() },
        onEditBiography = { menu = false; editing = true },
        onNote = { menu = false; noteEditing = true },
        onLibrary = { menu = false; onLibrary() },
        onAllowMissing = if ((note.biographyLocked && note.biography.isBlank()) || (note.portraitLocked && note.portrait == null)) {
            { menu = false; vm.allowMissingArtistFields(group.id) }
        } else null,
    )
    if (legacyOpen) LegacyArtistProfilesDialog(group, oldProfiles, data, vm) { legacyOpen = false }
    if (editing) {
        var bio by remember(group.id, note) { mutableStateOf(note.biography.takeIf { !personalNote }.orEmpty()) }
        var source by remember(group.id, note) { mutableStateOf(note.source.takeIf { !personalNote }.orEmpty()) }
        AlertDialog(
            onDismissRequest = { editing = false },
            title = { Text("Biographie locale") },
            text = {
                Column {
                    OutlinedTextField(bio, { bio = it.take(30_000) }, label = { Text("Votre texte") }, modifier = Modifier.heightIn(max = 240.dp))
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(source, { source = it.take(1000) }, label = { Text("Source / crédits") })
                    Text("Sauvegardé dans GagMusic, sans réécrire les fichiers audio.", style = MaterialTheme.typography.bodySmall)
                }
            },
            confirmButton = {
                TextButton({
                    vm.saveArtistBiography(group.id, bio, source + if (bio.isNotBlank() && source.isNotBlank()) "\nAdaptation manuelle dans GagMusic." else "")
                    editing = false
                }) { Text("Sauvegarder") }
            },
            dismissButton = { TextButton({ editing = false }) { Text("Annuler") } },
        )
    }
    if (noteEditing) {
        var text by remember(group.id, note) { mutableStateOf(note.biography.takeIf { personalNote }.orEmpty()) }
        AlertDialog(
            onDismissRequest = { noteEditing = false },
            title = { Text("Note personnelle") },
            text = {
                Column {
                    OutlinedTextField(text, { text = it.take(30_000) }, label = { Text("Ce que vous voulez retenir") }, modifier = Modifier.heightIn(max = 240.dp))
                    Spacer(Modifier.height(8.dp))
                    Text("Restée sur ce téléphone. Une recherche automatique ne la remplacera pas.", style = MaterialTheme.typography.bodySmall)
                }
            },
            confirmButton = { TextButton({ vm.saveArtistNote(group.id, text); noteEditing = false }) { Text("Enregistrer") } },
            dismissButton = { TextButton({ noteEditing = false }) { Text("Annuler") } },
        )
    }
}

/** A collapsible block title: the count stays visible when the block is closed. */
@Composable
private fun ExpandableBlockHeader(title: String, count: Int, open: Boolean, onToggle: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onToggle).padding(horizontal = 20.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(title, style = MaterialTheme.typography.titleLarge)
        Spacer(Modifier.width(8.dp))
        GagChip("$count")
        Spacer(Modifier.weight(1f))
        Icon(
            if (open) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
            if (open) "Replier" else "Déplier",
            tint = LocalUniverse.current.text.copy(alpha = .6f),
        )
    }
}

/** One release: artwork, title, and only the facts that matter on this screen. */
@Composable
private fun ReleaseRow(group: AlbumGroup, onAlbum: (String) -> Unit, onPlay: () -> Unit, onNext: () -> Unit, compact: Boolean = false) {
    val universe = LocalUniverse.current
    Row(
        Modifier.fillMaxWidth().clickable { onAlbum(group.id) }.padding(horizontal = 20.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Artwork(group.artwork, group.name, Modifier.size(if (compact) 44.dp else 56.dp))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(group.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                listOfNotNull(
                    if (group.year > 0) "${group.year}" else null,
                    group.kind.label,
                    "${group.tracks.size} ${if (group.tracks.size == 1) "titre" else "titres"}",
                ).joinToString(" · "),
                style = MaterialTheme.typography.labelSmall,
                color = universe.text.copy(alpha = .68f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        IconButton(onNext, Modifier.size(40.dp)) { Icon(Icons.Outlined.QueueMusic, "Lire ${group.name} ensuite", Modifier.size(20.dp)) }
        IconButton(onPlay, Modifier.size(40.dp)) { Icon(Icons.Outlined.PlayArrow, "Lire ${group.name}", Modifier.size(22.dp)) }
    }
}

/** A credit as a discreet chip, not as a paragraph lost at the bottom of the page. */
@Composable
private fun CreditChip(label: String, source: String) {
    val universe = LocalUniverse.current
    Row(
        Modifier.padding(vertical = 4.dp).background(universe.primary.copy(alpha = .1f), MaterialTheme.shapes.small).padding(horizontal = 10.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Outlined.Link, null, Modifier.size(13.dp), tint = universe.accent)
        Spacer(Modifier.width(6.dp))
        Text("$label · ${source.lineSequence().first().take(90)}", style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** Occasional actions, in a sheet; the frequent ones never live here. */
@Composable
private fun ArtistActionsSheet(
    hasBiography: Boolean,
    hasNote: Boolean,
    onDismiss: () -> Unit,
    onPlayNext: () -> Unit,
    onAdd: () -> Unit,
    onBiography: () -> Unit,
    onPhotos: () -> Unit,
    onPortrait: () -> Unit,
    onEditBiography: () -> Unit,
    onNote: () -> Unit,
    onLibrary: () -> Unit,
    onAllowMissing: (() -> Unit)?,
) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 8.dp).navigationBarsPadding()) {
            ArtistActionRow(Icons.Outlined.QueueMusic, "Lire ensuite", onPlayNext)
            ArtistActionRow(Icons.Outlined.PlaylistAdd, "Ajouter à une playlist", onAdd)
            ArtistActionRow(Icons.Outlined.LibraryMusic, "Bibliothèque de l’artiste", onLibrary)
            HorizontalDivider(Modifier.padding(vertical = 6.dp))
            ArtistActionRow(Icons.Outlined.Search, "Rechercher une biographie en ligne", onBiography)
            ArtistActionRow(Icons.Outlined.ImageSearch, "Rechercher des photos en ligne", onPhotos)
            ArtistActionRow(Icons.Outlined.PhotoLibrary, "Choisir une photo locale", onPortrait)
            HorizontalDivider(Modifier.padding(vertical = 6.dp))
            ArtistActionRow(Icons.Outlined.EditNote, if (hasBiography) "Modifier la biographie" else "Écrire la biographie", onEditBiography)
            ArtistActionRow(Icons.Outlined.Notes, if (hasNote) "Modifier la note personnelle" else "Écrire une note personnelle", onNote)
            if (onAllowMissing != null) ArtistActionRow(Icons.Outlined.LockOpen, "Autoriser le remplissage des champs vides", onAllowMissing)
            Spacer(Modifier.height(12.dp))
        }
    }
}

@Composable
private fun ArtistActionRow(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, Modifier.size(22.dp), tint = LocalUniverse.current.accent)
        Spacer(Modifier.width(16.dp))
        Text(label, style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
fun AlbumDetail(group: AlbumGroup, data: LocalData, playback: PlaybackUi, vm: MainViewModel, actions: TrackActions, onBack: () -> Unit, onArtist: (String) -> Unit, onCovers: () -> Unit) {
    var menu by remember { mutableStateOf(false) }
    var dialog by remember { mutableStateOf("") }
    TrackListScreen("Album", group.tracks, data, playback, vm, actions, onBack = onBack, fixedOrder = true, fullQueueWhenSearching = true, screenKey = ListScreenKeys.ALBUM, header = {
        item {
            Column(Modifier.fillMaxWidth().padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Artwork(group.artwork, group.name, Modifier.fillMaxWidth(.72f).aspectRatio(1f))
                Spacer(Modifier.height(18.dp)); Text(group.name, style = MaterialTheme.typography.headlineMedium)
                artistGroups(group.editions.flatMap { it.tracks }, data.catalog).forEach { artist ->
                    TextButton({ onArtist(artist.id) }) { Text(artist.name) }
                }
                Text("${if (group.year > 0) "${group.year} · " else ""}${group.kind.label} · ${group.tracks.size} titres locaux · ${totalDurationLabel(group.tracks.sumOf { it.durationMs })}")
                Text("${group.editions.size} édition(s) · ordre d’origine retenu, puis ajouts", style = MaterialTheme.typography.bodySmall)
                Row {
                    TextButton(onCovers) { Icon(Icons.Outlined.ImageSearch, null); Text("Pochette") }
                    Box {
                        IconButton({ menu = true }) { Icon(Icons.Outlined.MoreVert, "Actions de l’album") }
                        DropdownMenu(menu, { menu = false }) {
                            DropdownMenuItem({ Text("Lire ensuite") }, { menu = false; vm.next(group.tracks) })
                            DropdownMenuItem({ Text("Ajouter à une playlist") }, { menu = false; actions.add(group.tracks) })
                            DropdownMenuItem({ Text("Informations sur l’album") }, { menu = false; dialog = "info" })
                            DropdownMenuItem({ Text("Aller dans l’artiste") }, { menu = false; dialog = "artists" })
                            if (group.editions.size > 1) {
                                DropdownMenuItem({ Text("Choisir l’édition représentative") }, { menu = false; dialog = "representative" })
                                DropdownMenuItem({ Text("Choisir l’édition d’origine / ordre") }, { menu = false; dialog = "original" })
                                DropdownMenuItem({ Text("Séparer les éditions") }, { menu = false; dialog = "separate" })
                                DropdownMenuItem({ Text("Vérifier les enregistrements communs") }, { menu = false; dialog = "recordings" })
                            }
                            DropdownMenuItem({ Text("Classer cette sortie") }, { menu = false; dialog = "kind" })
                        }
                    }
                }
                data.covers[group.representative.tracks.first().albumKey]?.let { cover -> SavedAttribution("Pochette d’affichage seulement · fichiers intacts\n${cover.source}") }
            }
        }
    })
    when (dialog) {
        "info" -> AlertDialog(onDismissRequest = { dialog = "" }, title = { Text("Éditions et sources locales") }, text = { Column(Modifier.heightIn(max = 400.dp).verticalScroll(rememberScrollState())) { Text(albumInformation(group)) } }, confirmButton = { TextButton({ dialog = "" }) { Text("Fermer") } })
        "representative", "original" -> EditionChoiceDialog(group, dialog == "original", { dialog = "" }) { edition -> vm.chooseEdition(group, edition, dialog == "original"); dialog = "" }
        "kind" -> ReleaseKindDialog(group, { dialog = "" }) { kind -> vm.classifyRelease(group.id, kind); dialog = "" }
        "artists" -> AlertDialog(onDismissRequest = { dialog = "" }, title = { Text("Artistes de cette sortie") }, text = { Column { artistGroups(group.editions.flatMap { it.tracks }, data.catalog).forEach { artist -> TextButton({ dialog = ""; onArtist(artist.id) }) { Text(artist.name) } } } }, confirmButton = { TextButton({ dialog = "" }) { Text("Fermer") } })
        "separate" -> AlertDialog(onDismissRequest = { dialog = "" }, title = { Text("Séparer les éditions ?") }, text = { Text("Chaque édition retrouve sa carte. Les fichiers, associations d’enregistrements, favoris, paroles et playlists restent intacts. Aucune fusion automatique de ce groupe ne sera réappliquée.") }, confirmButton = { TextButton({ vm.separateEditions(group); dialog = ""; onBack() }) { Text("Séparer") } }, dismissButton = { TextButton({ dialog = "" }) { Text("Annuler") } })
        "recordings" -> RecordingAssociationsDialog(group, data.catalog, vm) { dialog = "" }
    }
}

/** "1 titre", "2 titres" — French singular, never "1 titres". */
internal fun plural(count: Int, singular: String): String =
    if (count <= 1) "$count $singular" else "$count ${singular}s"
