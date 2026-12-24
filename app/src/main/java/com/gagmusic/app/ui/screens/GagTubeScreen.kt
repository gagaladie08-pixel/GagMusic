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
import com.gagmusic.app.clips.ClipPlayerActivity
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
private data class Clip(val video: Video, val info: ClipInfo, val views: Int, val favorite: Boolean) {
    val type = clipType(info.version)
}

/** GagTube: the music videos already on the phone, with its own tabs. Only clips reach Accueil and Clips. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun GagTubeScreen(tracks: List<Track>, searching: Boolean, onBeforePlay: () -> Unit) {
    val context = LocalContext.current
    val store = remember { ClipStore(context.applicationContext) }
    val names = remember { ClipNames(context.applicationContext) }
    val scope = rememberCoroutineScope()
    var allowed by remember { mutableStateOf(canReadVideos(context)) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { allowed = canReadVideos(context) }
    var videos by remember { mutableStateOf<List<Video>?>(null) }
    var partial by remember { mutableStateOf(isPartial(context)) }
    var failure by remember { mutableStateOf<String?>(null) }
    var choices by remember { mutableStateOf(store.choices()) }
    var favorites by remember { mutableStateOf(store.favorites()) }
    var corrected by remember { mutableIntStateOf(0) }
    var editing by remember { mutableStateOf<Video?>(null) }
    var tab by rememberSaveable { mutableStateOf(TubeTab.HOME) }
    var query by rememberSaveable { mutableStateOf("") }

    // Also runs on coming back from Android's settings or after adding a video.
    LifecycleResumeEffect(Unit) {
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

    if (!allowed) {
        val wanted = if (Build.VERSION.SDK_INT >= 34) arrayOf(videoPermission, Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED) else arrayOf(videoPermission)
        EmptyState("GagTube", "Autorisez l’accès aux vidéos pour retrouver vos clips. Tout reste sur le téléphone.", Icons.Outlined.OndemandVideo, Modifier.fillMaxSize(), action = {
            Button(onClick = { ask.launch(wanted) }) { Text("Autoriser") }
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
    LaunchedEffect(sorted, corrected, tracks.isEmpty()) {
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
    val wanted = ClipRules.normalize(if (searching) query else "")
    fun matches(clip: Clip) = wanted.isEmpty() || wanted in ClipRules.normalize("${clip.video.name} ${clip.info.artist} ${clip.info.title}")
    val clips = kinds[ClipKind.CLIP].orEmpty().map(::clip).filter(::matches)

    fun play(queue: List<Clip>, start: Clip) {
        onBeforePlay()
        val index = queue.indexOfFirst { it.video.id == start.video.id }.coerceAtLeast(0)
        context.startActivity(ClipPlayerActivity.intent(context, queue.map { it.video }, index, read, tracks))
    }
    fun choose(ids: Collection<Long>, isClip: Boolean) {
        ids.forEach { store.choose(it, isClip) }
        choices = store.choices()
    }
    fun favorite(ids: Collection<Long>, value: Boolean) {
        store.setFavorite(ids, value)
        favorites = store.favorites()
    }
    val actions = ClipActions(::play, { editing = it.video }, { favorite(listOf(it.video.id), !it.favorite) }, { c, yes -> choose(listOf(c.video.id), yes) })

    Column(Modifier.fillMaxSize()) {
        ScrollableTabRow(selectedTabIndex = tab.ordinal, containerColor = androidx.compose.ui.graphics.Color.Transparent, edgePadding = 8.dp) {
            TubeTab.entries.forEach { Tab(selected = tab == it, onClick = { tab = it }, text = { Text(it.label) }) }
        }
        if (searching) OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
            label = { Text("Rechercher un clip") }, singleLine = true, leadingIcon = { Icon(Icons.Outlined.Search, null) })
        failure?.let { Text("Lecture des vidéos impossible : $it", Modifier.padding(16.dp), color = MaterialTheme.colorScheme.error) }
        val total = videos.orEmpty().size
        if (partial || total == 0) AccessNotice(partial, total)
        else if (kinds[ClipKind.CLIP].isNullOrEmpty()) Text(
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
        when (tab) {
            TubeTab.HOME -> TubeHome(clips, actions)
            TubeTab.CLIPS -> TubeClips(clips, actions, onFavorite = { favorite(it, true) }, onNotClips = { choose(it, false) })
            TubeTab.ARTISTS -> EmptyState("Artistes", "Bientôt disponible.", Icons.Outlined.PeopleOutline, Modifier.fillMaxSize())
            TubeTab.VIDEO -> EmptyState("Vidéo", "Cet onglet sera développé en dernier.", Icons.Outlined.OndemandVideo, Modifier.fillMaxSize())
            TubeTab.SETTINGS -> TubeInbox(
                toFix = clips.filter { it.info.review },
                toCheck = kinds[ClipKind.TO_CHECK].orEmpty().map(::clip).filter(::matches),
                ignored = kinds[ClipKind.IGNORED].orEmpty().map(::clip).filter(::matches),
                actions = actions,
            )
        }
    }

    editing?.let { video ->
        val info = read[video.id]
        var artist by remember(video.id) { mutableStateOf(info?.artist.orEmpty()) }
        var title by remember(video.id) { mutableStateOf(info?.title ?: ClipRules.displayName(video.name)) }
        var version by remember(video.id) { mutableStateOf(info?.version.orEmpty()) }
        AlertDialog(
            onDismissRequest = { editing = null },
            title = { Text("Corriger le clip") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(video.name, style = MaterialTheme.typography.bodySmall)
                    OutlinedTextField(artist, { artist = it }, label = { Text("Artiste (plusieurs : séparés par des virgules)") })
                    OutlinedTextField(title, { title = it }, label = { Text("Titre") })
                    OutlinedTextField(version, { version = it }, label = { Text("Version (live, dance practice…)") })
                }
            },
            confirmButton = {
                TextButton(enabled = artist.isNotBlank() && title.isNotBlank(), onClick = {
                    names.correct(video.id, ClipInfo(artist.trim(), title.trim(), version.trim()))
                    corrected++
                    editing = null
                }) { Text("Enregistrer") }
            },
            dismissButton = { TextButton({ editing = null }) { Text("Annuler") } },
        )
    }
}

/** Says why the lists are empty or short, and leads to the fix. */
@Composable
private fun AccessNotice(partial: Boolean, total: Int) {
    val context = LocalContext.current
    Column(Modifier.fillMaxWidth().padding(16.dp)) {
        Text(
            if (partial) "Accès limité : Android ne transmet que les vidéos choisies ($total). Autorisez toutes les vidéos."
            else "Android ne transmet aucune vidéo à GagMusic. Vérifiez l’autorisation « Photos et vidéos ».",
        )
        Button(onClick = {
            context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null)))
        }) { Text("Ouvrir les autorisations") }
    }
}

