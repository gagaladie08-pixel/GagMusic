@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class, androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.gagmusic.app.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.gagmusic.app.clips.ClipStill
import com.gagmusic.app.data.*
import com.gagmusic.app.ui.components.*
import com.gagmusic.app.ui.theme.LocalUniverse
import com.novastats.app.HostListening
import com.novastats.app.domain.Dates

/** The same orders as the music's Artists tab, counted in clips and views. */
private enum class ArtistSort(val label: String) {
    NAME_ASC("Nom A → Z"),
    NAME_DESC("Nom Z → A"),
    MOST_VIEWS("Nombre de vues → moins de vues"),
    MOST_CLIPS("Plus de clips → moins de clips"),
    FEWEST_CLIPS("Moins de clips → plus de clips"),
}

private fun rangeOf(period: PlayPeriod): LongRange? =
    if (period == PlayPeriod.ALL) null else Dates.statsRangeFor(period.stats, java.time.LocalDate.now()).let { it.fromMs..it.toMs }

/** What the artist list and the artist page both read. */
private class ArtistViews(
    val keys: Map<Long, Pair<String, String>>,
    val listens: Map<Pair<String, String>, List<Long>>,
) {
    fun of(artist: ClipArtist, period: PlayPeriod) = clipArtistViews(artist, keys, listens, rangeOf(period))
    fun of(clip: Clip, range: LongRange?): Int {
        val times = listens[keys[clip.video.id]].orEmpty()
        return if (range == null) times.size else times.count { it in range }
    }
}

/**
 * GagTube's Artistes tab: the music's one, with clips. [opened] is the artist whose page is shown.
 * Doubtful names stay in "À corriger" and do not create artists.
 */
@Composable
internal fun TubeArtists(
    clips: List<Clip>,
    listening: HostListening?,
    actions: ClipActions,
    opened: String?,
    onOpen: (String?) -> Unit,
    portrait: (String) -> String?,
    biography: (String) -> String,
    onPlayNext: (List<Clip>) -> Unit,
    onPlaylist: (Collection<Long>) -> Unit,
    onMerge: (List<Clip>, String, String) -> Unit,
) {
    val byId = remember(clips) { clips.associateBy { it.video.id } }
    val named = remember(clips) { clips.filterNot { it.info.review } }
    val artists = remember(named) { clipArtists(named.map { ClipCredit(it.video.id, it.info.artist, it.info.statsTitle) }) }
    val keys = remember(named) { named.associate { it.video.id to clipListenKey(it.info.statsTitle, it.info.artist) } }
    val listens = remember(listening) {
        listening?.listens.orEmpty().groupBy({ clipListenKey(it.title, it.artists.firstOrNull().orEmpty()) }, { it.at })
    }
    val views = remember(keys, listens) { ArtistViews(keys, listens) }
    val insights = LocalStatsInsights.current
    fun photo(name: String) = insights?.photo(name) ?: portrait(name)

    val artist = artists.firstOrNull { it.key == opened }
    // An artist whose last clip was corrected away closes its page.
    LaunchedEffect(opened, artist == null, artists.isEmpty()) { if (opened != null && artist == null && artists.isNotEmpty()) onOpen(null) }
    if (artist == null) ArtistIndex(artists, byId, views, ::photo, actions, onOpen, onPlayNext, onPlaylist)
    else {
        BackHandler { onOpen(null) }
        key(artist.key) {
            ArtistPage(artist, artists, byId, views, photo(artist.name), biography(artist.name), actions, { onOpen(null) }, onPlayNext, onPlaylist) { queue, target ->
                onOpen(null)
                onMerge(queue, artist.name, target)
            }
        }
    }
}

