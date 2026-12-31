package com.gagmusic.app.ui.screens

import android.Manifest
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.os.Build
import android.os.SystemClock
import android.util.Size
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import android.os.PowerManager
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import com.gagmusic.app.clips.*
import com.gagmusic.app.ui.components.Artwork
import kotlinx.coroutines.delay
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.gagmusic.app.data.*
import com.novastats.app.HostStats
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.gagmusic.app.ui.components.EmptyState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val videoPermission: String
    get() = if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_VIDEO else Manifest.permission.READ_EXTERNAL_STORAGE

private fun canReadVideos(context: Context): Boolean {
    fun granted(permission: String) = ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED
    // Android 14 also lets the user share only some videos.
    return granted(videoPermission) || (Build.VERSION.SDK_INT >= 34 && granted(Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED))
}

/** Android 14 can share only the videos the user picked, possibly none. */
private fun isPartial(context: Context): Boolean =
    Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(context, videoPermission) != PackageManager.PERMISSION_GRANTED

private const val RECENT_COUNT = 30

private enum class TubeTab(val label: String) { HOME("Accueil"), CLIPS("Clips"), ARTISTS("Artistes"), VIDEO("Vidéo"), SETTINGS("Paramètres") }
private enum class ClipSort(val label: String) { DATE("Date"), TITLE("Titre"), ARTIST("Artiste"), VIEWS("Vues") }
private enum class Inbox(val label: String) { TO_FIX("À corriger"), TO_CHECK("À vérifier"), IGNORED("Ignorées") }

/** A clip ready to be shown. */
internal data class Clip(val video: Video, val info: ClipInfo, val views: Int, val favorite: Boolean) {
    val type = clipType(info.version)
}

