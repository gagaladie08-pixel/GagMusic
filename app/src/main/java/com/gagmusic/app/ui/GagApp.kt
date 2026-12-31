@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
package com.gagmusic.app.ui

import androidx.compose.material3.SnackbarHostState
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.draw.clip
import androidx.activity.compose.BackHandler
import androidx.compose.animation.*
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.selection.selectable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.platform.LocalContext
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.novastats.app.ui.navigation.NovaApp
import com.novastats.app.ui.navigation.PendingNav
import com.novastats.app.ui.theme.Nova
import com.novastats.app.ui.theme.isPride
import com.novastats.app.ui.theme.NovaStatsTheme
import com.novastats.app.ui.theme.NovaTabGlyph
import com.novastats.app.ui.theme.ThemedTabIcon
import com.novastats.app.ui.theme.NovaThemes
import com.novastats.app.ui.theme.ThemeEvents
import com.novastats.app.ui.theme.ThemeFxHost
import androidx.lifecycle.viewmodel.compose.viewModel
import com.gagmusic.app.PartyViewModel
import com.gagmusic.app.PartyViewModelFactory
import com.gagmusic.app.hostSongs
import com.gagmusic.app.INITIAL_TAB
import com.gagmusic.app.MainViewModel
import com.gagmusic.app.PlaybackUi
import com.gagmusic.app.PlayerPresentation
import com.gagmusic.app.data.*
import com.gagmusic.app.enrichment.resolveLyrics
import com.gagmusic.app.ui.ListScreenKeys
import com.gagmusic.app.ui.components.*
import com.gagmusic.app.ui.screens.*
import com.gagmusic.app.ui.theme.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Read by the activity: only the open player turns into a floating window on leaving. */
internal val playerVisible = mutableStateOf(false)

private data class MainTab(val name: String, val icon: ImageVector)
private val mainTabs = listOf(MainTab("Accueil", Icons.Outlined.Home), MainTab("Bibliothèque", Icons.Outlined.LibraryMusic), MainTab("Artistes", Icons.Outlined.PeopleOutline), MainTab("Albums", Icons.Outlined.Album), MainTab("Playlists", Icons.Outlined.QueueMusic), MainTab("Listening Party", Icons.Outlined.Groups), MainTab("GagTube", Icons.Outlined.OndemandVideo), MainTab("Stats", Icons.Outlined.BarChart))

