@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class, androidx.compose.foundation.ExperimentalFoundationApi::class)
package com.gagmusic.app.ui.screens

import androidx.compose.foundation.horizontalScroll
import com.gagmusic.app.ui.rememberKeptGridState
import com.gagmusic.app.ui.rememberKeptFlag
import com.gagmusic.app.ui.rememberKeptText
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.clickable
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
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
    var query by rememberKeptText("query:catalog:$artists")
    var searching by rememberKeptFlag("searching:catalog:$artists")
    // One control, one loop: rows, then two, three and four columns, then rows again — in
    // both indexes, remembered separately. A grid shows figures; twice as many columns shows
    // faces. Asking for four directly and asking for it by stepping through two and three
    // are the same request.
    var columns by rememberSaveable(artists) { mutableIntStateOf(preferences.getInt("catalog_columns_$preferenceKey", 0)) }
    var sortName by rememberSaveable(artists) { mutableStateOf(preferences.getString(preferenceKey, CatalogSort.NAME_ASC.name)!!) }
    val sort = runCatching { CatalogSort.valueOf(sortName) }.getOrDefault(CatalogSort.NAME_ASC)
    var sortOpen by remember { mutableStateOf(false) }
    var kindOpen by remember { mutableStateOf(false) }
    var kindName by rememberSaveable { mutableStateOf("ALL") }
    var selected by rememberSaveable(artists) { mutableStateOf(emptySet<String>()) }
    var info by remember { mutableStateOf<String?>(null) }
    var grouping by remember { mutableStateOf(false) }
    // "Nombre d'écoutes" is this app's own order: the history is already on the phone, so the
    // artists actually listened to come first, without a single network call.
    val counts = remember(data.events) { data.events.groupingBy { it.trackId }.eachCount() }
    // Listen figures come from the Stats tab; the period is the reader's choice, "Tout" by default.
    val insights = LocalStatsInsights.current
    var periodName by rememberSaveable { mutableStateOf(preferences.getString("artist_period", PlayPeriod.ALL.name) ?: PlayPeriod.ALL.name) }
    val period = PlayPeriod.entries.firstOrNull { it.name == periodName } ?: PlayPeriod.ALL
    val artistPlays = remember(artistList, insights, period, counts, sort) {
        artistList.associate { group ->
            group.id to (insights?.artistPlays(group.name, if (sort == CatalogSort.MOST_PLAYS) period else PlayPeriod.ALL) ?: group.tracks.sumOf { counts.getOrDefault(it.id, 0) })
        }
    }
    val artistResults = remember(artistList, sort, query, artistPlays) {
        sortArtistsBy(artistList.filter { query.normalized() in it.name.normalized() }, sort) { artistPlays[it.id] ?: 0 }
    }
    val albumResults = sortCatalog(albumList.filter { group ->
        group.kind !in setOf(ReleaseKind.SINGLE, ReleaseKind.COMPILATION) && (kindName == "ALL" || group.kind.name == kindName) &&
            group.editions.any { query.normalized() in (it.name + " " + it.artist).normalized() }
    }, sort, { it.name }, { it.tracks.size })
    val selectedAlbums = albumResults.filter { it.id in selected }
    val selectedTracks = (if (artists) artistResults.filter { it.id in selected }.flatMap { it.tracks } else selectedAlbums.flatMap { it.tracks }).distinctBy { it.id }
    fun select(id: String) { selected = if (id in selected) selected - id else selected + id }
    // The artists' releases, computed once for the whole index instead of once per row.
    val releasesOf = remember(artistList, albumList) {
        albumList.associate { album ->
            album.id to album.editions.flatMap { it.tracks }.map { it.id }.toSet()
        }
    }
    fun releasesOf(group: ArtistGroup): Int {
        val mine = group.tracks.map { it.id }.toSet()
        return releasesOf.count { (_, ids) -> ids.any { it in mine } }
    }
    fun playsOf(group: ArtistGroup) = artistPlays[group.id] ?: 0
    // Typed on purpose: the two branches hold different card types, and the compiler would
    // otherwise look for a common supertype that has no tracks.
    val indexTracks: List<Track> = if (artists) artistResults.flatMap { it.tracks } else albumResults.flatMap { it.tracks }

    // Each of the five header buttons wears the theme's silhouette, like the player's.
    val chrome = Modifier.size(44.dp).padding(4.dp).themedFrame()

    Box(Modifier.fillMaxSize()) {
    if (artists) {
        // The artist of the week, endlessly taken apart and rebuilt behind the index.
        val weekImage = com.novastats.app.ui.screens.rememberArtistOfTheWeekImage { name ->
            tracks.firstOrNull { it.artist.equals(name, ignoreCase = true) }?.artwork
        }
        if (weekImage != null) {
            PuzzleBackdrop(weekImage, playing = true, modifier = Modifier.matchParentSize(), calm = true)
            Box(Modifier.matchParentSize().background(LocalUniverse.current.background.copy(alpha = .65f)))
        }
    }
    Column(Modifier.fillMaxSize().testTag("catalog_page")) {
        // The frame the zoning draws: the title on its own line, the figures on the next one,
        // a full-width rule, then the rows. The play and shuffle icons act on the whole index.
        Row(
            Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, top = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                if (selected.isEmpty()) if (artists) "Artistes" else "Albums" else "${selected.size} sélectionné(s)",
                modifier = Modifier.weight(1f).testTag("page_title"),
                style = if (!artists && selected.isEmpty()) MaterialTheme.typography.displaySmall else MaterialTheme.typography.headlineMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (selected.isEmpty()) {
                val headerChrome = if (artists) chrome else Modifier.size(34.dp).padding(1.dp).themedChrome()
                CompactPlayActions(
                    enabled = indexTracks.isNotEmpty(),
                    onPlay = { vm.play(indexTracks) },
                    onShuffle = { vm.play(indexTracks, shuffled = true) },
                    playTag = "catalog_play",
                    shuffleTag = "catalog_shuffle",
                    buttonModifier = headerChrome,
                )
                IconButton({ searching = !searching }, headerChrome.testTag("catalog_search")) {
                    Icon(Icons.Outlined.Search, "Rechercher")
                }
                Box {
                    IconButton({ sortOpen = true }, headerChrome.testTag("catalog_sort")) {
                        Icon(Icons.Outlined.Sort, if (artists) "Trier par nom, titres ou écoutes" else "Trier par nom ou nombre de titres")
                    }
                    DropdownMenu(sortOpen, { sortOpen = false }) {
                        // Both indexes keep the two track-count orders; "plays" is offered on
                        // the artists tab only, where a history can actually rank the entries.
                        val options = if (artists) CatalogSort.entries
                                      else CatalogSort.entries.filter { it != CatalogSort.MOST_PLAYS }
                        options.forEach { value -> DropdownMenuItem({ Text((if (sort == value) "✓ " else "") + value.label) }, {
                            sortName = value.name; preferences.edit().putString(preferenceKey, value.name).apply(); sortOpen = false
                        }, modifier = Modifier.testTag("catalog_sort_${value.name}")) }
                    }
                }
                // One icon, showing what it will give rather than what the screen is now:
                // a grid means "show me cards", a list means "show me rows".
                IconButton({
                    columns = GridView.next(columns)
                    preferences.edit().putInt("catalog_columns_$preferenceKey", columns).apply()
                }, headerChrome.testTag("catalog_view_toggle")) {
                    // The icon says what comes next, not what is on screen: a grid for the
                    // first step, a list once the last column count is reached.
                    Icon(
                        when (columns) {
                            0 -> Icons.Outlined.GridView
                            4 -> Icons.Outlined.ViewList
                            else -> Icons.Outlined.GridView
                        },
                        when (columns) {
                            0 -> "Afficher en 2 colonnes"
                            2 -> "Afficher en 3 colonnes"
                            3 -> "Afficher en 4 colonnes"
                            else -> "Afficher en liste"
                        },
                    )
                }
                if (!artists) Box {
                    IconButton({ kindOpen = true }, if (artists) Modifier else headerChrome) { Icon(Icons.Outlined.FilterList, "Filtrer les types de sorties") }
                    DropdownMenu(kindOpen, { kindOpen = false }) {
                        DropdownMenuItem({ Text("Tous les types de cet index") }, { kindName = "ALL"; kindOpen = false; selected = emptySet() })
                        listOf(ReleaseKind.ALBUM, ReleaseKind.EP, ReleaseKind.MIXTAPE, ReleaseKind.UNKNOWN).forEach { value -> DropdownMenuItem({ Text(value.label) }, { kindName = value.name; kindOpen = false; selected = emptySet() }) }
                    }
                }
            } else {
                IconButton({ selected = emptySet() }, Modifier.testTag("catalog_selection_close")) {
                    Icon(Icons.Outlined.Close, "Quitter la sélection")
                }
            }
        }
        if (artists || selected.isNotEmpty()) Text(
            if (selected.isNotEmpty()) if (artists) plural(artistResults.count { it.id in selected }, "artiste") else plural(selectedAlbums.count { it.id in selected }, "sortie")
            else if (artists) "${plural(artistResults.size, "artiste")} · ${plural(artistResults.sumOf { it.tracks.size }, "morceau")}"
            else plural(albumResults.size, "sortie locale"),
            style = MaterialTheme.typography.bodySmall,
            color = LocalUniverse.current.text.copy(alpha = .8f),
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 3.dp).testTag("catalog_figures"),
        )
        if (artists && insights != null && sort == CatalogSort.MOST_PLAYS) PeriodChips(period, {
            periodName = it.name; preferences.edit().putString("artist_period", it.name).apply()
        }, Modifier.padding(horizontal = 20.dp).testTag("artist_period"), fill = true)
        HorizontalDivider(color = LocalUniverse.current.primary.copy(alpha = .22f))
        if (searching) SearchField(query, { query = it; selected = emptySet() }, if (artists) "Nom de l’artiste" else "Album, édition ou artiste")
        if (selected.isNotEmpty()) Row(
            Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            OutlinedButton({ vm.next(selectedTracks); selected = emptySet() }) { Text("Lire ensuite") }
            OutlinedButton({ onAdd(selectedTracks); selected = emptySet() }) { Text("Ajouter à une playlist") }
        }
        if (!artists && selectedAlbums.size > 1) TextButton({ grouping = true }, Modifier.testTag("group_editions")) { Text("Regrouper les éditions") }
        if (columns == 0) {
            if (artists) {
                val list = rememberKeptListState("catalog_artists")
                LazyColumn(Modifier.fillMaxSize().testTag("artist_catalog_list"), contentPadding = PaddingValues(bottom = 24.dp), state = list) {
                    itemsIndexed(artistResults, key = { _, group -> group.id }) { number, group ->
                        ArtistIndexRow(
                            number = number + 1,
                            group = group,
                            portrait = insights?.photo(group.name),
                            releases = releasesOf(group),
                            plays = playsOf(group),
                            selected = group.id in selected,
                            onClick = { if (selected.isNotEmpty()) select(group.id) else onArtist(group.id) },
                            onLongClick = { select(group.id) },
                            onPlay = { vm.play(group.tracks) },
                            onNext = { vm.next(group.tracks) },
                        )
                    }
                    if (artistResults.isEmpty()) item(key = "empty") {
                        EmptyState(if (query.isBlank()) "Aucun artiste local" else "Aucun résultat", "Les métadonnées de vos fichiers musicaux apparaîtront ici. Les types inconnus restent à préciser, sans classement inventé.", Icons.Outlined.PersonOutline)
                    }
                }
            } else {
                val list = rememberKeptListState("catalog_albums")
                LazyColumn(Modifier.fillMaxSize().testTag("album_catalog_list"), contentPadding = PaddingValues(bottom = 24.dp), state = list) {
                    itemsIndexed(albumResults, key = { _, group -> group.id }) { _, group ->
                        AlbumIndexRow(
                            group = group,
                            selected = group.id in selected,
                            onClick = { if (selected.isNotEmpty()) select(group.id) else onAlbum(group.id) },
                            onLongClick = { select(group.id) },
                            onPlay = { vm.play(group.tracks) },
                            onNext = { vm.next(group.tracks) },
                        )
                    }
                    if (albumResults.isEmpty()) item(key = "empty") {
                        EmptyState(if (query.isBlank()) "Aucun album local" else "Aucun résultat", "Les métadonnées de vos fichiers musicaux apparaîtront ici. Les types inconnus restent à préciser, sans classement inventé.", Icons.Outlined.Album)
                    }
                }
            }
        } else {
            // The cell is measured from the column count, not guessed: two columns leave a
            // wide card with the two figures, four leave a 71 dp picture where only the face
            // and one number fit. The badge keeps its size whatever the count.
            BoxWithConstraints(Modifier.fillMaxSize()) {
                val gutter = 10.dp
                // A preference can change while the old lazy grid is completing measurement.
                // Keep its span valid even on the frame that transitions back to rows.
                val gridColumns = columns.coerceIn(1, 4)
                val cell = ((maxWidth - 24.dp - gutter * (gridColumns - 1)) / gridColumns).coerceAtLeast(48.dp)
                // The badge answers the sort: titles when titles are sorted, plays when plays are.
                val badgeCountsPlays = sort == CatalogSort.MOST_PLAYS
                LazyVerticalGrid(
                    state = rememberKeptGridState("catalog_grid:$artists"),
                    columns = GridCells.Fixed(gridColumns),
                    modifier = Modifier.fillMaxSize().testTag(if (artists) "artist_catalog" else "album_catalog"),
                    contentPadding = PaddingValues(start = 12.dp, end = 12.dp, bottom = 24.dp),
                    horizontalArrangement = Arrangement.spacedBy(gutter),
                    verticalArrangement = Arrangement.spacedBy(22.dp),
                ) {
                    if (artists) items(artistResults.size, key = { index -> artistResults[index].id }) { index ->
                        val group = artistResults[index]
                        val plays = playsOf(group)
                        ArtistGridCard(
                            name = group.name,
                            portrait = insights?.photo(group.name),
                            // The figure says what it counts: "999 écoutes", "20 titres".
                            badge = (if (badgeCountsPlays) plays else group.tracks.size).let { figure ->
                                val word = if (badgeCountsPlays) "écoute" else "titre"
                                "${compactCount(figure)} $word${if (figure > 1) "s" else ""}"
                            },
                            badgeLabel = if (badgeCountsPlays) plural(plays, "écoute") else plural(group.tracks.size, "titre"),
                            circle = cell,
                            gutter = gutter,
                            selected = group.id in selected,
                            onClick = { if (selected.isNotEmpty()) select(group.id) else onArtist(group.id) },
                            onLongClick = { select(group.id) },
                        )
                    } else items(albumResults.size, key = { index -> albumResults[index].id }) { index ->
                        val group = albumResults[index]
                        AlbumGridCard(
                            name = group.name,
                            artist = group.artist,
                            artwork = group.artwork,
                            badge = compactCount(group.tracks.size),
                            badgeLabel = plural(group.tracks.size, "titre"),
                            cell = cell,
                            gutter = gutter,
                            selected = group.id in selected,
                            onClick = { if (selected.isNotEmpty()) select(group.id) else onAlbum(group.id) },
                            onLongClick = { select(group.id) },
                        )
                    }
                    if ((artists && artistResults.isEmpty()) || (!artists && albumResults.isEmpty())) item(span = { GridItemSpan(gridColumns) }) {
                        EmptyState(if (query.isBlank()) "Aucun ${if (artists) "artiste" else "album"} local" else "Aucun résultat", "Les métadonnées de vos fichiers musicaux apparaîtront ici. Les types inconnus restent à préciser, sans classement inventé.", if (artists) Icons.Outlined.PersonOutline else Icons.Outlined.Album)
                    }
                }
            }
        }
    }
    }

    if (grouping) GroupEditionsDialog(selectedAlbums, { grouping = false }) { original ->
        vm.groupEditions(selectedAlbums.flatMap { it.editions }.map { it.id }.toSet(), original) { id -> grouping = false; selected = emptySet(); onAlbum(id) }
    }
    info?.let { value -> AlertDialog(onDismissRequest = { info = null }, title = { Text("Informations locales") }, text = { Text(value) }, confirmButton = { TextButton({ info = null }) { Text("Fermer") } }) }
}