/** GagTube: the music videos already on the phone, with its own tabs. Only clips reach Accueil and Clips. */
@OptIn(ExperimentalFoundationApi::class, ExperimentalMaterial3Api::class)
@Composable
fun GagTubeScreen(
    tracks: List<Track>,
    searching: Boolean,
    musicPlaying: Boolean,
    portrait: (String) -> String?,
    biography: (String) -> String,
    onToggleMusic: () -> Unit,
    onAudio: (String) -> Unit,
    onBeforePlay: () -> Unit,
) {
    val context = LocalContext.current
    val store = remember { ClipStore(context.applicationContext) }
    val names = remember { ClipNames(context.applicationContext) }
    val scope = rememberCoroutineScope()
    var allowed by remember { mutableStateOf(canReadVideos(context)) }
    // Grows to read the videos again, after a permission answer or a deletion.
    var reload by remember { mutableIntStateOf(0) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        allowed = canReadVideos(context)
        reload++
    }
    var videos by remember { mutableStateOf<List<Video>?>(null) }
    var partial by remember { mutableStateOf(isPartial(context)) }
    var failure by remember { mutableStateOf<String?>(null) }
    var choices by remember { mutableStateOf(store.choices()) }
    var favorites by remember { mutableStateOf(store.favorites()) }
    var corrected by remember { mutableIntStateOf(0) }
    var editing by remember { mutableStateOf<Video?>(null) }
    var tab by rememberSaveable { mutableStateOf(TubeTab.HOME) }
    var playlists by remember { mutableStateOf(store.playlists()) }
    var listing by remember { mutableStateOf<List<Long>?>(null) }
    var openedArtist by rememberSaveable { mutableStateOf<String?>(null) }
    var openedFolder by rememberSaveable { mutableStateOf<String?>(null) }
    val settings = remember { context.getSharedPreferences("gagtube_player", Context.MODE_PRIVATE) }
    var preview by remember { mutableStateOf(settings.getBoolean("preview", true)) }
    var refreshes by remember { mutableIntStateOf(0) }
    var refreshing by remember { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    var artistQuery by rememberSaveable { mutableStateOf("") }

    // Also runs on coming back from Android's settings or after adding a video.
    LifecycleResumeEffect(reload) {
        allowed = canReadVideos(context)
        // Checked again on every return, e.g. from Android's settings.
        partial = isPartial(context)
        val job = if (allowed) scope.launch {
            withContext(Dispatchers.IO) { runCatching { store.videos() } }
                .onSuccess { videos = it; failure = null }
                .onFailure { videos = emptyList(); failure = it.message ?: it.javaClass.simpleName }
        } else null
        onPauseOrDispose { job?.cancel() }
    }

    val wantedPermissions = if (Build.VERSION.SDK_INT >= 34) arrayOf(videoPermission, Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED) else arrayOf(videoPermission)
    // Android's settings show "allowed" for the whole "Photos and videos" group even when only the photos
    // were granted (Stats asks for them), so the videos are asked for here; settings are the fallback.
    var asked by rememberSaveable { mutableStateOf(false) }
    if (!allowed) {
        EmptyState("GagTube", "Autorisez l’accès aux vidéos pour retrouver vos clips. Tout reste sur le téléphone.", Icons.Outlined.OndemandVideo, Modifier.fillMaxSize(), action = {
            Button(onClick = { ask.launch(wantedPermissions) }) { Text("Autoriser") }
        })
        return
    }

    // "Vues" are the listens Stats counts for the same title and first artist.
    val listening by remember { HostStats.observe(context.applicationContext) }.collectAsStateWithLifecycle(initialValue = null)
    val known = remember(tracks) { ClipRules.knownNames(tracks.map { it.artist }, tracks.map { it.title }) }
    val sorted by produceState<Map<ClipKind, List<Video>>?>(null, videos, known, choices) {
        val list = videos ?: return@produceState
        value = withContext(Dispatchers.Default) { list.groupBy { ClipRules.classify(it, known, choices[it.id]) } }
    }
    // Names are read behind the list, which shows at once. A library update does not start this over.
    val library by rememberUpdatedState(tracks)
    var infos by remember { mutableStateOf<Map<Long, ClipInfo>>(emptyMap()) }
    var reading by remember { mutableStateOf(false) }
    var readSeconds by remember { mutableStateOf<Long?>(null) }
    LaunchedEffect(sorted, corrected, ClipSession.revision, tracks.isEmpty()) {
        val groups = sorted ?: return@LaunchedEffect
        // Ignored videos need no name.
        val list = groups[ClipKind.CLIP].orEmpty() + groups[ClipKind.TO_CHECK].orEmpty()
        reading = true
        val started = SystemClock.elapsedRealtime()
        infos = withContext(Dispatchers.Default) { names.read(list, library) { ensureActive() } }
        readSeconds = (SystemClock.elapsedRealtime() - started) / 1000
        reading = false
    }
    val views = remember(listening) {
        listening?.listens.orEmpty().groupingBy { ClipRules.normalize(it.title) to ClipRules.normalize(it.artists.firstOrNull().orEmpty()) }.eachCount()
    }
    val read = infos
    val kinds = sorted
    if (videos == null || kinds == null) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        return
    }
    fun clip(video: Video): Clip {
        val info = read[video.id] ?: ClipInfo("", ClipRules.displayName(video.name), review = true)
        val key = ClipRules.normalize(info.statsTitle) to ClipRules.normalize(info.artist.substringBefore(','))
        return Clip(video, info, views[key] ?: 0, video.id in favorites)
    }
    LaunchedEffect(ClipSession.artistRequest) {
        ClipSession.artistRequest?.let { artistQuery = it; tab = TubeTab.CLIPS }
        ClipSession.artistRequest = null
    }
    // Favourites and playlists may have changed on the watching page.
    LaunchedEffect(ClipSession.expanded) { favorites = store.favorites(); playlists = store.playlists() }
    val wanted = ClipRules.normalize(if (searching) query else artistQuery)
    fun matches(clip: Clip) = wanted.isEmpty() || wanted in ClipRules.normalize("${clip.video.name} ${clip.info.artist} ${clip.info.title}")
    val clips = kinds[ClipKind.CLIP].orEmpty().map(::clip).filter(::matches)

    fun songs() = tracks.associateBy { ClipRules.normalize(it.artist) to ClipRules.normalize(it.title) }
    fun item(entry: Clip, songs: Map<Pair<String, String>, Track>): ClipItem {
        val info = entry.info
        val song = songs[ClipRules.normalize(info.artist) to ClipRules.normalize(info.statsTitle)]
        return ClipItem(entry.video.id, info.shownTitle, info.artist,
            // A clip still "to correct" is not counted.
            statsArtist = if (info.review) "" else info.artist, statsTitle = if (info.review) "" else info.statsTitle,
            trackId = song?.id, songDurationMs = song?.durationMs ?: 0L)
    }
    fun play(queue: List<Clip>, start: Clip) {
        onBeforePlay()
        val index = queue.indexOfFirst { it.video.id == start.video.id }.coerceAtLeast(0)
        val songs = songs()
        ClipSession.start(context, queue.map { item(it, songs) }, index)
    }
    fun playNext(queue: List<Clip>) {
        if (queue.isEmpty()) return
        if (ClipSession.current == null) return play(queue, queue.first())
        val songs = songs()
        ClipSession.playNext(queue.map { item(it, songs) })
    }
    // A manual merge is a correction of each clip's artists; the files are not touched.
    fun merge(queue: List<Clip>, from: String, to: String) {
        queue.forEach { entry ->
            val credits = entry.info.artist.split(',').map(String::trim)
                .map { if (ClipRules.normalize(it) == ClipRules.normalize(from)) to else it }
                .distinctBy(ClipRules::normalize)
            names.correct(entry.video.id, ClipInfo(credits.joinToString(", "), entry.info.title, entry.info.version))
        }
        corrected++
    }
    fun choose(ids: Collection<Long>, isClip: Boolean) {
        ids.forEach { store.choose(it, isClip) }
        choices = store.choices()
    }
    fun favorite(ids: Collection<Long>, value: Boolean) {
        store.setFavorite(ids, value)
        favorites = store.favorites()
    }
    val actions = ClipActions(::play, { editing = it.video }, { favorite(listOf(it.video.id), !it.favorite) }, { c, yes -> choose(listOf(c.video.id), yes) },
        playlist = { listing = listOf(it.video.id) },
        audio = { entry ->
            tracks.firstOrNull { ClipRules.normalize(it.title) == ClipRules.normalize(entry.info.statsTitle) && ClipRules.normalize(it.artist) == ClipRules.normalize(entry.info.artist) }
                ?.let { onAudio(it.id) }
        })

    Column(Modifier.fillMaxSize()) {
        ScrollableTabRow(selectedTabIndex = tab.ordinal, containerColor = androidx.compose.ui.graphics.Color.Transparent, edgePadding = 8.dp) {
            TubeTab.entries.forEach { Tab(selected = tab == it, onClick = { tab = it }, text = { Text(it.label) }) }
        }
        if (searching) OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
            label = { Text(if (tab == TubeTab.VIDEO) "Rechercher une vidéo" else "Rechercher un clip") }, singleLine = true, leadingIcon = { Icon(Icons.Outlined.Search, null) })
        failure?.let { Text("Lecture des vidéos impossible : $it", Modifier.padding(16.dp), color = MaterialTheme.colorScheme.error) }
        val total = videos.orEmpty().size
        if (partial || total == 0) AccessNotice(partial, total, asked) { asked = true; ask.launch(wantedPermissions) }
        else if (tab != TubeTab.VIDEO && kinds[ClipKind.CLIP].isNullOrEmpty()) Text(
            "$total vidéos trouvées, aucune reconnue comme clip. Voyez Paramètres → « À vérifier » et « Ignorées ».",
            Modifier.padding(16.dp),
        )
        if (reading) {
            LinearProgressIndicator(Modifier.fillMaxWidth())
            Text("Lecture des noms…", Modifier.padding(horizontal = 16.dp), style = MaterialTheme.typography.labelSmall)
        }
        if (tab == TubeTab.SETTINGS) Text(
            "$total vidéos trouvées" + (readSeconds?.let { " · noms lus en $it s" } ?: ""),
            Modifier.padding(horizontal = 16.dp), style = MaterialTheme.typography.labelSmall,
        )
        if (artistQuery.isNotEmpty() && !searching) InputChip(true, { artistQuery = "" }, { Text(artistQuery) }, Modifier.padding(horizontal = 16.dp),
            trailingIcon = { Icon(Icons.Outlined.Close, "Retirer le filtre") })
        when (tab) {
            TubeTab.HOME -> PullToRefreshBox(refreshing, onRefresh = {
                scope.launch {
                    refreshing = true
                    withContext(Dispatchers.IO) { runCatching { store.videos() } }.onSuccess { videos = it }
                    refreshes++
                    refreshing = false
                }
            }) { TubeHome(clips, actions, refreshes, preview, musicPlaying, portrait, onToggleMusic) }
            TubeTab.CLIPS -> TubeClips(clips, actions, playlists, onFavorite = { favorite(it, true) }, onNotClips = { choose(it, false) })
            // Every clip, whatever the search above: the tab has its own.
            TubeTab.ARTISTS -> TubeArtists(kinds[ClipKind.CLIP].orEmpty().map(::clip), listening, actions,
                opened = openedArtist, onOpen = { openedArtist = it }, portrait = portrait, biography = biography,
                onPlayNext = ::playNext, onPlaylist = { listing = it.toList() }, onMerge = ::merge)
            TubeTab.VIDEO -> {
                // Everything that is not a clip, newest first as Android lists it.
                val others = videos.orEmpty().let { all ->
                    val clipIds = kinds[ClipKind.CLIP].orEmpty().mapTo(HashSet()) { it.id }
                    all.filter { it.id !in clipIds && (!searching || wanted.isEmpty() || wanted in ClipRules.normalize("${it.name} ${it.folder}")) }
                }
                TubeVideos(others, opened = openedFolder, onOpen = { openedFolder = it }, onBeforePlay = onBeforePlay,
                    onClips = { choose(it, true) }, onDeleted = { reload++ })
            }
            TubeTab.SETTINGS -> TubeInbox(
                preview = preview,
                onPreview = { preview = it; settings.edit().putBoolean("preview", it).apply() },
                toFix = clips.filter { it.info.review },
                toCheck = kinds[ClipKind.TO_CHECK].orEmpty().map(::clip).filter(::matches),
                ignored = kinds[ClipKind.IGNORED].orEmpty().map(::clip).filter(::matches),
                actions = actions,
            )
        }
    }

    editing?.let { video ->
        val info = read[video.id] ?: ClipInfo("", ClipRules.displayName(video.name), review = true)
        ClipEditDialog(video.name, info, { editing = null }) { fixed ->
            names.correct(video.id, fixed)
            corrected++
            editing = null
        }
    }
    listing?.let { ids -> PlaylistDialog(store, ids) { listing = null; playlists = store.playlists() } }
}