@Composable
private fun ArtistIndex(
    artists: List<ClipArtist>,
    byId: Map<Long, Clip>,
    views: ArtistViews,
    photo: (String) -> String?,
    actions: ClipActions,
    onOpen: (String?) -> Unit,
    onPlayNext: (List<Clip>) -> Unit,
    onPlaylist: (Collection<Long>) -> Unit,
) {
    val universe = LocalUniverse.current
    val preferences = LocalContext.current.getSharedPreferences("gagtube_artists", 0)
    var query by rememberSaveable { mutableStateOf("") }
    var searching by rememberSaveable { mutableStateOf(false) }
    var columns by rememberSaveable { mutableIntStateOf(preferences.getInt("columns", 0)) }
    var sortName by rememberSaveable { mutableStateOf(preferences.getString("sort", ArtistSort.NAME_ASC.name)!!) }
    val sort = ArtistSort.entries.firstOrNull { it.name == sortName } ?: ArtistSort.NAME_ASC
    var periodName by rememberSaveable { mutableStateOf(preferences.getString("period", PlayPeriod.ALL.name)!!) }
    val period = PlayPeriod.entries.firstOrNull { it.name == periodName } ?: PlayPeriod.ALL
    var sortOpen by remember { mutableStateOf(false) }
    var selected by remember { mutableStateOf(emptySet<String>()) }

    val plays = remember(artists, views, period, sort) {
        artists.associate { it.key to views.of(it, if (sort == ArtistSort.MOST_VIEWS) period else PlayPeriod.ALL) }
    }
    val shown = remember(artists, query, sort, plays) {
        val found = artists.filter { ClipRules.normalize(query) in ClipRules.normalize(it.name) }.sortedBy { it.key }
        when (sort) {
            ArtistSort.NAME_ASC -> found
            ArtistSort.NAME_DESC -> found.asReversed()
            ArtistSort.MOST_VIEWS -> found.sortedByDescending { plays[it.key] }
            ArtistSort.MOST_CLIPS -> found.sortedByDescending { it.all.size }
            ArtistSort.FEWEST_CLIPS -> found.sortedBy { it.all.size }
        }
    }
    fun clipsOf(artist: ClipArtist) = artist.all.mapNotNull(byId::get)
    fun queue(list: List<ClipArtist>) = list.flatMap(::clipsOf).distinctBy { it.video.id }
    fun play(list: List<Clip>, shuffled: Boolean = false) {
        val queue = if (shuffled) list.shuffled() else list
        queue.firstOrNull()?.let { actions.play(queue, it) }
    }
    fun select(key: String) { selected = if (key in selected) selected - key else selected + key }
    fun tap(artist: ClipArtist) = if (selected.isNotEmpty()) select(artist.key) else onOpen(artist.key)
    BackHandler(selected.isNotEmpty()) { selected = emptySet() }

    val chrome = Modifier.size(44.dp).padding(4.dp).themedFrame()
    val count = shown.sumOf { it.own.size }
    Box(Modifier.fillMaxSize()) {
        // The artist of the week, endlessly taken apart and rebuilt behind the index.
        val week = com.novastats.app.ui.screens.rememberArtistOfTheWeekImage { name -> photo(name) }
        if (week != null) {
            PuzzleBackdrop(week, playing = true, modifier = Modifier.matchParentSize(), calm = true)
            Box(Modifier.matchParentSize().background(universe.background.copy(alpha = .65f)))
        }
        Column(Modifier.fillMaxSize()) {
            Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(if (selected.isEmpty()) "Artistes" else "${selected.size} sélectionné(s)", Modifier.weight(1f),
                    style = MaterialTheme.typography.headlineMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (selected.isEmpty()) {
                    CompactPlayActions(enabled = shown.isNotEmpty(), onPlay = { play(queue(shown)) }, onShuffle = { play(queue(shown), true) },
                        playTag = "tube_artists_play", shuffleTag = "tube_artists_shuffle", buttonModifier = chrome)
                    IconButton({ searching = !searching; if (!searching) query = "" }, chrome) { Icon(Icons.Outlined.Search, "Rechercher") }
                    Box {
                        IconButton({ sortOpen = true }, chrome) { Icon(Icons.Outlined.Sort, "Trier par nom, clips ou vues") }
                        DropdownMenu(sortOpen, { sortOpen = false }) {
                            ArtistSort.entries.forEach { value ->
                                DropdownMenuItem({ Text((if (sort == value) "✓ " else "") + value.label) }, {
                                    sortName = value.name; preferences.edit().putString("sort", value.name).apply(); sortOpen = false
                                })
                            }
                        }
                    }
                    IconButton({ columns = GridView.next(columns); preferences.edit().putInt("columns", columns).apply() }, chrome) {
                        Icon(if (columns == 4) Icons.Outlined.ViewList else Icons.Outlined.GridView, "Changer l’affichage")
                    }
                } else IconButton({ selected = emptySet() }) { Icon(Icons.Outlined.Close, "Quitter la sélection") }
            }
            Text(
                if (selected.isNotEmpty()) plural(selected.size, "artiste") else "${plural(shown.size, "artiste")} · ${plural(count, "clip")}",
                style = MaterialTheme.typography.bodySmall, color = universe.text.copy(alpha = .8f),
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 3.dp),
            )
            if (sort == ArtistSort.MOST_VIEWS) PeriodChips(period, { periodName = it.name; preferences.edit().putString("period", it.name).apply() },
                Modifier.padding(horizontal = 20.dp), fill = true)
            HorizontalDivider(color = universe.primary.copy(alpha = .22f))
            if (searching) OutlinedTextField(query, { query = it; selected = emptySet() }, Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
                label = { Text("Nom de l’artiste") }, singleLine = true)
            if (selected.isNotEmpty()) Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                val chosen = queue(shown.filter { it.key in selected })
                OutlinedButton({ onPlayNext(chosen); selected = emptySet() }) { Text("Lire ensuite") }
                OutlinedButton({ onPlaylist(chosen.map { it.video.id }); selected = emptySet() }) { Text("Ajouter à une playlist") }
            }
            val empty: @Composable () -> Unit = {
                EmptyState(if (query.isBlank()) "Aucun artiste" else "Aucun résultat",
                    "Les artistes lus dans le nom de vos clips apparaissent ici. Les noms douteux attendent dans Paramètres → « À corriger ».",
                    Icons.Outlined.PeopleOutline)
            }
            if (columns == 0) LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
                itemsIndexed(shown, key = { _, it -> it.key }) { number, artist ->
                    Row(
                        Modifier.fillMaxWidth().background(if (artist.key in selected) universe.primary.copy(alpha = .10f) else Color.Transparent)
                            .combinedClickable(onClick = { tap(artist) }, onLongClick = { select(artist.key) })
                            .padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("%02d".format(number + 1), Modifier.width(26.dp), style = MaterialTheme.typography.labelSmall,
                            color = universe.text.copy(alpha = if (number < 3) .9f else .45f))
                        Artwork(photo(artist.name), artist.name, Modifier.size(46.dp), round = true, artist = true)
                        Column(Modifier.weight(1f).padding(start = 12.dp)) {
                            Text(artist.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            val total = plays[artist.key] ?: 0
                            Text(
                                listOfNotNull(plural(artist.own.size, "clip"),
                                    artist.guest.size.takeIf { it > 0 }?.let { plural(it, "participation") },
                                    total.takeIf { it > 0 }?.let { plural(it, "vue") }).joinToString(" · "),
                                style = MaterialTheme.typography.labelSmall, color = universe.text.copy(alpha = .7f), maxLines = 1, overflow = TextOverflow.Ellipsis,
                            )
                        }
                        IconButton({ onPlayNext(clipsOf(artist)) }, Modifier.size(38.dp)) { Icon(Icons.Outlined.QueueMusic, "Lire ${artist.name} ensuite", Modifier.size(18.dp)) }
                        IconButton({ play(clipsOf(artist)) }, Modifier.size(38.dp)) { Icon(Icons.Outlined.PlayArrow, "Lire ${artist.name}", Modifier.size(21.dp)) }
                        Icon(Icons.Outlined.ChevronRight, null, Modifier.size(18.dp), tint = universe.text.copy(alpha = .45f))
                    }
                    HorizontalDivider(Modifier.padding(start = 100.dp), color = universe.primary.copy(alpha = .18f))
                }
                if (shown.isEmpty()) item(key = "empty") { empty() }
            } else BoxWithConstraints(Modifier.fillMaxSize()) {
                val gutter = 10.dp
                val gridColumns = columns.coerceIn(1, 4)
                val cell = ((maxWidth - 24.dp - gutter * (gridColumns - 1)) / gridColumns).coerceAtLeast(48.dp)
                LazyVerticalGrid(GridCells.Fixed(gridColumns), Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 24.dp),
                    horizontalArrangement = Arrangement.spacedBy(gutter), verticalArrangement = Arrangement.spacedBy(22.dp)) {
                    items(shown, key = { it.key }) { artist ->
                        val byViews = sort == ArtistSort.MOST_VIEWS
                        val figure = if (byViews) plays[artist.key] ?: 0 else artist.all.size
                        val word = if (byViews) "vue" else "clip"
                        ArtistGridCard(
                            name = artist.name, portrait = photo(artist.name),
                            badge = "${compactCount(figure)} $word${if (figure > 1) "s" else ""}",
                            badgeLabel = plural(figure, word), circle = cell, gutter = gutter,
                            selected = artist.key in selected,
                            onClick = { tap(artist) }, onLongClick = { select(artist.key) },
                        )
                    }
                    if (shown.isEmpty()) item(span = { GridItemSpan(gridColumns) }) { empty() }
                }
            }
        }
    }
}