@Composable
fun ArtistDetail(group: ArtistGroup, data: LocalData, playback: PlaybackUi, vm: MainViewModel, actions: TrackActions, onBack: () -> Unit, onAlbum: (String) -> Unit, onLibrary: () -> Unit, onPortrait: () -> Unit, onBiography: () -> Unit, onPhotos: () -> Unit, allAlbums: List<AlbumGroup>, artistNames: List<String> = emptyList()) {
    val note = artistNote(group, data)
    val universe = LocalUniverse.current
    val list = rememberKeptListState("artist:${group.id}")
    val density = androidx.compose.ui.platform.LocalDensity.current


    var biographyOpen by rememberSaveable { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }
    var merging by remember(group.id) { mutableStateOf(false) }
    var editing by remember { mutableStateOf(false) }
    var legacyOpen by remember { mutableStateOf(false) }
    // The same gesture as the Albums tab: a long press starts a selection, a tap then adds or
    // removes, and two releases can finally be declared one family from here as well.
    var picked by remember(group) { mutableStateOf(emptySet<String>()) }
    var grouping by remember(group) { mutableStateOf(false) }
    var renaming by remember(group) { mutableStateOf<AlbumGroup?>(null) }
    var topOpen by remember(group) { mutableStateOf(false) }
    // The library below is the library's own order: the artist's playable titles, made
    // visible ones excluded, in the order the tab would show them.
    val sortedTracks = remember(group) { group.tracks.sortedWith(compareBy<Track> { it.title.normalized() }.thenBy { it.album.normalized() }) }

    var recordsOpen by rememberSaveable(group.id) { mutableStateOf(false) }
    val records = com.novastats.app.ui.screens.rememberArtistRecords(group.name)
    val context = androidx.compose.ui.platform.LocalContext.current
    val preferences = remember { context.getSharedPreferences("artist_page", android.content.Context.MODE_PRIVATE) }
    var trackSort by remember { mutableStateOf(ArtistTrackSort.entries.firstOrNull { it.name == preferences.getString("sort", null) } ?: ArtistTrackSort.PLAYS) }
    var trackFilter by rememberSaveable(group.id) { mutableStateOf(ArtistTrackFilter.ALL) }
    var sortMenu by remember { mutableStateOf(false) }

    /** Adds or removes one release; emptying the selection also closes the grouping dialogue. */
    fun pick(album: AlbumGroup) {
        picked = if (album.id in picked) picked - album.id else picked + album.id
        if (picked.isEmpty()) grouping = false
    }

    // Releases the reader sent to "Participations" by hand, for when the files lack an album artist.
    fun movedKey(id: String) = "participation:${group.name.normalized()}:$id"
    val catalog = remember(group, allAlbums, data.catalog) {
        val found = artistCatalog(group, allAlbums)
        val (moved, kept) = found.releases.partition { movedKey(it.id) in data.catalog.kinds }
        found.copy(
            albums = found.albums.filter { it in kept },
            singles = found.singles.filter { it in kept },
            participations = (found.participations + moved).sortedBy { it.name.normalized() },
        )
    }
    var releaseView by remember(group.id) { mutableStateOf(ReleaseView.RELEASES) }
    var classifying by remember(group.id) { mutableStateOf<AlbumGroup?>(null) }
    // Five releases can legitimately share one title (a single, an EP, a deluxe edition). When
    // they do, the year and the number of titles are what tells them apart, so those cards put
    // them first and in full strength instead of leaving them grey at the end of the line.
    val repeatedNames = remember(catalog) {
        (catalog.albums + catalog.singles + catalog.participations)
            .groupingBy { it.name.normalized() }.eachCount().filterValues { it > 1 }.keys
    }
    val counts = remember(data.events) { data.events.groupingBy { it.trackId }.eachCount() }
    val insights = LocalStatsInsights.current
    var topPeriod by rememberSaveable(group.id) { mutableStateOf(PlayPeriod.ALL) }
    val allPlays = remember(insights, counts) { insights?.trackPlays(PlayPeriod.ALL) ?: counts }
    val topPlays = remember(insights, topPeriod, allPlays) { insights?.trackPlays(topPeriod) ?: allPlays }
    fun ranked(plays: Map<String, Int>) = group.tracks.filter { plays.getOrDefault(it.id, 0) > 0 }
        .sortedByDescending { plays[it.id] }.take(10)
    val hasTop = remember(group, allPlays) { ranked(allPlays).isNotEmpty() }
    val top = remember(group, topPlays) { ranked(topPlays) }
    val topSince = remember(insights, data.events) { (insights?.events ?: data.events).minByOrNull { it.at }?.localDate }
    // The header line is "53 titres · 21 sorties · 2 h 29 min": the time it would take to
    // hear everything, which is the question a header actually answers. The years are still
    // in the page, in "À propos", where a reader looks for them.
    // On the artist's own page a row only names the other artists of a shared title.
    val featured = remember(group, data.catalog) {
        val own = group.name.normalized()
        artistGroups(group.tracks, data.catalog).filter { it.name.normalized() != own }
            .flatMap { other -> other.tracks.map { it.id to other.name } }
            .groupBy({ it.first }, { it.second })
    }
    val story = remember(insights, group) { insights?.story(group.name) }
    val shownTracks = remember(sortedTracks, trackSort, trackFilter, allPlays, data.favorites, insights, data.events, featured) {
        val last = (insights?.events ?: data.events).groupBy { it.trackId }.mapValues { entry -> entry.value.maxOf { it.at } }
        val kept = sortedTracks.filter { track ->
            when (trackFilter) {
                ArtistTrackFilter.ALL -> true
                ArtistTrackFilter.FAVORITES -> track.id in data.favorites
                ArtistTrackFilter.NEVER -> (allPlays[track.id] ?: 0) == 0
                ArtistTrackFilter.FEAT -> track.id in featured
            }
        }
        when (trackSort) {
            ArtistTrackSort.TITLE -> kept
            ArtistTrackSort.PLAYS -> kept.sortedByDescending { allPlays[it.id] ?: 0 }
            ArtistTrackSort.LEAST -> kept.sortedBy { allPlays[it.id] ?: 0 }
            ArtistTrackSort.ALBUM -> kept.sortedWith(compareBy<Track> { it.album.normalized() }.thenBy { it.discNumber }.thenBy { it.number })
            ArtistTrackSort.ADDED -> kept.sortedByDescending { it.dateAdded }
            ArtistTrackSort.YEAR -> kept.sortedByDescending { it.year }
            ArtistTrackSort.LAST -> kept.sortedByDescending { last[it.id] ?: 0L }
        }
    }
    val totalMs = remember(group) { group.tracks.sumOf { it.durationMs } }
    val facts = remember(group, catalog, totalMs) { artistStats(group.tracks.size, catalog.releases.size, totalMs) }
    val years = remember(catalog) { artistYears(catalog.firstYear, catalog.lastYear) }
    val mergedKeys = remember(group) { (group.ids + group.id + group.legacyId).toSet() }
    val oldProfiles = remember(group, data) { group.tracks.map { it.artistKey }.distinct().filter { it !in mergedKeys && it in data.artists } }
    val hasBiography = note.biography.isNotBlank()
    val sourceLines = remember(note) { note.source.lineSequence().map { it.trim() }.filter { it.isNotBlank() }.toList() }
    val link = remember(note) { sourceLines.firstOrNull { it.startsWith("https://") && runCatching { com.gagmusic.app.enrichment.RemoteSafety.https(it) }.isSuccess } }

    // The banner collapses like a Material large top bar. `collapse` is the shared state
    // that shrinks it; the scroll itself is consumed by the banner so the list does not
    // scroll while the banner is still collapsing, then flows normally.
    val heroPx = with(density) { (ArtistHeroHeight - ArtistPinnedHeight).toPx() }.coerceAtLeast(1f)
    val topBarOffset = remember { mutableFloatStateOf(0f) }
    val heroScroll = remember(heroPx) {
        object : androidx.compose.ui.input.nestedscroll.NestedScrollConnection {
            // Collapsing follows the gesture. Expanding does not: a finger moving down would
            // bring the banner back in the middle of a list, over the block being read. The
            // banner opens again when the page reaches its top, and only then, which is where
            // "À propos" is waiting for the reader.
            override fun onPreScroll(available: androidx.compose.ui.geometry.Offset, source: androidx.compose.ui.input.nestedscroll.NestedScrollSource): androidx.compose.ui.geometry.Offset {
                if (available.y > 0f) return androidx.compose.ui.geometry.Offset.Zero
                val previous = topBarOffset.floatValue
                val next = (previous + available.y).coerceIn(-heroPx, 0f)
                topBarOffset.floatValue = next
                return androidx.compose.ui.geometry.Offset(0f, next - previous)
            }
        }
    }
    // Reaching the top of the page is the only way the banner opens again, and it opens
    // completely: a half-open banner at rest would cover the first block for nothing.
    val atTop by remember { derivedStateOf { list.firstVisibleItemIndex == 0 && list.firstVisibleItemScrollOffset == 0 } }
    LaunchedEffect(atTop) { if (atTop) topBarOffset.floatValue = 0f }
    val collapse = (-topBarOffset.floatValue / heroPx).coerceIn(0f, 1f)
    val heightTrim = with(density) { (-topBarOffset.floatValue).toDp() }
    val sectionNumberFormat: (Int) -> String = { if (it == 1) "1 titre" else "$it titres" }

    val chrome = Modifier.size(44.dp).padding(4.dp).themedFrame()
    val backdrop = insights?.photo(group.name) ?: group.tracks.firstOrNull { it.artwork.isNotBlank() }?.artwork
    Box(Modifier.fillMaxSize()) {
        if (!backdrop.isNullOrBlank()) {
            // Paused while the Top 10 covers the page, so only one puzzle runs at a time.
            PuzzleBackdrop(backdrop, playing = !topOpen, modifier = Modifier.matchParentSize(), calm = true)
            Box(Modifier.matchParentSize().background(universe.background.copy(alpha = .65f)))
        }
        LazyColumn(
            Modifier.fillMaxSize().nestedScroll(heroScroll).testTag("artist_page"),
            state = list,
        ) {
            // The banner sticks to the top once it is folded. Open, it scrolls with the page
            // and folds; folded, it stops at the top edge and the page slides underneath it,
            // so the portrait and the name never leave the screen.
            stickyHeader(key = "hero") {
                ArtistHero(
                    name = group.name, portrait = insights?.photo(group.name), stats = facts, collapse = collapse,
                    onBack = onBack, onMenu = { menu = true },
                    heightTrim = heightTrim,
                )
            }
            item(key = "actions") {
                Column(Modifier.fillMaxWidth().padding(start = 12.dp, end = 8.dp, top = 6.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        // One visual language for play and shuffle across every screen.
                        CompactPlayActions(
                            enabled = group.tracks.isNotEmpty(),
                            onPlay = { vm.play(group.tracks) },
                            onShuffle = { vm.play(group.tracks, shuffled = true) },
                            playTag = "artist_play",
                            shuffleTag = "artist_shuffle",
                            buttonModifier = chrome,
                        )
                        IconButton({ vm.next(group.tracks) }, chrome.testTag("artist_play_next")) {
                            Icon(Icons.Outlined.QueueMusic, "Lire ensuite", Modifier.size(21.dp))
                        }
                        Spacer(Modifier.weight(1f))
                        if (hasTop) TextButton({ topOpen = true }, Modifier.height(36.dp).themedFrame().testTag("artist_top_button"), contentPadding = PaddingValues(horizontal = 10.dp)) {
                            Icon(Icons.Outlined.TrendingUp, null, Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Top 10", maxLines = 1)
                        }
                    }
                }
            }
            // The selection bar lives in the sticky area's shadow, above the biography: while
            // releases are picked, the numbers that identify them stay visible.
            if (story != null) item(key = "story") {
                Column(
                    Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 6.dp)
                        .background(universe.surface.copy(alpha = .8f), RoundedCornerShape(14.dp))
                        .clickable(enabled = hasTop) { topOpen = true }.padding(14.dp).testTag("artist_story"),
                ) {
                    Text("${plural(story.plays, "écoute")} · ton ${if (story.rank == 1) "1er" else "${story.rank}e"} artiste", style = MaterialTheme.typography.titleSmall)
                    ranked(allPlays).firstOrNull()?.let { Text("Titre préféré : ${it.title}", style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                    Text("Avec toi depuis ${story.since} · dernière écoute ${story.last}", style = MaterialTheme.typography.bodySmall, color = universe.text.copy(alpha = .75f))
                }
            }
            // One row: the artist's own records, or their participations.
            // Three stacked blocks asked the eye to jump; a strip lets it sweep, and the card
            // already carries its kind, its year and its title count.
            if (catalog.releases.isNotEmpty() || catalog.participations.isNotEmpty()) {
                item(key = "releases_row") {
                    // Sorties → Participations → Singles → Sorties; an empty view is skipped.
                    val views = ReleaseView.entries.filter { view ->
                        when (view) {
                            ReleaseView.RELEASES -> catalog.albums
                            ReleaseView.PARTICIPATIONS -> catalog.participations
                            ReleaseView.SINGLES -> catalog.singles
                        }.isNotEmpty()
                    }
                    val view = releaseView.takeIf { it in views } ?: views.first()
                    val others = view == ReleaseView.PARTICIPATIONS
                    Column(Modifier.fillMaxWidth().padding(top = 10.dp, bottom = 4.dp)) {
                        Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp), verticalAlignment = Alignment.CenterVertically) {
                            if (picked.isNotEmpty()) {
                                val chosen = (catalog.albums + catalog.singles + catalog.participations).filter { it.id in picked }
                                Text("${chosen.size} choisie(s)", style = MaterialTheme.typography.labelMedium, modifier = Modifier.weight(1f))
                                if (chosen.size > 1) TextButton({ grouping = true }, Modifier.testTag("artist_group_editions")) {
                                    Text("Regrouper les éditions")
                                }
                                IconButton({ picked = emptySet(); grouping = false }, Modifier.testTag("artist_pick_close")) {
                                    Icon(Icons.Outlined.Close, "Terminer la sélection")
                                }
                            } else ChoiceRow(views.map { it.label }, views.indexOf(view), "artist_view") { releaseView = views[it] }
                        }
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 6.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.testTag("artist_releases_row"),
                        ) {
                            items(if (view == ReleaseView.RELEASES) catalog.albums else emptyList(), key = { "album:${it.id}" }) { album ->
                                ReleaseCard(album, onAlbum, { vm.play(album.tracks) }, { vm.next(album.tracks) },
                                    repeated = album.name.normalized() in repeatedNames,
                                    picked = album.id in picked, onPick = { pick(album) }, onRename = { renaming = album },
                                    onClassify = { classifying = album },
                                    moved = movedKey(album.id) in data.catalog.kinds,
                                    onMove = if (!others || movedKey(album.id) in data.catalog.kinds) {
                                        { vm.moveToParticipations(movedKey(album.id), movedKey(album.id) !in data.catalog.kinds) }
                                    } else null)
                            }
                            items(if (view == ReleaseView.SINGLES) catalog.singles else emptyList(), key = { "single:${it.id}" }) { album ->
                                ReleaseCard(album, onAlbum, { vm.play(album.tracks) }, { vm.next(album.tracks) },
                                    repeated = album.name.normalized() in repeatedNames,
                                    picked = album.id in picked, onPick = { pick(album) }, onRename = { renaming = album },
                                    onClassify = { classifying = album },
                                    moved = movedKey(album.id) in data.catalog.kinds,
                                    onMove = if (!others || movedKey(album.id) in data.catalog.kinds) {
                                        { vm.moveToParticipations(movedKey(album.id), movedKey(album.id) !in data.catalog.kinds) }
                                    } else null)
                            }
                            items(if (others) catalog.participations else emptyList(), key = { "part:${it.id}" }) { album ->
                                // Only this artist's titles are counted and played; the card still opens the whole record.
                                val ids = group.tracks.map { it.id }.toSet()
                                val mine = album.tracks.filter { it.id in ids }
                                    .ifEmpty { album.editions.flatMap { it.tracks }.filter { it.id in ids }.distinctBy { it.title.normalized() } }
                                ReleaseCard(album, onAlbum, { vm.play(mine) }, { vm.next(mine) },
                                    repeated = album.name.normalized() in repeatedNames, participation = true,
                                    guest = group.name, guestTitles = mine.size,
                                    picked = album.id in picked, onPick = { pick(album) }, onRename = { renaming = album },
                                    onClassify = { classifying = album },
                                    moved = movedKey(album.id) in data.catalog.kinds,
                                    onMove = if (!others || movedKey(album.id) in data.catalog.kinds) {
                                        { vm.moveToParticipations(movedKey(album.id), movedKey(album.id) !in data.catalog.kinds) }
                                    } else null)
                            }
                        }
                    }
                }
            } else item(key = "no_releases") {
                Text(
                    "Aucune sortie identifiée pour l’instant. ${sectionNumberFormat(group.tracks.size)} restent accessibles ci-dessous.",
                    style = MaterialTheme.typography.bodySmall,
                    color = universe.text.copy(alpha = .65f),
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 10.dp),
                )
            }
            if (hasBiography || records.isNotEmpty()) item(key = "biography") {
                Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("À propos", style = MaterialTheme.typography.titleLarge)
                            if (years != null) Text(
                                years,
                                style = MaterialTheme.typography.labelSmall,
                                color = universe.accent,
                                modifier = Modifier.testTag("artist_years"),
                            )
                        }
                        if (hasBiography) TextButton({ biographyOpen = !biographyOpen }) {
                            Text(if (biographyOpen) "Réduire" else "Lire la suite")
                        }
                    }
                        val short = note.biography.length <= 220
                        if (hasBiography) Text(
                            note.biography,
                            style = MaterialTheme.typography.bodyMedium,
                            maxLines = if (biographyOpen || short) Int.MAX_VALUE else 3,
                            overflow = TextOverflow.Ellipsis,
                            color = universe.text.copy(alpha = .9f),
                            modifier = Modifier.testTag("artist_biography"),
                        )
                        if (biographyOpen && link != null) {
                            val handler = androidx.compose.ui.platform.LocalUriHandler.current
                            TextButton({ runCatching { handler.openUri(link) } }) { Text("Source : ${sourceLines.first().take(44)}…") }
                        } else if (biographyOpen && note.source.isNotBlank()) Text(
                            sourceLines.first().take(120),
                            style = MaterialTheme.typography.labelSmall,
                            color = universe.text.copy(alpha = .55f),
                        )
                        if (records.isNotEmpty()) {
                            Text("Records NovaStats (${records.size})", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 10.dp))
                            (if (recordsOpen) records else records.take(3)).forEach {
                                Text(it, style = MaterialTheme.typography.bodySmall, color = universe.text.copy(alpha = .9f), modifier = Modifier.padding(top = 2.dp))
                            }
                            if (records.size > 3) TextButton({ recordsOpen = !recordsOpen }) { Text(if (recordsOpen) "Réduire les records" else "Tous les records") }
                        }
                }
            }
            // The artist's library, right here and always open: the rows are the library's own
            // rows, so a title behaves the same wherever it is met. A page is a single scroller;
            // nesting a second one would trap the finger.
            item(key = "library_header") {
                Column(Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 18.dp, bottom = 4.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Bibliothèque", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                        Box {
                            TextButton({ sortMenu = true }, Modifier.testTag("artist_sort")) { Text("Trier : ${trackSort.label}") }
                            DropdownMenu(sortMenu, { sortMenu = false }) {
                                ArtistTrackSort.entries.forEach { choice ->
                                    DropdownMenuItem({ Text(choice.label) }, {
                                        sortMenu = false; trackSort = choice
                                        preferences.edit().putString("sort", choice.name).apply()
                                    })
                                }
                            }
                        }
                    }
                    ChoiceRow(ArtistTrackFilter.entries.map { it.label }, trackFilter.ordinal, "artist_filter") { trackFilter = ArtistTrackFilter.entries[it] }
                    if (shownTracks.isEmpty()) Text("Aucun morceau avec ce filtre.", style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 8.dp))
                }
            }
            itemsIndexed(shownTracks, key = { _, it -> "lib:${it.id}" }) { index, track ->
                Column {
                    if (trackSort == ArtistTrackSort.ALBUM && (index == 0 || shownTracks[index - 1].album.normalized() != track.album.normalized()))
                        Text(track.album, style = MaterialTheme.typography.titleSmall, color = universe.accent, modifier = Modifier.padding(start = 20.dp, top = 10.dp))
                    val times = if (trackSort == ArtistTrackSort.PLAYS || trackSort == ArtistTrackSort.LEAST) plural(allPlays[track.id] ?: 0, "écoute") else null
                    val with = featured[track.id]?.distinct()?.joinToString(", ", prefix = "Avec ")
                    TrackRow(track, track.id in data.favorites, playback.currentId == track.id,
                        onPlay = { vm.play(shownTracks, track) }, onFavorite = { vm.favorite(track) },
                        onMenu = { actions.menu(track) }, onNext = { vm.next(listOf(track)) }, onInfo = { actions.info(track) },
                        subtitle = listOfNotNull(times, with).joinToString(" · ").ifEmpty { null }, themed = true)
                }
            }
            item(key = "footer") {
                Column(Modifier.fillMaxWidth().padding(20.dp)) {
                    if (oldProfiles.isNotEmpty()) TextButton({ legacyOpen = true }) { Text("Examiner les anciens profils de collaboration") }
                }
            }
        }
    }

    if (menu) ArtistActionsSheet(
        hasBiography = hasBiography,
        onDismiss = { menu = false },
        onPlayNext = { menu = false; vm.next(group.tracks) },
        onAdd = { menu = false; actions.add(group.tracks) },
        onBiography = { menu = false; onBiography() },
        onPhotos = { menu = false; onPhotos() },
        onPortrait = { menu = false; onPortrait() },
        onEditBiography = { menu = false; editing = true },
        onMerge = { menu = false; merging = true },
        warning = if (group.ambiguousMbid) "Plusieurs identifiants MusicBrainz dans vos tags (${group.ids.size}). La biographie et le portrait suivent le plus fréquent." else null,
        onLibrary = { menu = false; onLibrary() },
        onAllowMissing = if ((note.biographyLocked && note.biography.isBlank()) || (note.portraitLocked && note.portrait == null)) {
            { menu = false; vm.allowMissingArtistFields(group.id) }
        } else null,
    )
    if (merging) MergeArtistDialog(group.name, artistNames.filter { it.normalized() != group.name.normalized() }, { merging = false }) { target ->
        merging = false
        val others = artistGroups(group.tracks, data.catalog).filter { it.name.normalized() != group.name.normalized() }
        vm.mergeArtist(group.tracks.associate { track ->
            track.id to (listOf(target) + others.filter { other -> other.tracks.any { it.id == track.id } }.map { it.name })
                .distinctBy { it.normalized() }
        })
        onBack()
    }
    if (legacyOpen) LegacyArtistProfilesDialog(group, oldProfiles, data, vm) { legacyOpen = false }
    // The ranking keeps its own screen: ten rows with their play counts read better alone than
    // wedged under a library of four hundred titles.
    if (topOpen) ArtistTopDialog(
        artist = group.name,
        top = top,
        plays = topPlays,
        artwork = (top.firstOrNull() ?: ranked(allPlays).firstOrNull())?.artwork,
        period = topPeriod,
        onPeriod = if (insights != null) { value -> topPeriod = value } else null,
        since = topSince,
        onPlay = { track -> topOpen = false; vm.play(top, track) },
        onDismiss = { topOpen = false },
    )
    // Grouping from the fiche uses the same dialogue and the same call as the Albums tab, so
    // there is one behaviour and one place where a family is recorded.
    if (grouping && picked.size > 1) {
        val chosen = (catalog.albums + catalog.singles + catalog.participations).filter { it.id in picked }
        GroupEditionsDialog(chosen, { grouping = false }) { original ->
            vm.groupEditions(chosen.flatMap { it.editions }.map { it.id }.toSet(), original) {
                grouping = false; picked = emptySet(); onAlbum(it)
            }
        }
    }
    // A title corrected here changes what is displayed and nothing else: the file keeps its
    // tags, and the same release keeps its identity, so nothing merges behind the change.
    classifying?.let { album ->
        ReleaseKindDialog(album, { classifying = null }) { kind -> vm.classifyRelease(album.id, kind); classifying = null }
    }

    renaming?.let { album ->
        // The field starts from the tag title, not from the correction: this is where the reader
        // fixes a title, and seeing their own correction again would hide the mistake.
        var value by remember(album.id) { mutableStateOf(album.representative.name) }
        AlertDialog(
            onDismissRequest = { renaming = null },
            title = { Text("Nom de la sortie") },
            text = {
                Column {
                    Text("Seul l’affichage change ; le fichier audio n’est pas modifié.", style = MaterialTheme.typography.bodySmall)
                    Spacer(Modifier.height(10.dp))
                    OutlinedTextField(value, { value = it }, singleLine = true, modifier = Modifier.testTag("release_name_field"))
                }
            },
            confirmButton = { TextButton({ vm.renameRelease(album, value); renaming = null }) { Text("Enregistrer") } },
            dismissButton = {
                TextButton({ vm.renameRelease(album, null); renaming = null }, Modifier.testTag("release_name_reset")) {
                    Text("Rétablir le nom du fichier")
                }
            },
        )
    }
    if (editing) {
        var bio by remember(group.id, note) { mutableStateOf(note.biography) }
        var source by remember(group.id, note) { mutableStateOf(note.source) }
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
}