/** Says why the lists are empty or short, and leads to the fix. */
@Composable
private fun AccessNotice(partial: Boolean, total: Int, asked: Boolean, onAsk: () -> Unit) {
    val context = LocalContext.current
    fun openSettings() = context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null)))
    Column(Modifier.fillMaxWidth().padding(16.dp)) {
        Text(
            if (partial) "GagTube n’a pas accès à toutes vos vidéos ($total visibles)."
            else "Android ne transmet aucune vidéo à GagMusic. Vérifiez l’autorisation « Photos et vidéos ».",
        )
        if (partial) Button(onClick = onAsk) { Text("Autoriser les vidéos") } else Button(onClick = ::openSettings) { Text("Ouvrir les autorisations") }
        if (partial && asked) {
            Text("Toujours bloqué ? Dans les autorisations, choisissez « Ne pas autoriser », puis de nouveau « Toujours autoriser ».",
                style = MaterialTheme.typography.bodySmall)
            TextButton(onClick = ::openSettings) { Text("Ouvrir les autorisations") }
        }
    }
}

internal class ClipActions(
    val play: (List<Clip>, Clip) -> Unit,
    val edit: (Clip) -> Unit,
    val toggleFavorite: (Clip) -> Unit,
    val setClip: (Clip, Boolean) -> Unit,
    val playlist: (Clip) -> Unit,
    val audio: (Clip) -> Unit,
)

