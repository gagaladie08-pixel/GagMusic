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
import androidx.media3.ui.PlayerView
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
fun ClipSurface(player: androidx.media3.common.Player?, modifier: Modifier) {
    AndroidView(
        factory = { PlayerView(it).apply { useController = false; setBackgroundColor(android.graphics.Color.BLACK) } },
        update = { it.player = player },
        onRelease = { it.player = null },
        modifier = modifier,
    )
}

/** The watching page, as on YouTube: the video on top, its actions, then what comes next. */
@Composable
fun ClipPage(onAudio: (String) -> Unit) {
    val item = ClipSession.current ?: return
    val context = LocalContext.current
    val activity = context as? Activity
    val landscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    val store = remember { ClipStore(context.applicationContext) }
    var favorites by remember { mutableStateOf(store.favorites()) }
    var speedMenu by remember { mutableStateOf(false) }
    var playlistDialog by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf(false) }

    BackHandler {
        if (landscape) activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT else ClipSession.expanded = false
    }
    DisposableEffect(landscape) {
        val window = activity?.window
        if (window != null) {
            window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            val bars = WindowCompat.getInsetsController(window, window.decorView)
            bars.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            if (landscape) bars.hide(WindowInsetsCompat.Type.systemBars()) else bars.show(WindowInsetsCompat.Type.systemBars())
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

    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(if (landscape) Modifier.fillMaxSize() else Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
            VideoBox(landscape, if (landscape) Modifier.fillMaxSize() else Modifier.fillMaxWidth().aspectRatio(16f / 9f))
            if (!landscape) LazyColumn(Modifier.fillMaxSize()) {
                item {
                    Column(Modifier.padding(16.dp)) {
                        Text(item.title, style = MaterialTheme.typography.titleLarge)
                        Text(item.artist, Modifier.clickable(enabled = !item.plain) { ClipSession.artistRequest = item.artist.substringBefore(','); ClipSession.expanded = false }.padding(vertical = 4.dp))
                    }
                    Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        val favorite = item.id in favorites
                        if (!item.plain) AssistChip({ store.setFavorite(listOf(item.id), !favorite); favorites = store.favorites() }, { Text("Favori") },
                            leadingIcon = { Icon(if (favorite) Icons.Outlined.Favorite else Icons.Outlined.FavoriteBorder, null) })
                        if (!item.plain) AssistChip({ playlistDialog = true }, { Text("Playlist") }, leadingIcon = { Icon(Icons.Outlined.PlaylistAdd, null) })
                        item.trackId?.let { track -> AssistChip({ ClipSession.close(); onAudio(track) }, { Text("Audio") }, leadingIcon = { Icon(Icons.Outlined.MusicNote, null) }) }
                        Box {
                            AssistChip({ speedMenu = true }, { Text("Vitesse ${ClipSession.speed}×") }, leadingIcon = { Icon(Icons.Outlined.Speed, null) })
                            DropdownMenu(speedMenu, { speedMenu = false }) {
                                listOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 2f).forEach { value ->
                                    DropdownMenuItem({ Text("$value×") }, { ClipSession.changeSpeed(value); speedMenu = false })
                                }
                            }
                        }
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
@Composable
private fun VideoBox(fullscreen: Boolean, modifier: Modifier) {
    val context = LocalContext.current
    val activity = context as? Activity
    var controls by remember { mutableStateOf(true) }
    LaunchedEffect(controls, ClipSession.playing) {
        if (controls && ClipSession.playing) { delay(3_000); controls = false }
    }
    Box(modifier.background(Color.Black)) {
        ClipSurface(ClipSession.player, Modifier.fillMaxSize())
        Box(
            Modifier.fillMaxSize()
                .pointerInput(Unit) {
                    detectTapGestures(
                        onTap = { controls = !controls },
                        onDoubleTap = { ClipSession.seekBy(if (it.x < size.width / 2) -10_000L else 10_000L) },
                        onLongPress = { ClipSession.boost(true) },
                        onPress = { tryAwaitRelease(); ClipSession.boost(false) },
                    )
                }
                .pointerInput(fullscreen) {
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
        if (controls) {
            Row(Modifier.align(Alignment.Center), horizontalArrangement = Arrangement.spacedBy(32.dp)) {
                IconButton({ ClipSession.previous() }) { Icon(Icons.Outlined.SkipPrevious, "Précédent", tint = Color.White) }
                IconButton({ ClipSession.togglePlay() }) { Icon(if (ClipSession.playing) Icons.Outlined.Pause else Icons.Outlined.PlayArrow, "Lecture ou pause", tint = Color.White) }
                IconButton({ ClipSession.next() }) { Icon(Icons.Outlined.SkipNext, "Suivant", tint = Color.White) }
            }
            if (!fullscreen) IconButton({ ClipSession.expanded = false }, Modifier.align(Alignment.TopStart)) { Icon(Icons.Outlined.ExpandMore, "Réduire", tint = Color.White) }
            Row(Modifier.align(Alignment.BottomCenter).fillMaxWidth().background(Color.Black.copy(alpha = .5f)).padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("${durationLabel(ClipSession.position)} / ${durationLabel(ClipSession.duration)}", color = Color.White, style = MaterialTheme.typography.labelSmall)
                Slider(
                    value = ClipSession.position.toFloat().coerceIn(0f, ClipSession.duration.coerceAtLeast(1).toFloat()),
                    onValueChange = { ClipSession.seekTo(it.toLong()) },
                    valueRange = 0f..ClipSession.duration.coerceAtLeast(1).toFloat(),
                    modifier = Modifier.weight(1f).padding(horizontal = 8.dp),
                )
                IconButton({
                    activity?.requestedOrientation = if (fullscreen) ActivityInfo.SCREEN_ORIENTATION_PORTRAIT else ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                }) { Icon(if (fullscreen) Icons.Outlined.FullscreenExit else Icons.Outlined.Fullscreen, "Plein écran", tint = Color.White) }
            }
        }
    }
}

/** The clip kept playing at the bottom while browsing. */
@Composable
fun ClipMiniPlayer() {
    val item = ClipSession.current ?: return
    Row(Modifier.fillMaxWidth().clickable { ClipSession.expanded = true }, verticalAlignment = Alignment.CenterVertically) {
        ClipSurface(ClipSession.player, Modifier.size(112.dp, 63.dp))
        Column(Modifier.weight(1f).padding(horizontal = 10.dp)) {
            Text(item.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(item.artist, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall)
        }
        IconButton({ ClipSession.togglePlay() }) { Icon(if (ClipSession.playing) Icons.Outlined.Pause else Icons.Outlined.PlayArrow, "Lecture ou pause") }
        IconButton({ ClipSession.close() }) { Icon(Icons.Outlined.Close, "Fermer le clip") }
    }
}