private enum class ArtistTrackSort(val label: String) {
    PLAYS("Les plus écoutés"), TITLE("A à Z"), ALBUM("Par album"), ADDED("Ajoutés récemment"),
    YEAR("Année"), LAST("Dernière écoute"), LEAST("Les moins écoutés"),
}

private enum class ArtistTrackFilter(val label: String) { ALL("Tous"), FAVORITES("Favoris"), NEVER("Jamais écoutés"), FEAT("En feat") }

/** A strip of theme-shaped choices, all visible; it scrolls sideways on a narrow screen. */
@Composable
internal fun ChoiceRow(labels: List<String>, selected: Int, tag: String, onSelect: (Int) -> Unit) {
    val universe = LocalUniverse.current
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        labels.forEachIndexed { index, label ->
            val on = index == selected
            Text(
                label,
                style = MaterialTheme.typography.labelMedium,
                color = if (on) universe.background else universe.text,
                modifier = Modifier.padding(vertical = 6.dp)
                    .background(if (on) universe.text else universe.surface.copy(alpha = .7f), RoundedCornerShape(50))
                    .clickable { onSelect(index) }.padding(horizontal = 12.dp, vertical = 8.dp).testTag("${tag}_$index"),
            )
        }
    }
}

@Composable
private fun MergeArtistDialog(name: String, others: List<String>, onDismiss: () -> Unit, onPick: (String) -> Unit) {
    var query by remember { mutableStateOf("") }
    var target by remember { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Fusionner $name") },
        text = {
            Column {
                val chosen = target
                if (chosen != null) Text("Tous les morceaux de $name seront attribués à $chosen dans GagMusic. Les fichiers ne sont pas modifiés.")
                else {
                    OutlinedTextField(query, { query = it }, label = { Text("Chercher un artiste") }, singleLine = true)
                    LazyColumn(Modifier.height(280.dp)) {
                        items(others.filter { it.contains(query, ignoreCase = true) }) { other ->
                            Text(other, Modifier.fillMaxWidth().clickable { target = other }.padding(vertical = 12.dp))
                        }
                    }
                }
            }
        },
        confirmButton = { target?.let { chosen -> TextButton({ onPick(chosen) }) { Text("Fusionner") } } },
        dismissButton = { TextButton(onDismiss) { Text("Annuler") } },
    )
}