private fun details(clip: Clip): String = listOfNotNull(
    clip.info.artist.ifBlank { "Artiste à corriger" },
    clip.views.takeIf { it > 0 }?.let { if (it == 1) "1 vue" else "$it vues" },
).joinToString(" · ")

@Composable
internal fun ClipMenu(clip: Clip, actions: ClipActions, isClip: Boolean = true) {
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton({ open = true }) { Icon(Icons.Outlined.MoreVert, "Options : ${clip.info.shownTitle}") }
        DropdownMenu(open, { open = false }) {
            @Composable
            fun Entry(label: String, action: () -> Unit) = DropdownMenuItem({ Text(label) }, { open = false; action() })
            Entry("Corriger") { actions.edit(clip) }
            if (isClip) {
                Entry(if (clip.favorite) "Retirer des favoris" else "Ajouter aux favoris") { actions.toggleFavorite(clip) }
                Entry("Ajouter à une playlist") { actions.playlist(clip) }
                Entry("Écouter l’audio") { actions.audio(clip) }
                Entry("Pas un clip") { actions.setClip(clip, false) }
            } else {
                Entry("C’est un clip") { actions.setClip(clip, true) }
            }
        }
    }
}

@Composable
private fun ChipRow(labels: List<String>, selected: Int, onSelect: (Int) -> Unit) {
    Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        labels.forEachIndexed { index, label -> FilterChip(selected = index == selected, onClick = { onSelect(index) }, label = { Text(label) }) }
    }
}