/** The rows of cards of an artist page; an empty one is skipped. */
private enum class ClipRowView(val label: String) { MV("MV"), LIVE("Live"), DANCE("Dance"), GUEST("Participations") }

/** The orders and filters of the music's artist page, for clips. */
private enum class ClipTrackSort(val label: String) {
    VIEWS("Les plus vus"), TITLE("A à Z"), TYPE("Par type"), ADDED("Ajoutés récemment"), LAST("Dernière vue"), LEAST("Les moins vus"),
}

private enum class ClipTrackFilter(val label: String) { ALL("Tous"), FAVORITES("Favoris"), NEVER("Jamais vus"), FEAT("En feat") }

private fun day(ms: Long): String = java.time.Instant.ofEpochMilli(ms).atZone(java.time.ZoneId.systemDefault()).toLocalDate()
    .format(java.time.format.DateTimeFormatter.ofPattern("d MMMM yyyy", java.util.Locale.FRENCH))

/** The other artists of a shared clip. */
private fun featuring(clip: Clip, artist: ClipArtist): String? = clip.info.artist.split(',').map(String::trim)
    .filter { it.isNotEmpty() && ClipRules.normalize(it) != artist.key }
    .takeIf { it.isNotEmpty() }?.joinToString(", ", prefix = "Avec ")

