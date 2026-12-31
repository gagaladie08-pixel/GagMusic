package com.gagmusic.app.clips

import android.app.Activity
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.graphics.Bitmap
import android.os.Build
import android.util.Size
import android.media.AudioManager
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.annotation.OptIn
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.gagmusic.app.ui.components.Artwork
import com.gagmusic.app.data.ClipInfo
import com.gagmusic.app.data.ClipNames
import com.gagmusic.app.data.ClipRules
import com.gagmusic.app.data.ClipStore
import com.gagmusic.app.data.durationLabel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/** The picture alone; the controls are drawn above it. */
@OptIn(UnstableApi::class)
@Composable
fun ClipSurface(player: androidx.media3.common.Player?, modifier: Modifier, fill: Boolean = false) {
    AndroidView(
        factory = { PlayerView(it).apply { useController = false; setBackgroundColor(android.graphics.Color.BLACK) } },
        update = {
            it.player = player
            it.resizeMode = if (fill) AspectRatioFrameLayout.RESIZE_MODE_ZOOM else AspectRatioFrameLayout.RESIZE_MODE_FIT
        },
        onRelease = { it.player = null },
        modifier = modifier,
    )
}

/** The watching page, as on YouTube: the video on top, its actions, then what comes next. */
@Composable
fun ClipPage(portrait: (String) -> String?, onAudio: (String) -> Unit) {
    val item = ClipSession.current ?: return
    val context = LocalContext.current
    val activity = context as? Activity
    val landscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    val store = remember { ClipStore(context.applicationContext) }
    var favorites by remember { mutableStateOf(store.favorites()) }
    var touchLocked by remember { mutableStateOf(false) }
    var rotationLocked by remember { mutableStateOf(false) }
    var captions by remember { mutableStateOf(false) }
    // An upright video fills the upright phone instead of turning it.
    var tall by remember { mutableStateOf(false) }
    val fullscreen = landscape || tall || item.plain
    val immersive = fullscreen && !(item.plain && !landscape)
    fun toggleRotation() {
        rotationLocked = !rotationLocked
        activity?.requestedOrientation = when {
            rotationLocked -> ActivityInfo.SCREEN_ORIENTATION_LOCKED
            landscape -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            else -> ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        }
    }
    fun toggleFullscreen() {
        if (item.plain) ClipSession.expanded = false
        else if (tall) tall = false
        else if (!landscape && ClipSession.tallVideo) tall = true
        else {
            rotationLocked = false
            activity?.requestedOrientation = if (landscape) ActivityInfo.SCREEN_ORIENTATION_PORTRAIT else ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        }
    }
    var playlistDialog by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf(false) }

    BackHandler {
        // A locked screen ignores the back gesture too.
        if (touchLocked) return@BackHandler
        if (fullscreen) toggleFullscreen() else ClipSession.expanded = false
    }
    DisposableEffect(immersive) {
        val window = activity?.window
        if (window != null) {
            window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            val bars = WindowCompat.getInsetsController(window, window.decorView)
            bars.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            if (immersive) bars.hide(WindowInsetsCompat.Type.systemBars()) else bars.show(WindowInsetsCompat.Type.systemBars())
        }
        onDispose {}
    }
    DisposableEffect(Unit) {
        onDispose {
            val window = activity?.window ?: return@onDispose
            window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            WindowCompat.getInsetsController(window, window.decorView).show(WindowInsetsCompat.Type.systemBars())
            window.attributes = window.attributes.also { it.screenBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE }
            activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        }
    }

    // Light status icons on the black page of a plain video, whatever the theme.
    DisposableEffect(item.plain) {
        val window = activity?.window
        val bars = window?.let { WindowCompat.getInsetsController(it, it.decorView) }
        val light = bars?.isAppearanceLightStatusBars ?: false
        if (item.plain) bars?.isAppearanceLightStatusBars = false
        onDispose { bars?.isAppearanceLightStatusBars = light }
    }
    Surface(Modifier.fillMaxSize(), color = if (item.plain) Color.Black else MaterialTheme.colorScheme.background) {
        Column(if (immersive) Modifier.fillMaxSize() else Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
            VideoBox(fullscreen, immersive, if (fullscreen) Modifier.fillMaxSize() else Modifier.fillMaxWidth().aspectRatio(16f / 9f),
                locked = touchLocked, onLock = { touchLocked = it }, rotationLocked = rotationLocked, onRotation = ::toggleRotation,
                onFullscreen = ::toggleFullscreen, onCaptions = { captions = true }, onEdit = { editing = true })
            if (!fullscreen) Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                val tint = MaterialTheme.colorScheme.onSurface
                MuteTool(tint)
                Tool(if (touchLocked) Icons.Outlined.Lock else Icons.Outlined.LockOpen, "Verrouiller l’écran", tint) { touchLocked = !touchLocked }
                RotationTool(rotationLocked, tint, ::toggleRotation)
                SpeedTool(tint)
                FillTool(tint)
                Tool(Icons.Outlined.ClosedCaption, "Sous-titres", tint) { captions = true }
                CaptureTool(tint)
                FloatTool(tint)
            }
            if (!fullscreen) LazyColumn(Modifier.fillMaxSize()) {
                item {
                    Column(Modifier.padding(16.dp)) {
                        Text(item.title, style = MaterialTheme.typography.titleLarge)
                        Row(Modifier.clickable(enabled = !item.plain) { ClipSession.artistRequest = item.artist.substringBefore(','); ClipSession.expanded = false }.padding(vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            val name = item.artist.substringBefore(',')
                            if (!item.plain) Artwork(portrait(name), name.ifBlank { "?" }, Modifier.padding(end = 10.dp).size(40.dp), round = true, artist = true)
                            Text(item.artist)
                        }
                    }
                    Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        val favorite = item.id in favorites
                        if (!item.plain) AssistChip({ store.setFavorite(listOf(item.id), !favorite); favorites = store.favorites() }, { Text("Favori") },
                            leadingIcon = { Icon(if (favorite) Icons.Outlined.Favorite else Icons.Outlined.FavoriteBorder, null) })
                        if (!item.plain) AssistChip({ playlistDialog = true }, { Text("Playlist") }, leadingIcon = { Icon(Icons.Outlined.PlaylistAdd, null) })
                        item.trackId?.let { track -> AssistChip({ ClipSession.close(); onAudio(track) }, { Text("Audio") }, leadingIcon = { Icon(Icons.Outlined.MusicNote, null) }) }
                        if (!item.plain) AssistChip({ editing = true }, { Text("Corriger") }, leadingIcon = { Icon(Icons.Outlined.Edit, null) })
                        AssistChip({ share(context, item) }, { Text("Partager") }, leadingIcon = { Icon(Icons.Outlined.Share, null) })
                    }
                    Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("À suivre", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                        Text("Lecture automatique", style = MaterialTheme.typography.labelSmall)
                        Switch(ClipSession.autoNext, { ClipSession.toggleAutoNext() }, Modifier.padding(start = 8.dp))
                    }
                }
                // Other versions of the song first, then the same artists, then the rest.
                val song = ClipRules.normalize(item.statsTitle.substringBefore('('))
                val artist = ClipRules.normalize(item.artist.substringBefore(','))
                val upNext = ClipSession.queue.withIndex().filter { it.index != ClipSession.index }.sortedBy { (_, other) ->
                    when {
                        song.isNotEmpty() && ClipRules.normalize(other.statsTitle.substringBefore('(')) == song -> 0
                        artist.isNotEmpty() && artist in ClipRules.normalize(other.artist) -> 1
                        else -> 2
                    }
                }
                itemsIndexed(upNext) { _, entry ->
                    Row(Modifier.fillMaxWidth().clickable { ClipSession.jumpTo(entry.index) }.padding(horizontal = 16.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        ClipStill(entry.value.id, Modifier.size(128.dp, 72.dp))
                        Column(Modifier.padding(start = 12.dp)) {
                            Text(entry.value.title, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            Text(entry.value.artist, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
        }
    }
    if (captions) CaptionsDialog { captions = false }
    if (playlistDialog) PlaylistDialog(store, listOf(item.id)) { playlistDialog = false }
    if (editing) ClipEditDialog(item.title, ClipInfo(item.artist, item.title.substringBefore(" ("), item.title.substringAfter(" (", "").removeSuffix(")")), { editing = false }) { info ->
        ClipNames(context.applicationContext).correct(item.id, info)
        ClipSession.corrected(item.copy(title = info.shownTitle, artist = info.artist, statsArtist = info.artist, statsTitle = info.statsTitle))
        editing = false
    }
}

@Composable
fun PlaylistDialog(store: ClipStore, ids: List<Long>, onDone: () -> Unit) {
    var name by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDone,
        title = { Text("Ajouter à une playlist") },
        text = {
            Column {
                store.playlists().keys.forEach { existing ->
                    TextButton({ store.addToPlaylist(existing, ids); onDone() }) { Text(existing) }
                }
                OutlinedTextField(name, { name = it }, label = { Text("Nouvelle playlist") }, singleLine = true)
            }
        },
        confirmButton = { TextButton({ store.addToPlaylist(name.trim(), ids); onDone() }, enabled = name.isNotBlank()) { Text("Créer") } },
        dismissButton = { TextButton(onDone) { Text("Annuler") } },
    )
}

@Composable
fun ClipEditDialog(fileName: String, info: ClipInfo, onDismiss: () -> Unit, onSave: (ClipInfo) -> Unit) {
    var artist by remember { mutableStateOf(info.artist) }
    var title by remember { mutableStateOf(info.title) }
    var version by remember { mutableStateOf(info.version) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Corriger le clip") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(fileName, style = MaterialTheme.typography.bodySmall)
                OutlinedTextField(artist, { artist = it }, label = { Text("Artiste (plusieurs : séparés par des virgules)") })
                OutlinedTextField(title, { title = it }, label = { Text("Titre") })
                OutlinedTextField(version, { version = it }, label = { Text("Version (live, dance practice…)") })
            }
        },
        confirmButton = {
            TextButton(enabled = artist.isNotBlank() && title.isNotBlank(), onClick = { onSave(ClipInfo(artist.trim(), title.trim(), version.trim())) }) { Text("Enregistrer") }
        },
        dismissButton = { TextButton(onDismiss) { Text("Annuler") } },
    )
}

/** A still picture of a video. */
@Composable
fun ClipStill(id: Long, modifier: Modifier, large: Boolean = false) {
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

private fun share(context: Context, item: ClipItem) = shareVideos(context, listOf(item.id))

/** Hands one or several videos to another application. */
fun shareVideos(context: Context, ids: List<Long>) {
    if (ids.isEmpty()) return
    val uris = ids.map(ClipStore::uri)
    val send = if (uris.size == 1) Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_STREAM, uris[0])
    else Intent(Intent.ACTION_SEND_MULTIPLE).putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(uris))
    // The clip data carries the read permission to every file.
    send.clipData = ClipData.newRawUri(null, uris[0]).apply { uris.drop(1).forEach { addItem(ClipData.Item(it)) } }
    send.setType("video/*").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    runCatching { context.startActivity(Intent.createChooser(send, "Partager")) }
        .onFailure { Toast.makeText(context, "Partage impossible.", Toast.LENGTH_SHORT).show() }
}

/** Tap: controls. Double tap: 10 s back or forward. Long press: fast. Swipes: brightness, volume, or minimise. */
@kotlin.OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun VideoBox(
    fullscreen: Boolean,
    immersive: Boolean,
    modifier: Modifier,
    locked: Boolean,
    onLock: (Boolean) -> Unit,
    rotationLocked: Boolean,
    onRotation: () -> Unit,
    onFullscreen: () -> Unit,
    onCaptions: () -> Unit,
    onEdit: () -> Unit,
) {
    val context = LocalContext.current
    val activity = context as? Activity
    var controls by remember { mutableStateOf(true) }
    var menu by remember { mutableStateOf(false) }
    var speedOpen by remember { mutableStateOf(false) }
    var queueOpen by remember { mutableStateOf(false) }
    LaunchedEffect(controls, ClipSession.playing, menu, speedOpen) {
        if (controls && ClipSession.playing && !menu && !speedOpen) { delay(3_000); controls = false }
    }
    // Android brings its bars back after a rotation, a menu or a swipe: they are hidden again.
    LaunchedEffect(immersive, controls, menu, speedOpen, queueOpen) {
        val window = activity?.window ?: return@LaunchedEffect
        if (immersive) {
            delay(400)
            WindowCompat.getInsetsController(window, window.decorView).hide(WindowInsetsCompat.Type.systemBars())
        }
    }
    Box(modifier.background(Color.Black)) {
        ClipSurface(ClipSession.player, Modifier.fillMaxSize(), ClipSession.fill)
        Box(
            Modifier.fillMaxSize()
                .pointerInput(locked) {
                    detectTapGestures(
                        onTap = { controls = !controls; queueOpen = false },
                        onDoubleTap = { if (!locked) ClipSession.seekBy(if (it.x < size.width / 2) -10_000L else 10_000L) },
                        onLongPress = { if (!locked) ClipSession.boost(true) },
                        onPress = { tryAwaitRelease(); ClipSession.boost(false) },
                    )
                }
                .pointerInput(fullscreen, locked) {
                    if (locked) return@pointerInput
                    var side = 0
                    var travelled = 0f
                    detectVerticalDragGestures(
                        onDragStart = { side = if (it.x < size.width / 2) 0 else 1; travelled = 0f },
                        onDragEnd = { if (!fullscreen && travelled > size.height / 3f) ClipSession.expanded = false },
                    ) { change, amount ->
                        change.consume()
                        travelled += amount
                        if (!fullscreen || activity == null) return@detectVerticalDragGestures
                        if (side == 0) {
                            val window = activity.window
                            val now = window.attributes.screenBrightness.takeIf { it >= 0f } ?: 0.5f
                            window.attributes = window.attributes.also { it.screenBrightness = (now - amount / size.height).coerceIn(0.02f, 1f) }
                        } else if (kotlin.math.abs(travelled) > size.height / 15f) {
                            val audio = activity.getSystemService(Context.AUDIO_SERVICE) as AudioManager
                            audio.adjustStreamVolume(AudioManager.STREAM_MUSIC, if (travelled < 0) AudioManager.ADJUST_RAISE else AudioManager.ADJUST_LOWER, AudioManager.FLAG_SHOW_UI)
                            travelled = 0f
                        }
                    }
                },
        )
        if (locked) {
            if (controls) IconButton({ onLock(false) }, Modifier.align(Alignment.CenterStart).padding(8.dp).background(Color.Black.copy(alpha = .5f), CircleShape)) {
                Icon(Icons.Outlined.Lock, "Déverrouiller l’écran", tint = Color.White)
            }
        } else if (controls) {
            val item = ClipSession.current
            Row(Modifier.align(Alignment.TopCenter).fillMaxWidth().background(Color.Black.copy(alpha = .35f)), verticalAlignment = Alignment.CenterVertically) {
                if (fullscreen) {
                    Tool(Icons.Outlined.ArrowBack, "Quitter le plein écran", Color.White, onFullscreen)
                    Text(item?.title.orEmpty(), Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis, color = Color.White)
                    Tool(Icons.Outlined.ClosedCaption, "Sous-titres", Color.White, onCaptions)
                    Tool(Icons.Outlined.QueueMusic, "Liste de lecture", Color.White) { queueOpen = !queueOpen }
                } else {
                    Tool(Icons.Outlined.ExpandMore, "Réduire", Color.White) { ClipSession.expanded = false }
                    Spacer(Modifier.weight(1f))
                }
                Box {
                    Tool(Icons.Outlined.MoreVert, "Plus d’options", Color.White) { menu = true }
                    PlayerMenu(menu, { menu = false }, onEdit)
                }
            }
            if (fullscreen) {
                Column(Modifier.align(Alignment.CenterStart).padding(start = 8.dp).background(Color.Black.copy(alpha = .35f), RoundedCornerShape(12.dp))) {
                    MuteTool(Color.White)
                    Tool(Icons.Outlined.LockOpen, "Verrouiller l’écran", Color.White) { onLock(true) }
                }
                Column(Modifier.align(Alignment.CenterEnd).padding(end = 8.dp).background(Color.Black.copy(alpha = .35f), RoundedCornerShape(12.dp))) {
                    CaptureTool(Color.White)
                    RotationTool(rotationLocked, Color.White, onRotation)
                }
            } else Row(Modifier.align(Alignment.Center), horizontalArrangement = Arrangement.spacedBy(32.dp)) {
                Tool(Icons.Outlined.SkipPrevious, "Précédent", Color.White) { ClipSession.previous() }
                Tool(if (ClipSession.playing) Icons.Outlined.Pause else Icons.Outlined.PlayArrow, "Lecture ou pause", Color.White) { ClipSession.togglePlay() }
                Tool(Icons.Outlined.SkipNext, "Suivant", Color.White) { ClipSession.next() }
            }
            Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().background(Color.Black.copy(alpha = .5f)).padding(horizontal = 12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    val length = ClipSession.duration.coerceAtLeast(1).toFloat()
                    Text(durationLabel(ClipSession.position), color = Color.White, style = MaterialTheme.typography.labelSmall)
                    // A thin line and a small dot, not to hide the picture.
                    Slider(
                        value = ClipSession.position.toFloat().coerceIn(0f, length),
                        onValueChange = { ClipSession.seekTo(it.toLong()) },
                        valueRange = 0f..length,
                        modifier = Modifier.weight(1f).height(32.dp).padding(horizontal = 8.dp),
                        thumb = { Box(Modifier.size(12.dp).background(Color.White, CircleShape)) },
                        track = {
                            Box(Modifier.fillMaxWidth().height(3.dp).background(Color.White.copy(alpha = .35f))) {
                                Box(Modifier.fillMaxWidth((ClipSession.position / length).coerceIn(0f, 1f)).fillMaxHeight().background(MaterialTheme.colorScheme.primary))
                            }
                        },
                    )
                    Text(durationLabel(ClipSession.duration), color = Color.White, style = MaterialTheme.typography.labelSmall)
                    if (!fullscreen) Tool(Icons.Outlined.Fullscreen, "Plein écran", Color.White, onFullscreen)
                }
                if (fullscreen) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Tool(if (ClipSession.playing) Icons.Outlined.Pause else Icons.Outlined.PlayArrow, "Lecture ou pause", Color.White) { ClipSession.togglePlay() }
                    Tool(Icons.Outlined.SkipPrevious, "Précédent", Color.White) { ClipSession.previous() }
                    Tool(Icons.Outlined.SkipNext, "Suivant", Color.White) { ClipSession.next() }
                    SpeedTool(Color.White) { speedOpen = it }
                    FillTool(Color.White)
                    FloatTool(Color.White)
                    // A plain video is always on the whole screen: the arrow at the top leaves it.
                    if (item?.plain != true) Tool(Icons.Outlined.FullscreenExit, "Quitter le plein écran", Color.White, onFullscreen)
                }
            }
        }
        if (queueOpen && fullscreen && !locked) LazyColumn(
            Modifier.align(Alignment.CenterEnd).fillMaxHeight().width(260.dp).background(Color.Black.copy(alpha = .9f)).padding(vertical = 8.dp),
        ) {
            itemsIndexed(ClipSession.queue) { index, entry ->
                Text(entry.title, Modifier.fillMaxWidth().clickable { ClipSession.jumpTo(index); queueOpen = false }.padding(horizontal = 16.dp, vertical = 10.dp),
                    color = if (index == ClipSession.index) MaterialTheme.colorScheme.primary else Color.White, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
private fun PlayerMenu(open: Boolean, onDismiss: () -> Unit, onEdit: () -> Unit) {
    val context = LocalContext.current
    val item = ClipSession.current ?: return
    DropdownMenu(open, onDismiss) {
        @Composable
        fun Entry(label: String, action: () -> Unit) = DropdownMenuItem({ Text(label) }, { onDismiss(); action() })
        Entry("Partager") { share(context, item) }
        if (!item.plain) Entry("Corriger", onEdit)
        Entry(if (ClipSession.autoNext) "Arrêter la lecture automatique" else "Lecture automatique") { ClipSession.toggleAutoNext() }
    }
}

/** The clip kept playing at the bottom while browsing. */
@Composable
fun ClipMiniPlayer() {
    val item = ClipSession.current ?: return
    Row(Modifier.fillMaxWidth().clickable { ClipSession.expanded = true }, verticalAlignment = Alignment.CenterVertically) {
        if (!ClipSession.expanded && !ClipSession.inPictureInPicture) ClipSurface(ClipSession.player, Modifier.size(112.dp, 63.dp))
        else Spacer(Modifier.size(112.dp, 63.dp))
        Column(Modifier.weight(1f).padding(horizontal = 10.dp)) {
            Text(item.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(item.artist, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall)
        }
        IconButton({ ClipSession.togglePlay() }) { Icon(if (ClipSession.playing) Icons.Outlined.Pause else Icons.Outlined.PlayArrow, "Lecture ou pause") }
        IconButton({ ClipSession.close() }) { Icon(Icons.Outlined.Close, "Fermer le clip") }
    }
}