/** New ones first, then those of the most watched artists and the forgotten ones, in turn. */
private fun mix(clips: List<Clip>, seed: Int): List<Clip> {
    val random = java.util.Random(seed.toLong() * 31 + clips.size)
    val viewsByArtist = clips.groupBy { it.info.artist }.mapValues { entry -> entry.value.sumOf { it.views } }
    val fresh = clips.take(RECENT_COUNT).shuffled(random)
    val loved = clips.filter { (viewsByArtist[it.info.artist] ?: 0) > 0 }.shuffled(random).sortedByDescending { viewsByArtist[it.info.artist] }
    val forgotten = clips.filter { it.views == 0 }.shuffled(random)
    val lists = listOf(fresh, loved, forgotten, clips.shuffled(random))
    val longest = lists.maxOf { it.size }
    return (0 until longest).flatMap { i -> lists.mapNotNull { it.getOrNull(i) } }.distinctBy { it.video.id }
}

/** Accueil: a feed of large thumbnails, the one on top previewing itself. */
@Composable
private fun TubeHome(
    clips: List<Clip>,
    actions: ClipActions,
    refreshes: Int,
    previews: Boolean,
    musicPlaying: Boolean,
    portrait: (String) -> String?,
    onToggleMusic: () -> Unit,
) {
    var filter by rememberSaveable { mutableIntStateOf(0) }
    var artist by rememberSaveable { mutableStateOf("") }
    val mixed = remember(clips, refreshes) { mix(clips, refreshes) }
    val favoriteArtists = remember(clips) {
        clips.filter { it.views > 0 || it.favorite }.groupBy { it.info.artist.substringBefore(',') }
            .entries.sortedByDescending { entry -> entry.value.sumOf { it.views + if (it.favorite) 5 else 0 } }.map { it.key }.filter(String::isNotBlank).take(8)
    }
    val byKind = when (filter) {
        1 -> mixed.filter { it.type == ClipType.MV }
        2 -> mixed.filter { it.type == ClipType.LIVE }
        3 -> mixed.filter { it.type == ClipType.DANCE }
        // The list is newest first.
        4 -> clips.take(RECENT_COUNT)
        else -> mixed
    }
    val shown = if (artist.isEmpty()) byKind else byKind.filter { artist in it.info.artist }
    val state = rememberLazyGridState()
    val context = LocalContext.current
    var previewed by remember { mutableStateOf<Long?>(null) }
    var sound by remember { mutableStateOf(false) }
    var resumeMusic by remember { mutableStateOf(false) }
    val playing by rememberUpdatedState(musicPlaying)
    val toggleMusic by rememberUpdatedState(onToggleMusic)

    // Never while another clip plays, nor when the phone saves its battery.
    val allowed = previews && ClipSession.current == null &&
        (context.getSystemService(Context.POWER_SERVICE) as PowerManager).isPowerSaveMode.not()
    val player = remember { ExoPlayer.Builder(context.applicationContext).build().apply { repeatMode = Player.REPEAT_MODE_ONE; volume = 0f } }
    var resumed by remember { mutableStateOf(true) }
    LifecycleResumeEffect(Unit) {
        resumed = true
        onPauseOrDispose { resumed = false }
    }
    fun mute() {
        if (!sound) return
        sound = false
        player.volume = 0f
        player.setAudioAttributes(AudioAttributes.DEFAULT, false)
        if (resumeMusic && !playing) toggleMusic()
        resumeMusic = false
    }
    DisposableEffect(Unit) { onDispose { mute(); player.release() } }
    LaunchedEffect(state.isScrollInProgress, state.firstVisibleItemIndex, shown, allowed, resumed) {
        val top = if (state.firstVisibleItemScrollOffset > 0) state.firstVisibleItemIndex + 1 else state.firstVisibleItemIndex
        val target = shown.getOrNull(top)?.video?.id
        if (!allowed || !resumed || state.isScrollInProgress || target != previewed) {
            // The sound goes back to muted with each new clip.
            mute(); player.stop(); previewed = null
        }
        if (allowed && resumed && !state.isScrollInProgress && target != null && previewed == null) {
            delay(1_000)
            player.setMediaItem(MediaItem.fromUri(ClipStore.uri(target)))
            player.prepare(); player.playWhenReady = true
            previewed = target
        }
    }
    fun toggleSound() {
        if (sound) return mute()
        resumeMusic = playing
        sound = true
        player.setAudioAttributes(AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MOVIE).build(), true)
        player.volume = 1f
    }

    Column {
        // The filters share the whole width.
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            listOf("Tout", "MV", "Live", "Dance", "Récents").forEachIndexed { index, label ->
                FilterChip(
                    selected = index == filter, onClick = { filter = index }, modifier = Modifier.weight(1f),
                    label = { Text(label, Modifier.fillMaxWidth(), textAlign = TextAlign.Center, maxLines = 1, softWrap = false, style = MaterialTheme.typography.labelMedium) },
                )
            }
        }
        if (favoriteArtists.isNotEmpty()) ChipRow(favoriteArtists, favoriteArtists.indexOf(artist)) { artist = if (artist == favoriteArtists[it]) "" else favoriteArtists[it] }
        if (shown.isEmpty()) EmptyState("Rien ici", "Aucun clip à afficher.", Icons.Outlined.OndemandVideo)
        LazyVerticalGrid(GridCells.Fixed(1), Modifier.fillMaxSize(), state, contentPadding = PaddingValues(bottom = 24.dp)) {
            items(shown, key = { it.video.id }) { clip ->
                ClipCard(clip, actions, Modifier.clickable { mute(); player.stop(); previewed = null; actions.play(shown, clip) },
                    portrait = portrait, preview = player.takeIf { previewed == clip.video.id }, sound = sound, onSound = ::toggleSound)
            }
        }
    }
}