@Composable
private fun ArtistPage(
    artist: ClipArtist,
    artists: List<ClipArtist>,
    byId: Map<Long, Clip>,
    views: ArtistViews,
    portrait: String?,
    biography: String,
    actions: ClipActions,
    onBack: () -> Unit,
    onPlayNext: (List<Clip>) -> Unit,
    onPlaylist: (Collection<Long>) -> Unit,
    onMerge: (List<Clip>, String) -> Unit,
) {
    val universe = LocalUniverse.current
    val density = LocalDensity.current
    val list = rememberLazyListState()
    val own = artist.own.mapNotNull(byId::get)
    val guest = artist.guest.mapNotNull(byId::get)
    val all = (own + guest).sortedBy { ClipRules.normalize(it.info.title) }
    var biographyOpen by rememberSaveable { mutableStateOf(false) }
    var recordsOpen by rememberSaveable { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }
    var merging by remember { mutableStateOf(false) }
    var topOpen by remember { mutableStateOf(false) }
    var topPeriod by rememberSaveable { mutableStateOf(PlayPeriod.ALL) }
    var rowView by rememberSaveable { mutableStateOf(ClipRowView.MV) }
    val context = LocalContext.current
    val preferences = remember { context.getSharedPreferences("gagtube_artists", 0) }
    var clipSort by remember { mutableStateOf(ClipTrackSort.entries.firstOrNull { it.name == preferences.getString("clip_sort", null) } ?: ClipTrackSort.VIEWS) }
    var clipFilter by rememberSaveable { mutableStateOf(ClipTrackFilter.ALL) }
    var sortMenu by remember { mutableStateOf(false) }
    val records = com.novastats.app.ui.screens.rememberArtistRecords(artist.name)
    val story = remember(artist, artists, views) { clipStory(artist, artists, views.keys, views.listens) }
    val allViews = all.associate { it.video.id to views.of(it, null) }
    // The clips come newest first, as Android lists them.
    val added = byId.keys.withIndex().associate { it.value to it.index }
    val shownClips = all.filter { clip ->
        when (clipFilter) {
            ClipTrackFilter.ALL -> true
            ClipTrackFilter.FAVORITES -> clip.favorite
            ClipTrackFilter.NEVER -> (allViews[clip.video.id] ?: 0) == 0
            ClipTrackFilter.FEAT -> featuring(clip, artist) != null
        }
    }.let { kept ->
        when (clipSort) {
            ClipTrackSort.TITLE -> kept
            ClipTrackSort.VIEWS -> kept.sortedByDescending { allViews[it.video.id] }
            ClipTrackSort.LEAST -> kept.sortedBy { allViews[it.video.id] }
            ClipTrackSort.TYPE -> kept.sortedBy { it.type }
            ClipTrackSort.ADDED -> kept.sortedBy { added[it.video.id] }
            ClipTrackSort.LAST -> kept.sortedByDescending { views.listens[views.keys[it.video.id]]?.maxOrNull() ?: 0L }
        }
    }

    fun ranked(period: PlayPeriod): List<Pair<Clip, Int>> {
        val range = rangeOf(period)
        return all.distinctBy { views.keys[it.video.id] }.map { it to views.of(it, range) }
            .filter { it.second > 0 }.sortedByDescending { it.second }.take(10)
    }
    fun play(queue: List<Clip>, start: Clip? = null) { (start ?: queue.firstOrNull())?.let { actions.play(queue, it) } }

    // The banner folds with the scroll and opens again only at the top of the page, as for music.
    val heroPx = with(density) { (ArtistHeroHeight - ArtistPinnedHeight).toPx() }.coerceAtLeast(1f)
    val offset = remember { mutableFloatStateOf(0f) }
    val heroScroll = remember(heroPx) {
        object : androidx.compose.ui.input.nestedscroll.NestedScrollConnection {
            override fun onPreScroll(available: androidx.compose.ui.geometry.Offset, source: androidx.compose.ui.input.nestedscroll.NestedScrollSource): androidx.compose.ui.geometry.Offset {
                if (available.y > 0f) return androidx.compose.ui.geometry.Offset.Zero
                val previous = offset.floatValue
                val next = (previous + available.y).coerceIn(-heroPx, 0f)
                offset.floatValue = next
                return androidx.compose.ui.geometry.Offset(0f, next - previous)
            }
        }
    }
    val atTop by remember { derivedStateOf { list.firstVisibleItemIndex == 0 && list.firstVisibleItemScrollOffset == 0 } }
    LaunchedEffect(atTop) { if (atTop) offset.floatValue = 0f }

    val chrome = Modifier.size(44.dp).padding(4.dp).themedFrame()
    Box(Modifier.fillMaxSize()) {
        if (!portrait.isNullOrBlank()) {
            // Paused while the Top 10 covers the page, so only one puzzle runs at a time.
            PuzzleBackdrop(portrait, playing = !topOpen, modifier = Modifier.matchParentSize(), calm = true)
            Box(Modifier.matchParentSize().background(universe.background.copy(alpha = .65f)))
        }
        LazyColumn(Modifier.fillMaxSize().nestedScroll(heroScroll), state = list, contentPadding = PaddingValues(bottom = 24.dp)) {
            stickyHeader(key = "hero") {
                val total = all.sumOf { it.video.durationMs }
                ArtistHero(
                    name = artist.name, portrait = portrait,
                    stats = listOfNotNull(plural(own.size, "clip"),
                        guest.size.takeIf { it > 0 }?.let { plural(it, "participation") },
                        total.takeIf { it > 0 }?.let(::totalDurationLabel)),
                    collapse = (-offset.floatValue / heroPx).coerceIn(0f, 1f),
                    onBack = onBack, onMenu = { menu = true },
                    heightTrim = with(density) { (-offset.floatValue).toDp() },
                )
            }
            item(key = "actions") {
                Row(Modifier.fillMaxWidth().padding(start = 12.dp, end = 8.dp, top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    CompactPlayActions(enabled = all.isNotEmpty(), onPlay = { play(all) }, onShuffle = { play(all.shuffled()) },
                        playTag = "tube_artist_play", shuffleTag = "tube_artist_shuffle", buttonModifier = chrome)
                    IconButton({ onPlayNext(all) }, chrome) { Icon(Icons.Outlined.QueueMusic, "Lire ensuite", Modifier.size(21.dp)) }
                    Spacer(Modifier.weight(1f))
                    if (ranked(PlayPeriod.ALL).isNotEmpty()) TextButton({ topOpen = true }, Modifier.height(36.dp).themedFrame(), contentPadding = PaddingValues(horizontal = 10.dp)) {
                        Icon(Icons.Outlined.TrendingUp, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Top 10", maxLines = 1)
                    }
                    Box {
                        IconButton({ menu = true }, chrome) { Icon(Icons.Outlined.MoreVert, "Actions de l’artiste") }
                        DropdownMenu(menu, { menu = false }) {
                            DropdownMenuItem({ Text("Lire ensuite") }, { menu = false; onPlayNext(all) })
                            DropdownMenuItem({ Text("Ajouter à une playlist") }, { menu = false; onPlaylist(all.map { it.video.id }) })
                            if (artists.size > 1) DropdownMenuItem({ Text("Fusionner avec un autre artiste") }, { menu = false; merging = true })
                        }
                    }
                }
            }
            if (story != null) item(key = "story") {
                Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 6.dp)
                    .background(universe.surface.copy(alpha = .8f), RoundedCornerShape(14.dp))
                    .clickable { topOpen = true }.padding(14.dp)) {
                    Text("${plural(story.views, "vue")} · ton ${if (story.rank == 1) "1er" else "${story.rank}e"} artiste en clips", style = MaterialTheme.typography.titleSmall)
                    ranked(PlayPeriod.ALL).firstOrNull()?.let {
                        Text("Clip préféré : ${it.first.info.shownTitle}", style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    Text("Avec toi depuis ${day(story.firstMs)} · dernière vue ${day(story.lastMs)}",
                        style = MaterialTheme.typography.bodySmall, color = universe.text.copy(alpha = .75f))
                }
            }
            item(key = "cards") {
                val rows = mapOf(
                    ClipRowView.MV to own.filter { it.type == ClipType.MV },
                    ClipRowView.LIVE to own.filter { it.type == ClipType.LIVE },
                    ClipRowView.DANCE to own.filter { it.type == ClipType.DANCE },
                    ClipRowView.GUEST to guest,
                ).filterValues { it.isNotEmpty() }
                val rowViews = rows.keys.toList()
                val view = rowView.takeIf { it in rowViews } ?: rowViews.firstOrNull() ?: return@item
                val cards = rows.getValue(view)
                Column(Modifier.fillMaxWidth().padding(top = 10.dp, bottom = 4.dp)) {
                    Box(Modifier.padding(horizontal = 20.dp)) {
                        ChoiceRow(rowViews.map { it.label }, rowViews.indexOf(view), "tube_artist_view") { rowView = rowViews[it] }
                    }
                    LazyRow(contentPadding = PaddingValues(horizontal = 20.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        items(cards, key = { it.video.id }) { clip -> ClipArtistCard(clip, cards, actions, onPlayNext) }
                    }
                }
            }
            if (biography.isNotBlank() || records.isNotEmpty()) item(key = "biography") {
                Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("À propos", Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                        if (biography.isNotBlank()) TextButton({ biographyOpen = !biographyOpen }) { Text(if (biographyOpen) "Réduire" else "Lire la suite") }
                    }
                    if (biography.isNotBlank()) Text(biography, style = MaterialTheme.typography.bodyMedium, color = universe.text.copy(alpha = .9f),
                        maxLines = if (biographyOpen) Int.MAX_VALUE else 3, overflow = TextOverflow.Ellipsis)
                    if (records.isNotEmpty()) {
                        Text("Records NovaStats (${records.size})", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 10.dp))
                        (if (recordsOpen) records else records.take(3)).forEach {
                            Text(it, style = MaterialTheme.typography.bodySmall, color = universe.text.copy(alpha = .9f), modifier = Modifier.padding(top = 2.dp))
                        }
                        if (records.size > 3) TextButton({ recordsOpen = !recordsOpen }) { Text(if (recordsOpen) "Réduire les records" else "Tous les records") }
                    }
                }
            }
            item(key = "library_header") {
                Column(Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 18.dp, bottom = 4.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Tous les clips", Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                        Box {
                            TextButton({ sortMenu = true }) { Text("Trier : ${clipSort.label}") }
                            DropdownMenu(sortMenu, { sortMenu = false }) {
                                ClipTrackSort.entries.forEach { choice ->
                                    DropdownMenuItem({ Text(choice.label) }, {
                                        sortMenu = false; clipSort = choice
                                        preferences.edit().putString("clip_sort", choice.name).apply()
                                    })
                                }
                            }
                        }
                    }
                    ChoiceRow(ClipTrackFilter.entries.map { it.label }, clipFilter.ordinal, "tube_artist_filter") { clipFilter = ClipTrackFilter.entries[it] }
                    if (shownClips.isEmpty()) Text("Aucun clip avec ce filtre.", style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 8.dp))
                }
            }
            items(shownClips, key = { "all:${it.video.id}" }) { clip ->
                Column {
                    ClipRow(clip, Modifier.clickable { play(shownClips, clip) }) { ClipMenu(clip, actions) }
                    featuring(clip, artist)?.let {
                        Text(it, style = MaterialTheme.typography.labelSmall, color = universe.text.copy(alpha = .7f), modifier = Modifier.padding(start = 124.dp))
                    }
                }
            }
        }
    }

    if (merging) MergeClipArtist(artist.name, artists.filter { it.key != artist.key }.map { it.name }, { merging = false }) { target ->
        merging = false
        onMerge(all, target)
    }

    if (topOpen) {
        val top = ranked(topPeriod)
        val shape = RoundedCornerShape(24.dp)
        androidx.compose.ui.window.Dialog(
            onDismissRequest = { topOpen = false },
            properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false),
        ) {
            Box(Modifier.fillMaxWidth(.9f).fillMaxHeight(.9f).clip(shape).background(universe.background)
                .border(1.dp, Brush.linearGradient(listOf(universe.primary, universe.accent)), shape)) {
                if (!portrait.isNullOrBlank()) {
                    PuzzleBackdrop(portrait, playing = true, modifier = Modifier.matchParentSize(), calm = true)
                    Box(Modifier.matchParentSize().background(universe.background.copy(alpha = .7f)))
                }
                Column(Modifier.fillMaxSize().padding(16.dp)) {
                    Text("Top 10 · ${artist.name}", maxLines = 2, overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.headlineMedium.copy(brush = Brush.linearGradient(listOf(universe.text, universe.accent))))
                    Spacer(Modifier.height(10.dp))
                    PeriodChips(topPeriod, { topPeriod = it }, fill = true)
                    Spacer(Modifier.height(8.dp))
                    Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
                        if (top.isEmpty()) Text("Aucune vue sur cette période.", style = MaterialTheme.typography.bodyMedium)
                        top.forEachIndexed { index, (clip, count) ->
                            Row(Modifier.fillMaxWidth().clickable { topOpen = false; play(top.map { it.first }, clip) }.padding(vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically) {
                                Text("${index + 1}", Modifier.width(28.dp), style = MaterialTheme.typography.titleMedium,
                                    color = if (index < 3) universe.accent else universe.text.copy(alpha = .7f))
                                ClipStill(clip.video.id, Modifier.size(72.dp, 40.dp))
                                Text(clip.info.shownTitle, Modifier.weight(1f).padding(horizontal = 10.dp), style = MaterialTheme.typography.titleSmall,
                                    color = universe.text, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                Text(plural(count, "vue"), style = MaterialTheme.typography.labelMedium, color = universe.accent)
                            }
                        }
                    }
                    TextButton({ topOpen = false }, Modifier.align(Alignment.End)) { Text("Fermer") }
                }
            }
        }
    }
}