private enum class ReleaseView(val label: String) { RELEASES("Sorties"), PARTICIPATIONS("Participations"), SINGLES("Singles") }

/** The personal ranking, on nine tenths of the screen, over the cover of the first title. */
@Composable
private fun ArtistTopDialog(
    artist: String,
    top: List<Track>,
    plays: Map<String, Int>,
    artwork: String?,
    period: PlayPeriod,
    onPeriod: ((PlayPeriod) -> Unit)?,
    since: String?,
    onPlay: (Track) -> Unit,
    onDismiss: () -> Unit,
) {
    val universe = LocalUniverse.current
    val shape = RoundedCornerShape(24.dp)
    val sinceLabel = since?.let { value ->
        runCatching {
            java.time.LocalDate.parse(value).format(java.time.format.DateTimeFormatter.ofPattern("d MMMM yyyy", java.util.Locale.FRENCH))
        }.getOrDefault(value)
    }
    androidx.compose.ui.window.Dialog(
        onDismissRequest = onDismiss,
        properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Box(
            Modifier.fillMaxWidth(.9f).fillMaxHeight(.9f).clip(shape).background(universe.background)
                .border(1.dp, Brush.linearGradient(listOf(universe.primary, universe.accent)), shape),
        ) {
            if (!artwork.isNullOrBlank()) {
                PuzzleBackdrop(artwork, playing = true, modifier = Modifier.matchParentSize(), calm = true)
                Box(Modifier.matchParentSize().background(universe.background.copy(alpha = .7f)))
            }
            Column(Modifier.fillMaxSize().padding(16.dp)) {
                Text(
                    "Top 10 · $artist",
                    style = MaterialTheme.typography.headlineMedium.copy(brush = Brush.linearGradient(listOf(universe.text, universe.accent))),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(10.dp))
                if (onPeriod != null) PeriodChips(period, onPeriod, fill = true)
                Text(
                    "Classement personnel${if (period == PlayPeriod.ALL && sinceLabel != null) " · depuis le $sinceLabel" else ""}",
                    style = MaterialTheme.typography.labelSmall,
                    color = universe.text.copy(alpha = .8f),
                    modifier = Modifier.padding(vertical = 8.dp),
                )
                Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
                    if (top.isEmpty()) Text("Aucune écoute sur cette période.", style = MaterialTheme.typography.bodyMedium)
                    top.forEachIndexed { index, track ->
                        Row(
                            Modifier.fillMaxWidth().clickable { onPlay(track) }.padding(vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                "${index + 1}",
                                style = MaterialTheme.typography.titleMedium,
                                color = if (index < 3) universe.accent else universe.text.copy(alpha = .7f),
                                modifier = Modifier.width(28.dp),
                            )
                            Artwork(track.artwork, track.title, Modifier.size(48.dp))
                            Spacer(Modifier.width(10.dp))
                            Column(Modifier.weight(1f)) {
                                Text(track.title, modifier = Modifier.titleMarquee(), style = MaterialTheme.typography.titleSmall, color = universe.text, maxLines = 1)
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    LyricBadge(track.id)
                                    Text(track.shownAlbum, style = MaterialTheme.typography.labelSmall, color = universe.text.copy(alpha = .75f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }
                            Spacer(Modifier.width(8.dp))
                            val count = plays[track.id] ?: 0
                            Text(plural(count, "écoute"), style = MaterialTheme.typography.labelMedium, color = universe.accent)
                        }
                    }
                }
                TextButton(onDismiss, Modifier.align(Alignment.End)) { Text("Fermer") }
            }
        }
    }
}

/**
 * One release in the list view: sleeve, title, then the facts that decide — kind, year,
 * number of titles. The same row shape as an artist keeps the two indexes readable together,
 * and the grid becomes the other way of looking, not another screen.
 */
@Composable
private fun AlbumIndexRow(
    group: AlbumGroup,
    selected: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onPlay: () -> Unit,
    onNext: () -> Unit,
) {
    val universe = LocalUniverse.current
    Box(Modifier.background(if (selected) universe.primary.copy(alpha = .10f) else Color.Transparent)) {
        Row(
            Modifier.fillMaxWidth().combinedClickable(onClick = onClick, onLongClick = onLongClick)
                .padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 8.dp).testTag("album_row_${group.id}"),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Artwork(group.artwork, group.name, Modifier.size(46.dp))
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(group.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    listOfNotNull(
                        group.artist.takeIf { it.isNotBlank() },
                        group.kind.label,
                        if (group.year > 0) "${group.year}" else null,
                        plural(group.tracks.size, "titre"),
                    ).joinToString(" · "),
                    style = MaterialTheme.typography.labelSmall,
                    color = universe.text.copy(alpha = .7f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            IconButton(onNext, Modifier.size(38.dp)) { Icon(Icons.Outlined.QueueMusic, "Lire ${group.name} ensuite", Modifier.size(18.dp)) }
            IconButton(onPlay, Modifier.size(38.dp)) { Icon(Icons.Outlined.PlayArrow, "Lire ${group.name}", Modifier.size(21.dp)) }
            Icon(Icons.Outlined.ChevronRight, null, Modifier.size(18.dp), tint = universe.text.copy(alpha = .45f))
        }
        HorizontalDivider(
            modifier = Modifier.align(Alignment.BottomStart).padding(start = 74.dp),
            color = universe.primary.copy(alpha = .18f),
        )
    }
}

/**
 * One artist in the index, drawn as the zoning draws it: rank, portrait, name, the two figures
 * that decide whether it is worth opening, and a chevron. The triangle reads the artist now;
 * a long press selects.
 *
 * A placeholder portrait is not a hole: initials on a tinted disc, the same shape a real
 * photograph takes once one is found.
 */
@Composable
private fun ArtistIndexRow(
    number: Int,
    group: ArtistGroup,
    portrait: String?,
    releases: Int,
    plays: Int,
    selected: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onPlay: () -> Unit,
    onNext: () -> Unit,
) {
    val universe = LocalUniverse.current
    Box(Modifier.background(if (selected) universe.primary.copy(alpha = .10f) else Color.Transparent)) {
        Row(
            Modifier.fillMaxWidth().combinedClickable(onClick = onClick, onLongClick = onLongClick)
                .padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 8.dp).testTag("artist_row_${group.id}"),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                "%02d".format(number),
                style = MaterialTheme.typography.labelSmall,
                color = universe.text.copy(alpha = if (number <= 3) .9f else .45f),
                modifier = Modifier.width(26.dp),
            )
            Artwork(portrait, group.name, Modifier.size(46.dp), round = true, artist = true)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    group.name,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    "${plural(group.tracks.size, "titre")} · ${plural(releases, "sortie")}" +
                        if (plays > 0) " · ${plural(plays, "écoute")}" else "",
                    style = MaterialTheme.typography.labelSmall,
                    color = universe.text.copy(alpha = .7f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            IconButton(onNext, Modifier.size(38.dp)) { Icon(Icons.Outlined.QueueMusic, "Lire ${group.name} ensuite", Modifier.size(18.dp)) }
            IconButton(onPlay, Modifier.size(38.dp)) { Icon(Icons.Outlined.PlayArrow, "Lire ${group.name}", Modifier.size(21.dp)) }
            Icon(Icons.Outlined.ChevronRight, null, Modifier.size(18.dp), tint = universe.text.copy(alpha = .45f))
        }
        // The rule sits inside the row and stops at the text: a full-width line would make the
        // rows look like a table, which is what the cards already suffered from.
        HorizontalDivider(
            modifier = Modifier.align(Alignment.BottomStart).padding(start = 100.dp),
            color = universe.primary.copy(alpha = .18f),
        )
    }
}

/** A collapsible block title: the count stays visible when the block is closed. */
@Composable
private fun ReleaseCard(
    group: AlbumGroup,
    onAlbum: (String) -> Unit,
    onPlay: () -> Unit,
    onNext: () -> Unit,
    repeated: Boolean = false,
    participation: Boolean = false,
    picked: Boolean = false,
    onPick: () -> Unit = {},
    onRename: () -> Unit = {},
    onClassify: () -> Unit = {},
    moved: Boolean = false,
    onMove: (() -> Unit)? = null,
    guest: String? = null,
    guestTitles: Int = 0,
) {
    val universe = LocalUniverse.current
    var menu by remember(group) { mutableStateOf(false) }
    val shown = if (guest != null) guestTitles else group.tracks.size
    val count = "$shown ${if (shown == 1) "titre" else "titres"}"
    val year = if (group.year > 0) "${group.year}" else null
    Box(Modifier.width(148.dp)) {
        GagCard(
            Modifier.fillMaxWidth()
                .combinedClickable(onClick = { if (picked) onPick() else onAlbum(group.id) }, onLongClick = onPick),
            selected = picked,
        ) {
            Column(Modifier.padding(8.dp)) {
                Box {
                    Artwork(group.artwork, group.name, Modifier.fillMaxWidth().aspectRatio(1f))
                }
                Spacer(Modifier.height(8.dp))
                Text(group.name, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis, minLines = 2)
                // Under a name that repeats, the figures lead: five identical titles would
                // otherwise be five identical cards.
                Text(
                    listOfNotNull(year, count).joinToString(" · "),
                    style = MaterialTheme.typography.labelSmall,
                    color = universe.text.copy(alpha = if (repeated) .92f else .7f),
                    maxLines = 1,
                )
                // An unknown kind leaves its line blank, so every card keeps the same height.
                Text(if (guest != null) "avec $guest" else if (group.kind == ReleaseKind.UNKNOWN) "" else group.kind.label, style = MaterialTheme.typography.labelSmall, color = universe.text.copy(alpha = .55f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                Row(Modifier.fillMaxWidth().padding(top = 4.dp)) {
                    val button = Modifier.size(40.dp).padding(3.dp)
                    Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                        IconButton(onNext, button) { Icon(Icons.Outlined.QueueMusic, "Lire ${group.name} ensuite", Modifier.size(19.dp), tint = universe.accent) }
                    }
                    Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                        IconButton(onPlay, button.themedFrame()) { Icon(Icons.Outlined.PlayArrow, "Lire ${group.name}", Modifier.size(19.dp), tint = universe.accent) }
                    }
                    Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                        IconButton({ menu = true }, button) { Icon(Icons.Outlined.MoreVert, "Actions pour ${group.name}", Modifier.size(19.dp), tint = universe.accent) }
                    }
                }
            }
        }
        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
            DropdownMenuItem({ Text("Corriger le nom de cette sortie") }, {
                menu = false
                onRename()
            })
            DropdownMenuItem({ Text("Classer cette sortie") }, {
                menu = false
                onClassify()
            })
            if (onMove != null) DropdownMenuItem({ Text(if (moved) "Retirer des Participations" else "Déplacer vers Participations") }, {
                menu = false
                onMove()
            })
        }
    }
}