@Composable
private fun ClipCard(
    clip: Clip,
    actions: ClipActions,
    modifier: Modifier,
    compact: Boolean = false,
    portrait: ((String) -> String?)? = null,
    preview: Player? = null,
    sound: Boolean = false,
    onSound: () -> Unit = {},
) {
    Column(modifier.fillMaxWidth().padding(bottom = 12.dp)) {
        Box {
            ClipStill(clip.video.id, Modifier.fillMaxWidth().aspectRatio(16f / 9f), large = !compact)
            if (preview != null) {
                ClipSurface(preview, Modifier.matchParentSize())
                IconButton(onSound, Modifier.align(Alignment.TopEnd)) {
                    Icon(if (sound) Icons.Outlined.VolumeUp else Icons.Outlined.VolumeOff, if (sound) "Couper le son" else "Activer le son", tint = androidx.compose.ui.graphics.Color.White)
                }
            }
            Text("${clip.type.label} · ${durationLabel(clip.video.durationMs)}",
                Modifier.align(Alignment.BottomEnd).padding(6.dp).background(androidx.compose.ui.graphics.Color.Black.copy(alpha = .75f), RoundedCornerShape(4.dp)).padding(horizontal = 6.dp, vertical = 2.dp),
                color = androidx.compose.ui.graphics.Color.White, style = MaterialTheme.typography.labelSmall)
        }
        Row(Modifier.padding(start = 12.dp, top = 6.dp), verticalAlignment = Alignment.Top) {
            if (portrait != null) {
                val name = clip.info.artist.substringBefore(',')
                Artwork(portrait(name), name.ifBlank { "?" }, Modifier.padding(end = 10.dp, top = 2.dp).size(36.dp), round = true, artist = true)
            }
            Column(Modifier.weight(1f)) {
                Text(clip.info.shownTitle, maxLines = 2, overflow = TextOverflow.Ellipsis,
                    style = if (compact) MaterialTheme.typography.bodyMedium else MaterialTheme.typography.titleMedium)
                Text(details(clip), maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall)
            }
            if (!compact) ClipMenu(clip, actions)
        }
    }
}