@Composable
private fun MergeClipArtist(name: String, others: List<String>, onDismiss: () -> Unit, onPick: (String) -> Unit) {
    var query by remember { mutableStateOf("") }
    var target by remember { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Fusionner $name") },
        text = {
            Column {
                val chosen = target
                if (chosen != null) Text("Tous les clips de $name seront attribués à $chosen dans GagTube. Les fichiers ne sont pas modifiés.")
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

@Composable
private fun ClipArtistCard(clip: Clip, queue: List<Clip>, actions: ClipActions, onPlayNext: (List<Clip>) -> Unit) {
    val universe = LocalUniverse.current
    GagCard(Modifier.width(200.dp).clickable { actions.play(queue, clip) }) {
        Column(Modifier.padding(8.dp)) {
            ClipStill(clip.video.id, Modifier.fillMaxWidth().aspectRatio(16f / 9f))
            Spacer(Modifier.height(8.dp))
            Text(clip.info.shownTitle, style = MaterialTheme.typography.titleSmall, maxLines = 2, minLines = 2, overflow = TextOverflow.Ellipsis)
            Text("${clip.type.label} · ${durationLabel(clip.video.durationMs)}", style = MaterialTheme.typography.labelSmall, color = universe.text.copy(alpha = .7f))
            Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
                val button = Modifier.size(40.dp).padding(3.dp)
                IconButton({ onPlayNext(listOf(clip)) }, button) { Icon(Icons.Outlined.QueueMusic, "Lire ensuite", Modifier.size(19.dp), tint = universe.accent) }
                IconButton({ actions.play(queue, clip) }, button.themedFrame()) { Icon(Icons.Outlined.PlayArrow, "Lire", Modifier.size(19.dp), tint = universe.accent) }
                ClipMenu(clip, actions)
            }
        }
    }
}