@Composable
private fun ReleaseRow(
    group: AlbumGroup,
    onAlbum: (String) -> Unit,
    onPlay: () -> Unit,
    onNext: () -> Unit,
    compact: Boolean = false,
    /** Another release of this artist carries the same name; the figures have to lead. */
    repeated: Boolean = false,
    /** Part of a selection started by a long press. */
    picked: Boolean = false,
    onPick: () -> Unit = {},
    onRename: () -> Unit = {},
    /** The fiche lets a long press pick releases; other lists keep a plain tap. */
    selectable: Boolean = false,
) {
    val universe = LocalUniverse.current
    var menu by remember(group) { mutableStateOf(false) }
    Box(Modifier.fillMaxWidth()) {
    Row(
        Modifier.fillMaxWidth()
            .background(if (picked) universe.primary.copy(alpha = .10f) else Color.Transparent)
            // A long press starts a selection, exactly like the Albums tab; a plain tap opens
            // the release as long as nothing is selected.
            .then(
                if (selectable) Modifier.combinedClickable(
                    onClick = { if (picked) onPick() else onAlbum(group.id) },
                    onLongClick = onPick,
                ) else Modifier.clickable { onAlbum(group.id) }
            )
            .padding(horizontal = 20.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Artwork(group.artwork, group.name, Modifier.size(if (compact) 44.dp else 56.dp))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(group.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            val year = if (group.year > 0) "${group.year}" else null
            val count = "${group.tracks.size} ${if (group.tracks.size == 1) "titre" else "titres"}"
            if (repeated) {
                // The distinguishing facts first, in the reading colour: a name alone would
                // not say which of the five "Destinée Supremacy" this row is.
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        listOfNotNull(year, count).joinToString(" · "),
                        style = MaterialTheme.typography.labelSmall,
                        color = universe.text.copy(alpha = .92f),
                        maxLines = 1,
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        group.kind.label,
                        style = MaterialTheme.typography.labelSmall,
                        color = universe.text.copy(alpha = .55f),
                        maxLines = 1,
                    )
                }
            } else {
                Text(
                    listOfNotNull(year, group.kind.label, count).joinToString(" · "),
                    style = MaterialTheme.typography.labelSmall,
                    color = universe.text.copy(alpha = .68f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        IconButton(onNext, Modifier.size(40.dp)) { Icon(Icons.Outlined.QueueMusic, "Lire ${group.name} ensuite", Modifier.size(20.dp)) }
        IconButton(onPlay, Modifier.size(40.dp)) { Icon(Icons.Outlined.PlayArrow, "Lire ${group.name}", Modifier.size(22.dp)) }
        if (selectable) IconButton({ menu = true }, Modifier.size(36.dp)) { Icon(Icons.Outlined.MoreVert, "Actions pour ${group.name}", Modifier.size(20.dp)) }
    }
    }
    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
        DropdownMenuItem({ Text("Corriger le nom de cette sortie") }, {
            menu = false
            onRename()
        })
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
    onDismiss: () -> Unit,
    onPlayNext: () -> Unit,
    onAdd: () -> Unit,
    onBiography: () -> Unit,
    onPhotos: () -> Unit,
    onPortrait: () -> Unit,
    onEditBiography: () -> Unit,
    onLibrary: () -> Unit,
    onAllowMissing: (() -> Unit)?,
    onMerge: () -> Unit,
    warning: String?,
) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 8.dp).navigationBarsPadding()) {
            ArtistActionRow(Icons.Outlined.QueueMusic, "Lire ensuite", onPlayNext)
            ArtistActionRow(Icons.Outlined.PlaylistAdd, "Ajouter à une playlist", onAdd)
            ArtistActionRow(Icons.Outlined.LibraryMusic, "Ouvrir la bibliothèque complète", onLibrary)
            ArtistActionRow(Icons.Outlined.MergeType, "Fusionner avec un autre artiste", onMerge)
            if (warning != null) Text(warning, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp).testTag("artist_mbid_ambiguous"))
            HorizontalDivider(Modifier.padding(vertical = 6.dp))
            ArtistActionRow(Icons.Outlined.Search, "Rechercher une biographie en ligne", onBiography)
            HorizontalDivider(Modifier.padding(vertical = 6.dp))
            ArtistActionRow(Icons.Outlined.EditNote, if (hasBiography) "Modifier la biographie" else "Écrire la biographie", onEditBiography)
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
    var topOpen by remember(group.id) { mutableStateOf(false) }
    val universe = LocalUniverse.current
    val list = remember(group.id) { androidx.compose.foundation.lazy.LazyListState() }
    val hero = rememberHeroCollapse(group.id, list)
    val cover = group.artwork?.takeIf { it.isNotBlank() }
    val facts = listOfNotNull(
        group.year.takeIf { it > 0 }?.toString(),
        plural(group.tracks.size, "titre"),
        totalDurationLabel(group.tracks.sumOf { it.durationMs }),
    )
    val artistLinks = remember(group, data.catalog) { artistGroups(group.editions.flatMap { it.tracks }, data.catalog) }

    val insights = LocalStatsInsights.current
    val counts = remember(data.events) { data.events.groupingBy { it.trackId }.eachCount() }
    var topPeriod by rememberSaveable(group.id) { mutableStateOf(PlayPeriod.ALL) }
    val allPlays = remember(insights, counts) { insights?.trackPlays(PlayPeriod.ALL) ?: counts }
    val topPlays = remember(insights, topPeriod, allPlays) { insights?.trackPlays(topPeriod) ?: allPlays }
    fun ranked(plays: Map<String, Int>) = group.tracks.filter { plays.getOrDefault(it.id, 0) > 0 }
        .sortedByDescending { plays[it.id] }.take(10)
    val top = remember(group, topPlays) { ranked(topPlays) }
    val hasTop = remember(group, allPlays) { ranked(allPlays).isNotEmpty() }
    val topSince = remember(insights, data.events) { (insights?.events ?: data.events).minByOrNull { it.at }?.localDate }
    val chrome = Modifier.size(44.dp).padding(2.dp).themedChrome()

    Box(Modifier.fillMaxSize()) {
        if (cover != null) {
            PuzzleBackdrop(cover, playing = !topOpen, modifier = Modifier.matchParentSize())
            Box(Modifier.matchParentSize().background(universe.background.copy(alpha = .65f)))
        }
        TrackListScreen("Album", group.tracks, data, playback, vm, actions, fixedOrder = true, fullQueueWhenSearching = true,
            screenKey = ListScreenKeys.ALBUM, listState = list, modifier = Modifier.nestedScroll(hero.connection),
            banner = { onSearch ->
                stickyHeader(key = "hero") {
                    Box {
                        ArtistHero(
                            name = group.name, portrait = cover, stats = facts, collapse = hero.collapse,
                            onBack = onBack, onMenu = { menu = true }, heightTrim = hero.heightTrim,
                            roundPortrait = false, menuLabel = "Actions de l’album",
                        )
                        Box(Modifier.align(Alignment.TopEnd)) {
                            DropdownMenu(menu, { menu = false }) {
                                DropdownMenuItem({ Text("Lire ensuite") }, { menu = false; vm.next(group.tracks) })
                                DropdownMenuItem({ Text("Ajouter à une playlist") }, { menu = false; actions.add(group.tracks) })
                                DropdownMenuItem({ Text("Informations sur l’album") }, { menu = false; dialog = "info" })
                                DropdownMenuItem({ Text("Aller dans l’artiste") }, { menu = false; dialog = "artists" })
                                DropdownMenuItem({ Text("Changer la pochette") }, { menu = false; onCovers() })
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
                }
                item(key = "actions") {
                    Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            CompactPlayActions(
                                enabled = group.tracks.any { it.playable },
                                onPlay = { vm.play(group.tracks) },
                                onShuffle = { vm.play(group.tracks, shuffled = true) },
                                playTag = "album_play", shuffleTag = "album_shuffle", buttonModifier = chrome,
                            )
                            IconButton({ vm.next(group.tracks) }, chrome) { Icon(Icons.Outlined.QueueMusic, "Lire ensuite", Modifier.size(21.dp)) }
                            IconButton(onSearch, chrome) { Icon(Icons.Outlined.Search, "Rechercher", Modifier.size(21.dp)) }
                            Spacer(Modifier.weight(1f))
                            if (hasTop) TextButton({ topOpen = true }, Modifier.themedChrome().testTag("album_top_button")) {
                                Icon(Icons.Outlined.TrendingUp, null, Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Top 10")
                            }
                        }
                        artistLinks.forEach { artist -> TextButton({ onArtist(artist.id) }) { Text(artist.name) } }
                        if (group.editions.size > 1) Text("${group.editions.size} éditions · ordre d’origine retenu, puis ajouts", style = MaterialTheme.typography.bodySmall)
                        data.covers[group.representative.tracks.first().albumKey]?.let { saved -> SavedAttribution("Pochette d’affichage seulement · fichiers intacts\n${saved.source}") }
                    }
                }
            })
    }
    if (topOpen) ArtistTopDialog(
        artist = group.name, top = top, plays = topPlays,
        artwork = cover, period = topPeriod,
        onPeriod = if (insights != null) { value -> topPeriod = value } else null,
        since = topSince,
        onPlay = { track -> topOpen = false; vm.play(top, track) },
        onDismiss = { topOpen = false },
    )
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
    if (count <= 1) "$count $singular" else "$count $singular${if (singular.endsWith("au")) "x" else "s"}"