/** Clips: the whole collection, to find one quickly. A long press selects several. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun TubeClips(clips: List<Clip>, actions: ClipActions, playlists: Map<String, Set<Long>>, onFavorite: (Set<Long>) -> Unit, onNotClips: (Set<Long>) -> Unit) {
    var sort by rememberSaveable { mutableStateOf(ClipSort.DATE) }
    var filter by rememberSaveable { mutableIntStateOf(0) }
    var grid by rememberSaveable { mutableStateOf(false) }
    var selected by remember { mutableStateOf(emptySet<Long>()) }
    val state = rememberLazyGridState()
    val scope = rememberCoroutineScope()

    fun sortName(clip: Clip) = ClipRules.normalize(if (sort == ClipSort.ARTIST) clip.info.artist else clip.info.title)
    val filtered = when (filter) {
        1 -> clips.filter { it.type == ClipType.MV }
        2 -> clips.filter { it.type == ClipType.LIVE }
        3 -> clips.filter { it.type == ClipType.DANCE }
        4 -> clips.filter { it.favorite }
        in 5..Int.MAX_VALUE -> playlists.values.elementAtOrNull(filter - 5).orEmpty().let { ids -> clips.filter { it.video.id in ids } }
        else -> clips
    }
    val shown = when (sort) {
        ClipSort.DATE -> filtered // Android already lists the newest first.
        ClipSort.VIEWS -> filtered.sortedByDescending { it.views }
        else -> filtered.sortedBy(::sortName)
    }
    fun letter(clip: Clip) = sortName(clip).firstOrNull()?.takeIf { it.isLetter() }?.uppercaseChar() ?: '#'

    Column(Modifier.fillMaxSize()) {
        ChipRow(listOf("Tous", "MV", "Live", "Dance", "Favoris") + playlists.keys, filter) { filter = it }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f)) { ChipRow(ClipSort.entries.map { it.label }, sort.ordinal) { sort = ClipSort.entries[it] } }
            IconButton({ grid = !grid }) { Icon(if (grid) Icons.Outlined.ViewList else Icons.Outlined.GridView, if (grid) "Afficher en liste" else "Afficher en grille") }
        }
        if (selected.isNotEmpty()) Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("${selected.size} choisi(s)", Modifier.weight(1f))
            IconButton({
                val queue = shown.filter { it.video.id in selected }
                queue.firstOrNull()?.let { actions.play(queue, it) }
                selected = emptySet()
            }) { Icon(Icons.Outlined.PlayArrow, "Lire la sélection") }
            IconButton({ onFavorite(selected); selected = emptySet() }) { Icon(Icons.Outlined.FavoriteBorder, "Ajouter aux favoris") }
            if (selected.size == 1) IconButton({ clips.firstOrNull { it.video.id in selected }?.let(actions.edit); selected = emptySet() }) { Icon(Icons.Outlined.Edit, "Corriger") }
            IconButton({ onNotClips(selected); selected = emptySet() }) { Icon(Icons.Outlined.Block, "Pas des clips") }
            IconButton({ selected = emptySet() }) { Icon(Icons.Outlined.Close, "Annuler la sélection") }
        }
        if (shown.isEmpty()) EmptyState("Rien ici", "Aucun clip à afficher.", Icons.Outlined.OndemandVideo)
        Row(Modifier.fillMaxSize()) {
            LazyVerticalGrid(GridCells.Fixed(if (grid) 2 else 1), Modifier.weight(1f).fillMaxHeight(), state,
                contentPadding = PaddingValues(bottom = 24.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(shown, key = { it.video.id }) { clip ->
                    val chosen = clip.video.id in selected
                    fun toggle() { selected = if (chosen) selected - clip.video.id else selected + clip.video.id }
                    val press = Modifier
                        .background(if (chosen) MaterialTheme.colorScheme.primary.copy(alpha = .22f) else androidx.compose.ui.graphics.Color.Transparent)
                        .combinedClickable(onLongClick = ::toggle, onClick = { if (selected.isEmpty()) actions.play(shown, clip) else toggle() })
                    if (grid) ClipCard(clip, actions, press, compact = true) else ClipRow(clip, press) { ClipMenu(clip, actions) }
                }
            }
            if (sort == ClipSort.TITLE || sort == ClipSort.ARTIST) Column(Modifier.fillMaxHeight().verticalScroll(rememberScrollState()).width(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                shown.map(::letter).distinct().forEach { initial ->
                    Text(initial.toString(), Modifier.clickable { scope.launch { state.scrollToItem(shown.indexOfFirst { letter(it) == initial }) } }.padding(vertical = 2.dp, horizontal = 6.dp),
                        style = MaterialTheme.typography.labelMedium)
                }
            }
        }
    }
}

@Composable
internal fun ClipRow(clip: Clip, modifier: Modifier, trailing: @Composable () -> Unit) {
    Row(modifier.fillMaxWidth().padding(start = 16.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        ClipStill(clip.video.id, Modifier.size(96.dp, 54.dp))
        Column(Modifier.weight(1f).padding(start = 12.dp)) {
            Text(clip.info.shownTitle, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(details(clip), maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall)
            Text("${clip.type.label} · ${durationLabel(clip.video.durationMs)}", style = MaterialTheme.typography.labelSmall)
        }
        trailing()
    }
}

/** Paramètres: what needs an answer from the user. */
@Composable
private fun TubeInbox(preview: Boolean, onPreview: (Boolean) -> Unit, toFix: List<Clip>, toCheck: List<Clip>, ignored: List<Clip>, actions: ClipActions) {
    var box by rememberSaveable { mutableStateOf(Inbox.TO_FIX) }
    val shown = when (box) { Inbox.TO_FIX -> toFix; Inbox.TO_CHECK -> toCheck; Inbox.IGNORED -> ignored }
    val counts = listOf(toFix.size, toCheck.size, ignored.size)
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Aperçu automatique sur l’Accueil", Modifier.weight(1f))
            Switch(preview, onPreview)
        }
        ChipRow(Inbox.entries.mapIndexed { i, it -> "${it.label} (${counts[i]})" }, box.ordinal) { box = Inbox.entries[it] }
        if (shown.isEmpty()) EmptyState("Rien ici", "Aucune vidéo dans cette liste.", Icons.Outlined.OndemandVideo)
        LazyVerticalGrid(GridCells.Fixed(1), Modifier.fillMaxSize()) {
            items(shown, key = { it.video.id }) { clip ->
                ClipRow(clip, Modifier.clickable { actions.play(shown, clip) }) { ClipMenu(clip, actions, isClip = box == Inbox.TO_FIX) }
            }
        }
    }
}