private class ClipActions(
    val play: (List<Clip>, Clip) -> Unit,
    val edit: (Clip) -> Unit,
    val toggleFavorite: (Clip) -> Unit,
    val setClip: (Clip, Boolean) -> Unit,
)

private fun details(clip: Clip): String = listOfNotNull(
    clip.info.artist.ifBlank { "Artiste à corriger" },
    clip.views.takeIf { it > 0 }?.let { if (it == 1) "1 vue" else "$it vues" },
).joinToString(" · ")

@Composable
private fun ClipMenu(clip: Clip, actions: ClipActions, isClip: Boolean = true) {
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton({ open = true }) { Icon(Icons.Outlined.MoreVert, "Options : ${clip.info.shownTitle}") }
        DropdownMenu(open, { open = false }) {
            @Composable
            fun Entry(label: String, action: () -> Unit) = DropdownMenuItem({ Text(label) }, { open = false; action() })
            Entry("Corriger") { actions.edit(clip) }
            if (isClip) {
                Entry(if (clip.favorite) "Retirer des favoris" else "Ajouter aux favoris") { actions.toggleFavorite(clip) }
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

/** Accueil: a feed of large thumbnails. */
@Composable
private fun TubeHome(clips: List<Clip>, actions: ClipActions) {
    var filter by rememberSaveable { mutableIntStateOf(0) }
    val shown = when (filter) {
        1 -> clips.filter { it.type == ClipType.MV }
        2 -> clips.filter { it.type == ClipType.LIVE }
        3 -> clips.filter { it.type == ClipType.DANCE }
        // The list is newest first.
        4 -> clips.take(RECENT_COUNT)
        else -> clips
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
        if (shown.isEmpty()) EmptyState("Rien ici", "Aucun clip à afficher.", Icons.Outlined.OndemandVideo)
        LazyVerticalGrid(GridCells.Fixed(1), Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
            items(shown, key = { it.video.id }) { clip -> ClipCard(clip, actions, Modifier.clickable { actions.play(shown, clip) }) }
        }
    }
}

@Composable
private fun ClipCard(clip: Clip, actions: ClipActions, modifier: Modifier, compact: Boolean = false) {
    Column(modifier.fillMaxWidth().padding(bottom = 12.dp)) {
        Box {
            ClipThumbnail(clip.video.id, Modifier.fillMaxWidth().aspectRatio(16f / 9f), large = !compact)
            Text("${clip.type.label} · ${durationLabel(clip.video.durationMs)}",
                Modifier.align(Alignment.BottomEnd).padding(6.dp).background(androidx.compose.ui.graphics.Color.Black.copy(alpha = .75f), RoundedCornerShape(4.dp)).padding(horizontal = 6.dp, vertical = 2.dp),
                color = androidx.compose.ui.graphics.Color.White, style = MaterialTheme.typography.labelSmall)
        }
        Row(Modifier.padding(start = 12.dp, top = 6.dp), verticalAlignment = Alignment.Top) {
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
private fun TubeClips(clips: List<Clip>, actions: ClipActions, onFavorite: (Set<Long>) -> Unit, onNotClips: (Set<Long>) -> Unit) {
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
        else -> clips
    }
    val shown = when (sort) {
        ClipSort.DATE -> filtered // Android already lists the newest first.
        ClipSort.VIEWS -> filtered.sortedByDescending { it.views }
        else -> filtered.sortedBy(::sortName)
    }
    fun letter(clip: Clip) = sortName(clip).firstOrNull()?.takeIf { it.isLetter() }?.uppercaseChar() ?: '#'

    Column(Modifier.fillMaxSize()) {
        ChipRow(listOf("Tous", "MV", "Live", "Dance", "Favoris"), filter) { filter = it }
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
private fun ClipRow(clip: Clip, modifier: Modifier, trailing: @Composable () -> Unit) {
    Row(modifier.fillMaxWidth().padding(start = 16.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        ClipThumbnail(clip.video.id, Modifier.size(96.dp, 54.dp))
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
private fun TubeInbox(toFix: List<Clip>, toCheck: List<Clip>, ignored: List<Clip>, actions: ClipActions) {
    var box by rememberSaveable { mutableStateOf(Inbox.TO_FIX) }
    val shown = when (box) { Inbox.TO_FIX -> toFix; Inbox.TO_CHECK -> toCheck; Inbox.IGNORED -> ignored }
    val counts = listOf(toFix.size, toCheck.size, ignored.size)
    Column(Modifier.fillMaxSize()) {
        ChipRow(Inbox.entries.mapIndexed { i, it -> "${it.label} (${counts[i]})" }, box.ordinal) { box = Inbox.entries[it] }
        if (shown.isEmpty()) EmptyState("Rien ici", "Aucune vidéo dans cette liste.", Icons.Outlined.OndemandVideo)
        LazyVerticalGrid(GridCells.Fixed(1), Modifier.fillMaxSize()) {
            items(shown, key = { it.video.id }) { clip ->
                ClipRow(clip, Modifier.clickable { actions.play(shown, clip) }) { ClipMenu(clip, actions, isClip = box == Inbox.TO_FIX) }
            }
        }
    }
}

@Composable
private fun ClipThumbnail(id: Long, modifier: Modifier, large: Boolean = false) {
    val context = LocalContext.current
    val image by produceState<Bitmap?>(null, id, large) {
        if (Build.VERSION.SDK_INT >= 29) value = withContext(Dispatchers.IO) {
            val size = if (large) Size(960, 540) else Size(320, 180)
            runCatching { context.contentResolver.loadThumbnail(ClipStore.uri(id), size, null) }.getOrNull()
        }
    }
    Box(modifier.clip(RoundedCornerShape(8.dp)), contentAlignment = Alignment.Center) {
        image?.let { Image(it.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
            ?: Icon(Icons.Outlined.OndemandVideo, null)
    }
}