@Composable
fun GagApp(vm: MainViewModel, onRequestAudio: () -> Unit, onRequestNotifications: () -> Unit, onSystemSettings: () -> Unit, onDeleteFiles: (List<Track>) -> Unit, onChooseImage: (String, String) -> Unit) {
    val partyVm: PartyViewModel = viewModel(factory = PartyViewModelFactory(androidx.compose.ui.platform.LocalContext.current.applicationContext as android.app.Application))
    val library by vm.repository.library.collectAsStateWithLifecycle()
    val data by vm.repository.data.collectAsStateWithLifecycle()
    // The shell needs queue/track changes, not every progress tick. Full/miniplayer collect live position locally.
    val playback by vm.shellPlayback.collectAsStateWithLifecycle(initialValue = PlaybackUi())
    val playerRequest by vm.playerOpenRequests.collectAsStateWithLifecycle()
    val automatic by vm.automaticLyrics.state.collectAsStateWithLifecycle()
    fun lyricsFor(id: String) = resolveLyrics(id, data.lyrics[id], automatic,
        data.automaticLyrics[id]?.forTrack(library.tracks.firstOrNull { it.id == id }))
    val settings by vm.themes.state.collectAsStateWithLifecycle()
    val visible = remember(library.tracks, data.hidden) { visibleTracks(library.tracks, data.hidden) }
    val playable = remember(library.tracks, data.hidden) { playableTracks(library.tracks, data.hidden) }
    val uiStore = rememberUiStore()
    var tab by rememberSaveable { mutableIntStateOf(uiStore.getInt("ui_tab", INITIAL_TAB).coerceIn(0, mainTabs.lastIndex)) }
    LaunchedEffect(tab) { uiStore.edit().putInt("ui_tab", tab).apply() }
    // Where each jump to an artist or album page came from, so that Back returns there.
    var trail by rememberKeptText("ui_trail")
    var route by rememberSaveable { mutableStateOf("") }
    var routeParent by rememberSaveable { mutableStateOf("") }
    val artistIdText = rememberKeptText("ui_artist")
    var artistId by optional(artistIdText)
    var artistLibrary by rememberKeptFlag("ui_artist_library")
    val albumIdText = rememberKeptText("ui_album")
    var albumId by optional(albumIdText)
    val playlistIdText = rememberKeptText("ui_playlist")
    var playlistId by optional(playlistIdText)
    var presentation by rememberSaveable(stateSaver = listSaver<PlayerPresentation, Any>(
        save = { listOf(it.open, it.consumedToken) }, restore = { PlayerPresentation(it[0] as Boolean, it[1] as String) }
    )) { mutableStateOf(PlayerPresentation()) }
    val playerOpen = presentation.open
    SideEffect { playerVisible.value = playerOpen }
    var menuTrack by remember { mutableStateOf<Track?>(null) }
    var playerMenu by remember { mutableStateOf(false) }
    var syncing by remember { mutableStateOf(false) }
    var equalizing by rememberSaveable { mutableStateOf(false) }
    var filRougeSeed by rememberSaveable { mutableStateOf<String?>(null) }
    var artistChoiceTrack by remember { mutableStateOf<Track?>(null) }
    var creditEditor by remember { mutableStateOf<Track?>(null) }
    var infoTrack by remember { mutableStateOf<Track?>(null) }
    var lyricsInfo by remember { mutableStateOf<Track?>(null) }
    var addTracks by remember { mutableStateOf<List<Track>?>(null) }
    var deleteTracks by remember { mutableStateOf<List<Track>?>(null) }
    var editingLyrics by remember { mutableStateOf<Track?>(null) }
    var enrichment by remember { mutableStateOf<EnrichmentRequest?>(null) }
    var createPlaylist by remember { mutableStateOf(false) }
    var pickPlaylist by remember { mutableStateOf<String?>(null) }
    var removeTrack by remember { mutableStateOf<Pair<String, String>?>(null) }
    // One derivation shared with CatalogScreen: recomputing it twice per library change was
    // pure waste on a large library.
    // Preference is read here, at the single point where the catalogue is derived, so
    // changing it in Settings re-sorts every screen at once.
    val context = LocalContext.current
    val splitPrefs = remember { context.getSharedPreferences("gagmusic_catalog", 0) }
    var artistSplit by remember {
        mutableStateOf(runCatching { ArtistSplit.valueOf(splitPrefs.getString("artist_split", ArtistSplit.SMART.name)!!) }
            .getOrDefault(ArtistSplit.SMART))
    }
    val catalogIndex by produceState(CatalogIndex(), playable, data.catalog, artistSplit) {
        value = withContext(Dispatchers.Default) { CatalogIndex.of(playable, data.catalog, artistSplit) }
    }
    val artists = catalogIndex.artists
    val albums = catalogIndex.albums
    // A Stats notification asks for the Stats tab; the Stats tab keeps its own theme.
    val pendingStatsNav by PendingNav.target.collectAsStateWithLifecycle()
    LaunchedEffect(pendingStatsNav) {
        if (pendingStatsNav != null) { tab = mainTabs.lastIndex; route = ""; routeParent = "" }
    }
    // Nova's ambience and signature effects (glitch, curtain, flash...) cover every screen; the latter play on tab change.
    var lastTab by rememberSaveable { mutableIntStateOf(tab) }
    LaunchedEffect(tab) { if (tab != lastTab) { lastTab = tab; ThemeEvents.tabChanged() } }
    // Opening the full player also plays the theme's signature effect, over the player itself.
    LaunchedEffect(playerOpen) { if (playerOpen) ThemeEvents.tabChanged() }
    val statsApp = remember(context) { context.applicationContext as com.novastats.app.NovaStatsApp }
    val statsThemeId by statsApp.settings.themeId.collectAsStateWithLifecycle(initialValue = NovaThemes.DEFAULT.id)
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    LaunchedEffect(vm) { vm.messages.collect { snackbar.showSnackbar(it) } }
    LaunchedEffect(playback.currentId) { presentation = presentation.onPlayback(playback.currentId) }
    LaunchedEffect(playerRequest.token) { presentation = presentation.accept(playerRequest) }
    fun keepStep(target: Int) {
        val here = listOf(target, tab, artistId.orEmpty(), albumId.orEmpty(), playlistId.orEmpty(), artistLibrary).joinToString("\t")
        trail = (trail.lines().filter { it.isNotEmpty() } + here).takeLast(20).joinToString("\n")
    }
    /** Back from a page reached by a jump; false when the current page was not reached that way. */
    fun returnFromJump(): Boolean {
        val steps = trail.lines().filter { it.isNotEmpty() }
        val step = steps.lastOrNull()?.split("\t")?.takeIf { it.size == 6 && it[0] == tab.toString() } ?: return false
        trail = steps.dropLast(1).joinToString("\n")
        // The page being left closes, then the one before comes back exactly as it was.
        if (tab == 2) { artistId = null; artistLibrary = false }
        if (tab == 3) albumId = null
        tab = step[1].toInt()
        artistId = step[2].ifEmpty { null }; albumId = step[3].ifEmpty { null }; playlistId = step[4].ifEmpty { null }
        artistLibrary = step[5].toBoolean()
        return true
    }
    fun openArtist(id: String) { keepStep(2); tab = 2; artistId = artists.firstOrNull { it.id == id || (it.inheritLegacy && it.legacyId == id) }?.id ?: id; artistLibrary = false; route = ""; presentation = presentation.dismiss() }
    fun openAlbum(id: String) { keepStep(3); tab = 3; albumId = id; route = ""; presentation = presentation.dismiss() }
    fun openPlaylist(id: String) { tab = 4; playlistId = id; route = "" }
    fun goBack() {
        when {
            route == "custom" -> route = "themes"
            route.isNotEmpty() -> { route = routeParent; routeParent = "" }
            artistLibrary && tab == 2 -> artistLibrary = false
            artistId != null && tab == 2 -> if (!returnFromJump()) artistId = null
            albumId != null && tab == 3 -> if (!returnFromJump()) albumId = null
            playlistId != null && tab == 4 -> playlistId = null
            tab != INITIAL_TAB -> tab = INITIAL_TAB
        }
    }
    BackHandler(route.isNotEmpty() || tab != INITIAL_TAB || artistId != null || albumId != null || playlistId != null) { goBack() }
    val actions = TrackActions(menu = { menuTrack = it }, info = { infoTrack = it }, add = { addTracks = it }, delete = { deleteTracks = it })
    // The mini player can be dropped out of the way by a downward drag. It comes back with the
    // next track or from the full player; keeping it hidden across a restart would be a state
    // the user cannot see and would have to hunt for.
    var miniHidden by rememberSaveable { mutableStateOf(false) }
    var miniQueue by remember { mutableStateOf(false) }
    val current = playable.firstOrNull { it.id == playback.currentId }
    // Terrain d'Entente: the session drives this phone's player when one of its titles is on.
    val ententeVm: com.gagmusic.app.EntenteViewModel = viewModel()
    var ententeShown by rememberSaveable { mutableStateOf(false) }
    // An invitation link opens the Listening Party tab.
    val invite by com.gagmusic.app.data.PartyInvite.code.collectAsStateWithLifecycle()
    LaunchedEffect(invite) {
        if (invite != null) { tab = 5; route = ""; routeParent = ""; ententeShown = false; presentation = presentation.dismiss() }
    }
    ententeVm.player = remember(vm) {
        com.gagmusic.app.EntentePlayer(
            tracks = vm::ententeTracks,
            titles = vm::ententeTitles,
            playback = { vm.playback.value },
            play = { vm.play(listOf(it), it) },
            pause = { if (vm.playback.value.playing) vm.toggle() },
            resume = { if (!vm.playback.value.playing) vm.toggle() },
        )
    }
    // Listening Party: while hosting, tell the guests what is playing and where the player is.
    val partyState by partyVm.state.collectAsStateWithLifecycle()
    val hosting = partyState.session?.role == PartyRole.HOST
    val partyLyrics = if (current != null && (hosting || tab == 5)) lyricsFor(current.id) else SavedLyrics()
    // The party follows the player from its view model, so it goes on when the screen is locked.
    LaunchedEffect(partyVm, vm) {
        partyVm.followHost(hostSongs(vm)) { vm.playback.value.let { PlaybackInfo(it.playing, it.position, it.duration) } }
    }
    // A live Listening Party takes the whole screen, like the full player.
    val partyFull = tab == 5 && route.isEmpty() && !ententeShown && !playerOpen && partyState.session != null && partyState.live
    val partyScreen: @Composable (Modifier) -> Unit = { modifier ->
        PartyScreen(partyVm, HostPlayer(
            playback, current, partyLyrics, vm::toggle, vm::previous, vm::forward, vm::seek,
            automatic = automatic, onRepeat = vm::cycleRepeat, onRepeatTimes = vm::setRepeatTimes,
            queueSheet = { sheetSnackbar, sheetScope, close -> com.gagmusic.app.ui.screens.PlayerQueueSheet(vm, playback, playable, sheetSnackbar, sheetScope, close) },
        ), modifier, onMinimize = { tab = 1 })
    }
    // The Stats home shows exactly what the mini player shows.
    val loaded = playable.firstOrNull { it.id == playback.currentId }
    LaunchedEffect(loaded, playback.playing, playback.position, playback.duration) {
        com.novastats.app.NovaHost.nowPlaying.value = loaded?.let {
            com.novastats.app.NovaHost.NowPlaying(it.title, it.artist, it.album, it.artwork, playback.playing, playback.position, playback.duration)
        }
    }
    val insights by (LocalContext.current.applicationContext as com.gagmusic.app.GagApplication).insights.collectAsStateWithLifecycle()
    GagTheme(settings.universe, settings.effects) {
        var tubeSearch by rememberSaveable { mutableStateOf(false) }
        val badges by androidx.compose.runtime.produceState(emptyMap<String, Boolean>(), library.tracks, data.lyrics, data.automaticLyrics) {
            value = withContext(Dispatchers.Default) { com.gagmusic.app.ui.components.lyricBadges(library.tracks, data) }
        }
        androidx.compose.runtime.CompositionLocalProvider(com.gagmusic.app.ui.components.LocalStatsInsights provides insights,
            com.gagmusic.app.ui.components.LocalLyricBadges provides badges) {
        Box(Modifier.fillMaxSize().testTag("app_window")) {
            UniverseBackdrop(novaAmbience = true)
            Scaffold(modifier = if (partyFull || (playerOpen && current != null)) Modifier.clearAndSetSemantics {} else Modifier,
                containerColor = Color.Transparent, snackbarHost = { SnackbarHost(snackbar) }, topBar = {
                // On the Stats tab its own header (GagStats) is the only one.
                if (!(tab == mainTabs.lastIndex && route.isEmpty())) com.novastats.app.ui.navigation.BrandBar(title = if (tab == 6 && route.isEmpty()) "GAGTUBE" else "GAGMUSIC") {
                    // On GagTube its own header: only the search.
                    if (tab == 6 && route.isEmpty()) {
                        IconButton({ tubeSearch = !tubeSearch }) { GagIcon(Icons.Outlined.Search, "Rechercher un clip", tint = LocalUniverse.current.accent) }
                    } else {
                        IconButton({ routeParent = ""; route = "themes" }) { GagIcon(Icons.Outlined.Palette, "Choisir le thème", tint = LocalUniverse.current.accent) }
                        IconButton({ routeParent = ""; route = "settings" }) { GagIcon(Icons.Outlined.Settings, "Réglages", tint = LocalUniverse.current.accent) }
                    }
                }
            }, bottomBar = {
                Column(Modifier.background(Nova.theme.surface).navigationBarsPadding()) {
                    val current = playable.firstOrNull { it.id == playback.currentId }
                    // While a clip is open, its mini player takes the place of the music one.
                    if (com.gagmusic.app.clips.ClipSession.current != null) com.gagmusic.app.clips.ClipMiniPlayer()
                    else if (current != null && !playerOpen) MiniPlayer(
                        track = current, vm = vm,
                        onOpen = { presentation = presentation.openManually() },
                        onQueue = { miniQueue = true },
                        collapsed = miniHidden,
                        onCollapsedChange = { miniHidden = it },
                    )
                    HorizontalDivider(color = LocalUniverse.current.primary.copy(alpha = .2f))
                    LazyRow(Modifier.fillMaxWidth().testTag("navigation"), contentPadding = PaddingValues(horizontal = 8.dp), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                        itemsIndexed(mainTabs) { index, item ->
                            Column(Modifier.widthIn(min = 76.dp).selectable(selected = tab == index && route.isEmpty(), role = Role.Tab, onClick = {
                                // Another tab comes back as it was left; tapping the active one returns to its list.
                                if (tab == index && route.isEmpty()) { artistId = null; artistLibrary = false; albumId = null; playlistId = null; trail = "" }
                                tab = index; route = ""; routeParent = ""
                            }).testTag("tab_$index").background(if (tab == index && route.isEmpty()) Nova.theme.primary.copy(alpha = .14f) else Color.Transparent, Nova.chipShape).padding(horizontal = 10.dp, vertical = 10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                                // The name under the icon already describes the tab, so the icon carries no description of its own.
                                ThemedTabIcon(item.icon, "", selected = tab == index && route.isEmpty(), glyph = when (index) {
                                    0 -> NovaTabGlyph.HOME
                                    mainTabs.lastIndex -> NovaTabGlyph.STATS
                                    else -> null
                                })
                                Text(item.name, maxLines = 1, style = MaterialTheme.typography.labelSmall, color = if (tab == index && route.isEmpty()) Nova.theme.primary else Nova.theme.textSecondary)
                                if (tab == index && route.isEmpty() && Nova.isPride) Box(
                                    Modifier.padding(top = 2.dp).width(42.dp).height(2.dp).clip(androidx.compose.foundation.shape.RoundedCornerShape(50))
                                        .background(Brush.horizontalGradient(com.novastats.app.ui.theme.NovaColors.PrideCycle))
                                )
                            }
                        }
                    }
                }
            }) { padding ->
                // Stats draws its own header behind the status bar. The padding is consumed, so nothing inside adds it again.
                val ownHeader = tab == mainTabs.lastIndex && route.isEmpty()
                val contentPadding = if (ownHeader) PaddingValues(bottom = padding.calculateBottomPadding()) else padding
                Box(Modifier.fillMaxSize().padding(contentPadding).consumeWindowInsets(contentPadding)) {
                    ThemeFxHost(Modifier.fillMaxSize(), active = settings.effects) {
                    when (route) {
                        "themes" -> AppearanceScreen(settings, vm.themes, ::goBack) { route = "custom" }
                        "custom" -> CustomThemeScreen(settings, vm.themes, ::goBack)
                        "settings" -> SettingsScreen(data, vm, ::goBack,
                            onAppearance = { routeParent = "settings"; route = "themes" }, onHidden = { routeParent = "settings"; route = "hidden" },
                            onHistory = { routeParent = "settings"; route = "history" }, onSystem = onSystemSettings, onNotifications = onRequestNotifications,
                            onApi = { routeParent = "settings"; route = "api" },
                            onAmbient = { routeParent = "settings"; route = "ambient" },
                            onDiagnostic = { routeParent = "settings"; route = "diagnostic" },
                            onFilRouge = { routeParent = "settings"; route = "filrouge" },
                            artistSplit = artistSplit,
                            onArtistSplit = { choice ->
                                artistSplit = choice
                                splitPrefs.edit().putString("artist_split", choice.name).apply()
                            })
                        "filrouge" -> com.gagmusic.app.ui.screens.FilRougeScreen(playable, vm, filRougeSeed, { filRougeSeed = null }, onRequestNotifications, ::goBack)
                        "api" -> ApiSettingsScreen(vm, ::goBack)
                        "ambient" -> com.gagmusic.app.ui.screens.AmbientSettingsScreen(
                            vm.ambient, ::goBack,
                            onPreview = { com.gagmusic.app.ambient.AmbientActivity.open(context) },
                            tileAvailable = true,
                        )
                        "diagnostic" -> ArtistDiagnosticScreen(catalogIndex.artists, ::goBack)
                        "hidden" -> HiddenScreen(library.tracks, data, vm, ::goBack)
                        "history" -> HistoryScreen(playable, data, ::goBack) { vm.play(playable, it) }
                        "favorites" -> TrackListScreen("Favoris", playable.filter { it.id in data.favorites }, data, playback, vm, actions, ::goBack, screenKey = ListScreenKeys.FAVORITES)
                        else -> {
                            val t = settings.universe
                            // Each tab keeps its own saved state (scroll position, search text,
                            // sort order). Without this holder, AnimatedContent destroys the
                            // leaving screen and every list restarts at the top, which is what
                            // made the app feel like it "rebuilt everything" on return.
                            val tabStates = rememberSaveableStateHolder()
                            AnimatedContent(targetState = tab, label = "Onglet", transitionSpec = {
                                if (!settings.effects) EnterTransition.None togetherWith ExitTransition.None
                                else when (t.effect) {
                                    "villain", "venom" -> slideInHorizontally(tween(t.transitionMs ?: 150)) { 12 } togetherWith slideOutHorizontally(tween(t.transitionMs ?: 150)) { -12 }
                                    "survivor" -> slideInVertically(if (t.id == "custom" && t.transitionMs != null) tween(t.transitionMs) else spring(dampingRatio = .9f)) { it / 4 } togetherWith ExitTransition.None
                                    "y2k", "queen" -> (scaleIn(spring(dampingRatio = .65f), initialScale = .95f) + fadeIn(tween(t.transitionMs ?: 320))) togetherWith fadeOut(tween(120))
                                    "velvet" -> slideInHorizontally(if (t.transitionMs != null) tween(t.transitionMs) else spring()) { it / 3 } togetherWith fadeOut(if (t.transitionMs != null) tween(t.transitionMs / 2) else spring())
                                    "chaos" -> slideInHorizontally(if (t.id == "custom" && t.transitionMs != null) tween(t.transitionMs) else tween((100..400).random())) { 14 } togetherWith ExitTransition.None
                                    else -> fadeIn(if (t.transitionMs != null) tween(t.transitionMs) else spring()) togetherWith fadeOut(if (t.transitionMs != null) tween(t.transitionMs) else spring())
                                }
                            }) { activeTab ->
                                tabStates.SaveableStateProvider(key = "tab:$activeTab") {
                                if (!library.permission && activeTab < 5) {
                                    EmptyState("Votre musique vous attend", "Autorisez l’accès aux fichiers audio pour retrouver votre bibliothèque locale. Le scan reste local ; les recherches en ligne sont facultatives et séparées. Les fichiers de moins d’une minute sont exclus sans être supprimés.", Icons.Outlined.Headphones, Modifier.fillMaxSize(), action = {
                                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                            Button(onRequestAudio, Modifier.testTag("grant_audio")) { Text("Autoriser ma musique") }
                                            TextButton(onSystemSettings) { Text("Ouvrir les paramètres Android") }
                                            Text("GagMusic ${com.gagmusic.app.BuildConfig.VERSION_NAME} · votre lecteur local", style = MaterialTheme.typography.bodySmall)
                                        }
                                    })
                                } else if (library.loading && library.tracks.isEmpty() && activeTab < 5) {
                                    Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) { CircularProgressIndicator(); Spacer(Modifier.height(18.dp)); Text("Lecture de votre bibliothèque…") }
                                } else if (library.error != null && activeTab < 5) {
                                    EmptyState("Bibliothèque indisponible", library.error!!, Icons.Outlined.ErrorOutline, Modifier.fillMaxSize(), action = { Button({ vm.repository.refresh() }) { Text("Réessayer") } })
                                } else when (activeTab) {
                                    0 -> HomeScreen(playable, data, vm, onStats = { tab = mainTabs.lastIndex }, onLibrary = { tab = 1 }, onFavorites = { routeParent = ""; route = "favorites" }, onHistory = { routeParent = ""; route = "history" }, onPlaylist = ::openPlaylist, onTrackMenu = { menuTrack = it })
                                    1 -> TrackListScreen("Bibliothèque", visible, data, playback, vm, actions)
                                    2 -> {
                                        val artist = artists.find { it.id == artistId }
                                        if (artist != null && artistLibrary) TrackListScreen(artist.name, artist.tracks, data, playback, vm, actions, onBack = { artistLibrary = false }, screenKey = ListScreenKeys.artist(artist.id))
                                        else if (artist != null) ArtistDetail(artist, data, playback, vm, actions, onBack = { if (!returnFromJump()) artistId = null }, onAlbum = ::openAlbum, artistNames = artists.map { it.name }, onLibrary = { artistLibrary = true }, onPortrait = { onChooseImage("artist", artist.id) }, onBiography = { enrichment = EnrichmentRequest(EnrichmentMode.BIOGRAPHY, artistId = artist.id, name = artist.name) }, onPhotos = { enrichment = EnrichmentRequest(EnrichmentMode.PHOTOS, artistId = artist.id, name = artist.name) }, allAlbums = albums)
                                        else CatalogScreen(true, playable, data, vm, ::openArtist, ::openAlbum, { addTracks = it }, catalogIndex)
                                    }
                                    3 -> {
                                        val album = albums.find { it.id == albumId }
                                        if (album != null) AlbumDetail(album, data, playback, vm, actions, { if (!returnFromJump()) albumId = null }, ::openArtist, onCovers = { enrichment = EnrichmentRequest(EnrichmentMode.COVERS, album.representative.tracks.first(), name = album.name, albumKey = album.representative.tracks.first().albumKey) })
                                        else CatalogScreen(false, playable, data, vm, ::openArtist, ::openAlbum, { addTracks = it }, catalogIndex)
                                    }
                                    4 -> {
                                        val playlist = data.playlists.find { it.id == playlistId }
                                        if (playlist?.smart?.recipe == com.gagmusic.app.data.SmartRecipe.ATLAS_NOVA) com.gagmusic.app.ui.screens.AtlasScreen(playable, data, vm, playlist.id) { playlistId = null }
                                        else if (playlist != null) PlaylistDetail(playlist, playable, data, playback, vm, actions, { playlistId = null }, { pickPlaylist = playlist.id }, { onChooseImage("playlist", playlist.id) }) {
                                            vm.deletePlaylist(playlist) {
                                                playlistId = null
                                                scope.launch { if (snackbar.showSnackbar("Playlist supprimée · fichiers conservés", "Annuler", duration = SnackbarDuration.Long) == SnackbarResult.ActionPerformed) vm.savePlaylist(playlist) }
                                            }
                                        } else PlaylistIndex(playable, data, vm, ::openPlaylist) { createPlaylist = true }
                                    }
                                    5 -> androidx.compose.foundation.layout.Column(Modifier.fillMaxSize()) {
                                        androidx.compose.foundation.layout.Row(
                                            Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 10.dp),
                                            horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(10.dp),
                                        ) {
                                            listOf(false to "Listening Party", true to "Terrain d’Entente").forEach { (entente, label) ->
                                                val style = Modifier.weight(1f).height(52.dp)
                                                val text: @androidx.compose.runtime.Composable () -> Unit = {
                                                    androidx.compose.material3.Text(label, maxLines = 1, style = androidx.compose.material3.MaterialTheme.typography.titleSmall)
                                                }
                                                if (ententeShown == entente) androidx.compose.material3.Button({}, style, contentPadding = androidx.compose.foundation.layout.PaddingValues(4.dp)) { text() }
                                                else androidx.compose.material3.OutlinedButton({ ententeShown = entente }, style, contentPadding = androidx.compose.foundation.layout.PaddingValues(4.dp)) { text() }
                                            }
                                        }
                                        if (ententeShown) com.gagmusic.app.ui.screens.EntenteScreen(ententeVm, Modifier.weight(1f))
                                        else if (!partyFull) partyScreen(Modifier.weight(1f))
                                    }
                                    7 -> NovaStatsTheme(theme = if (settings.selected == "custom") com.gagmusic.app.ui.theme.ThemeLink.novaTheme(settings.universe) else NovaThemes.byId(statsThemeId)) { NovaApp() }
                                    else -> com.gagmusic.app.ui.screens.GagTubeScreen(library.tracks, tubeSearch, playback.playing,
                                        portrait = { name -> vm.artistNoteFor(com.gagmusic.app.data.ArtistCredit(name).id).portrait },
                                        biography = { name -> vm.artistNoteFor(com.gagmusic.app.data.ArtistCredit(name).id).biography },
                                        onToggleMusic = { vm.toggle() },
                                        onAudio = { id -> library.tracks.firstOrNull { it.id == id }?.let { vm.play(listOf(it), it) } },
                                        onBeforePlay = { if (playback.playing) vm.toggle() })
                                }
                                }
                            }
                        }
                    }
                    }
                }
            }
            if (partyFull) ThemeFxHost(Modifier.fillMaxSize(), active = settings.effects) { partyScreen(Modifier.fillMaxSize()) }
            // Same activity window and real measured viewport as the application. A second
            // edge-to-edge Dialog can report a different height/inset set on some devices.
            if (playerOpen && current != null) ThemeFxHost(Modifier.fillMaxSize(), active = settings.effects && !com.gagmusic.app.ui.components.angelImmersive) { FullPlayer(current, data, playable, vm, lyricsFor(current.id), automatic,
                onDismiss = { presentation = presentation.dismiss() }, onMenu = { playerMenu = true },
                onTranslateLyrics = { enrichment = EnrichmentRequest(EnrichmentMode.TRANSLATE, current) }, onAdd = { addTracks = listOf(current) },
                onEditLyrics = { editingLyrics = current }, onLyricsInfo = { lyricsInfo = current },
                blocked = playerMenu || equalizing || syncing || menuTrack != null || addTracks != null || editingLyrics != null || infoTrack != null || lyricsInfo != null || deleteTracks != null || enrichment != null) }
            // Music started again while the clip was stopped: the clip gives way.
            LaunchedEffect(playback.playing) { if (playback.playing && !com.gagmusic.app.clips.ClipSession.playing) com.gagmusic.app.clips.ClipSession.close() }
            if (com.gagmusic.app.clips.ClipSession.inPictureInPicture) com.gagmusic.app.clips.ClipSurface(com.gagmusic.app.clips.ClipSession.player, Modifier.fillMaxSize())
            else if (com.gagmusic.app.clips.ClipSession.expanded) com.gagmusic.app.clips.ClipPage(
                portrait = { name -> insights?.photo(name) ?: vm.artistNoteFor(com.gagmusic.app.data.ArtistCredit(name).id).portrait },
                onAudio = { id -> library.tracks.firstOrNull { it.id == id }?.let { vm.play(listOf(it), it) } })
            // Drawn in the app's own window, above the player, so its bottom buttons stay on screen.
            if (syncing && current != null) com.gagmusic.app.ui.screens.SyncScreen(current, lyricsFor(current.id), automatic, vm) { syncing = false }
            editingLyrics?.let { track -> LyricsEditor(track, lyricsFor(track.id), vm, onDismiss = { editingLyrics = null }, onSearch = { editingLyrics = null; enrichment = EnrichmentRequest(EnrichmentMode.LYRICS, track) }, onTranslate = { editingLyrics = null; enrichment = EnrichmentRequest(EnrichmentMode.TRANSLATE, track) }, onSync = { editingLyrics = null; syncing = true }) }
            if (equalizing) com.gagmusic.app.ui.screens.EqualizerScreen { equalizing = false }
            // The host ended the session: a black screen says so to the guest, wherever they are in the app.
            if (partyState.message == com.gagmusic.app.data.PartyMessage.ENDED) com.gagmusic.app.ui.screens.PartyEndedScreen(partyState.summary) { partyVm.dismissMessage() }
        }
        // The queue, from the mini player: the same sheet the full player opens, so there is one
        // list of gestures to learn. A long press on the cover is the smallest possible door.
        if (miniQueue) ModalBottomSheet(onDismissRequest = { miniQueue = false }, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
            val all = playable.associateBy { it.id }
            val undoHost = remember { SnackbarHostState() }
            val undoScope = androidx.compose.runtime.rememberCoroutineScope()
            Box {
            QueueSheet(
                queue = playback.queue, currentIndex = playback.index, byId = all,
                positionMs = playback.position, repeatProgress = playback.repeatProgress,
                onJump = { vm.jumpTo(it) }, onMove = { from, to -> vm.moveInQueue(from, to) },
                onPlayNext = { index -> playback.queue.getOrNull(index)?.let { id -> all[id]?.let { vm.next(listOf(it)) } } },
                onRemove = { index ->
                    vm.removeFromQueue(index)?.let { (item, at) ->
                        undoScope.launch {
                            val result = undoHost.showSnackbar("Titre retiré de la file", "Annuler", duration = androidx.compose.material3.SnackbarDuration.Long)
                            if (result == androidx.compose.material3.SnackbarResult.ActionPerformed) vm.restoreToQueue(item, at)
                        }
                    }
                }, onCleanDuplicates = { vm.removeQueueDuplicates() },
                onDismiss = { miniQueue = false },
            )
            SnackbarHost(undoHost, Modifier.align(Alignment.BottomCenter))
            }
        }
        menuTrack?.let { track -> TrackMenu(track, tab == 4 && playlistId != null, vm, { menuTrack = null }, { infoTrack = track }, { addTracks = listOf(track) }, { val matches = artists.filter { group -> group.tracks.any { it.id == track.id } }; if (matches.size == 1) openArtist(matches.single().id) else artistChoiceTrack = track }, { openAlbum(albums.firstOrNull { it.containsTrack(track.id) }?.id ?: track.albumKey) }, { deleteTracks = listOf(track) }, { playlistId?.let { removeTrack = it to track.id } }, onOnlineLyrics = { enrichment = EnrichmentRequest(EnrichmentMode.LYRICS, track) }, onFilRouge = { filRougeSeed = track.id; routeParent = ""; route = "filrouge"; presentation = presentation.dismiss() }, onCatalog = { enrichment = EnrichmentRequest(EnrichmentMode.CATALOG, track) }, onCover = { enrichment = EnrichmentRequest(EnrichmentMode.COVERS, track) },
            hasLyrics = lyricsFor(track.id).original.isNotBlank(), onTranslateLyrics = { enrichment = EnrichmentRequest(EnrichmentMode.TRANSLATE, track) },
            onEditLyrics = { editingLyrics = track }, onLyricsInfo = { lyricsInfo = track }, onCorrectArtists = { creditEditor = track },
            removable = data.playlists.find { it.id == playlistId }?.isSmart != true) }
        artistChoiceTrack?.let { track -> com.gagmusic.app.ui.screens.ArtistsSheet(track,
            artists.filter { group -> group.tracks.any { it.id == track.id } }.map { it.id to it.name },
            onOpen = { artistChoiceTrack = null; openArtist(it) }, onCorrect = { artistChoiceTrack = null; creditEditor = track },
            onDismiss = { artistChoiceTrack = null }) }
        creditEditor?.let { track -> ArtistCreditsDialog(track, data.catalog, vm) { creditEditor = null } }
        infoTrack?.let { TrackInfoDialog(it, lyricsFor(it.id).originalSource, { lyricsInfo = it; infoTrack = null }, hasLyrics = lyricsFor(it.id).original.isNotBlank()) { infoTrack = null } }
        val now = current
        if (playerMenu && now != null) {
            val groups = artists.filter { group -> group.tracks.any { it.id == now.id } }
            val words = lyricsFor(now.id)
            com.gagmusic.app.ui.screens.PlayerSheet(
                now, groups.map { it.name }, now.id in data.favorites, words.original.isNotBlank(),
                com.gagmusic.app.data.LyricTiming.decode(words.original, words.originalTiming).isNotEmpty(),
                onEqualizer = { equalizing = true },
                onDismiss = { playerMenu = false }, onFavorite = { vm.favorite(now) }, onPlaylist = { addTracks = listOf(now) },
                onArtist = { if (groups.size == 1) openArtist(groups.single().id) else artistChoiceTrack = now },
                onAlbum = { openAlbum(albums.firstOrNull { it.containsTrack(now.id) }?.id ?: now.albumKey) },
                onTranslate = { enrichment = EnrichmentRequest(EnrichmentMode.TRANSLATE, now) },
                onSearch = { enrichment = EnrichmentRequest(EnrichmentMode.LYRICS, now) }, onSync = { syncing = true },
                onEdit = { title, artist -> playerMenu = false; vm.rename(now, title, artist) },
                onInfo = { infoTrack = now }, onMore = { menuTrack = now },
            )
        }
        lyricsInfo?.let { LyricsDetailsDialog(it, lyricsFor(it.id), automatic) { lyricsInfo = null } }
        addTracks?.let { AddToPlaylistDialog(it, data.playlists, vm) { addTracks = null } }
        enrichment?.let { request -> EnrichmentDialog(request, vm, onPaste = { enrichment = null; editingLyrics = it }, onDismiss = { enrichment = null }, onKeys = { enrichment = null; presentation = presentation.dismiss(); routeParent = "settings"; route = "api" }) }
        if (createPlaylist) CreatePlaylistDialog(vm, { createPlaylist = false }) { playlist, pick -> openPlaylist(playlist.id); if (pick) pickPlaylist = playlist.id }
        data.playlists.find { it.id == pickPlaylist }?.let { playlist -> TrackPickerDialog(playable, playlist, vm) { pickPlaylist = null } }
        removeTrack?.let { (listId, trackId) -> AlertDialog(onDismissRequest = { removeTrack = null }, title = { Text("Retirer de cette playlist ?") }, text = { Text("Le fichier reste sur le téléphone, dans vos autres playlists et dans la file déjà lancée.") }, confirmButton = { TextButton({ data.playlists.find { it.id == listId }?.let { vm.savePlaylist(it.copy(trackIds = it.trackIds.filterNot { id -> id == trackId })) }; removeTrack = null }) { Text("Retirer") } }, dismissButton = { TextButton({ removeTrack = null }) { Text("Annuler") } }) }
        deleteTracks?.let { list ->
            // The confirmation says what is destroyed and how much: "3 fichiers" tells
            // nothing about whether it is 8 MB of singles or 400 MB of a discography.
            val bytes = list.sumOf { it.size }
            AlertDialog(onDismissRequest = { deleteTracks = null }, title = { Text("Effacer du téléphone ?") }, text = {
                Text(
                    "Cette action supprime réellement ${list.size} fichier(s) audio (${fileSizeLabel(bytes)}), " +
                        "pas seulement leurs entrées dans GagMusic. Android peut demander une confirmation supplémentaire. " +
                        "Aucune annulation n’est possible après coup : si vous voulez seulement les retirer de l’application, " +
                        "choisissez « Cacher » à la place.\n\n${list.take(4).joinToString("\n") { it.title }}",
                )
            }, confirmButton = { TextButton({ onDeleteFiles(list); deleteTracks = null }) { Text("Effacer les fichiers") } }, dismissButton = { TextButton({ deleteTracks = null }) { Text("Annuler") } })
        }
    }
    }
    }
