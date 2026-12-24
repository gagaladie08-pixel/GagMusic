package com.gagmusic.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.gagmusic.app.MainViewModel
import com.gagmusic.app.data.*
import com.gagmusic.app.enrichment.AutoLyricState
import com.gagmusic.app.playback.PlayerPrefs
import com.gagmusic.app.ui.components.*
import com.gagmusic.app.ui.theme.LocalUniverse

/** The full player's actions: eight tiles, then two rows. Rarer actions stay one tap further. */
@Composable
@OptIn(ExperimentalMaterial3Api::class)
fun PlayerSheet(
    track: Track, artists: List<String>, favorite: Boolean, hasLyrics: Boolean, canSync: Boolean,
    onDismiss: () -> Unit, onFavorite: () -> Unit, onPlaylist: () -> Unit, onArtist: () -> Unit, onAlbum: () -> Unit,
    onTranslate: () -> Unit, onSearch: () -> Unit, onSync: () -> Unit, onEdit: (String, String) -> Unit,
    onInfo: () -> Unit, onMore: () -> Unit,
) {
    val context = LocalContext.current
    val prefs = remember { PlayerPrefs(context) }
    val universe = LocalUniverse.current
    val insights = LocalStatsInsights.current
    var timer by remember { mutableStateOf(false) }
    var equalizer by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf(false) }
    var sleep by remember { mutableLongStateOf(prefs.sleepUntil) }
    var preset by remember { mutableIntStateOf(prefs.equalizer) }
    val names = remember(equalizer) { prefs.equalizerNames }
    fun go(action: () -> Unit) { onDismiss(); action() }
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = universe.surface) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 18.dp).padding(bottom = 24.dp).testTag("player_sheet"),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Artwork(track.artwork, track.title, Modifier.size(76.dp))
                Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
                    Text(track.title, Modifier.titleMarquee(), style = MaterialTheme.typography.titleLarge, maxLines = 1)
                    Text(track.artist, style = MaterialTheme.typography.bodyMedium, maxLines = 1)
                }
                IconButton(onFavorite) {
                    Icon(if (favorite) Icons.Outlined.Favorite else Icons.Outlined.FavoriteBorder, "Favori", tint = universe.accent)
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Tile("Playlist", { go(onPlaylist) }) { TileIcon(Icons.Outlined.PlaylistAdd) }
                Tile(if (artists.size > 1) "Artistes" else "Artiste", { go(onArtist) }) {
                    Row(Modifier.height(48.dp), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                        val main = artists.firstOrNull() ?: track.artist
                        Artwork(insights?.photo(main), main, Modifier.size(if (artists.size > 1) 36.dp else 48.dp, 48.dp), artist = true)
                        if (artists.size > 1) Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            artists.drop(1).take(2).forEach { Artwork(insights?.photo(it), it, Modifier.size(20.dp, 23.dp), artist = true) }
                        }
                    }
                }
                Tile("Album", { go(onAlbum) }, track.shownAlbum.isNotEmpty()) { Artwork(track.artwork, track.shownAlbum, Modifier.size(48.dp)) }
                Tile(sleepLabel(sleep), { timer = true }) { TileIcon(Icons.Outlined.Bedtime) }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Tile("Traduire", { go(onTranslate) }, hasLyrics) { TileIcon(Icons.Outlined.Translate) }
                Tile("Chercher", { go(onSearch) }) { TileIcon(Icons.Outlined.Search) }
                Tile("Synchro", { go(onSync) }, canSync) { TileIcon(Icons.Outlined.History) }
                Tile("Modifier", { editing = true }) { TileIcon(Icons.Outlined.Edit) }
            }
            Column(Modifier.clip(RoundedCornerShape(24.dp)).background(universe.accent.copy(alpha = .08f))) {
                Line(Icons.Outlined.Tune, "Égaliseur", names.getOrNull(preset) ?: "Désactivé") { equalizer = true }
                Line(Icons.Outlined.Info, "Informations du morceau", "Fichier et source des paroles") { go(onInfo) }
                Line(Icons.Outlined.MoreHoriz, "Plus d’actions", "Partager, masquer, paroles à coller…") { go(onMore) }
            }
        }
    }
    if (timer) Choices("Minuteur", listOf(0L to "Désactivé", 15L to "15 minutes", 30L to "30 minutes", 60L to "1 heure", -1L to "Fin du morceau"), { timer = false }) { minutes ->
        sleep = if (minutes > 0) System.currentTimeMillis() + minutes * 60_000 else minutes
        prefs.sleepUntil = sleep
    }
    if (equalizer) Choices("Égaliseur", listOf(-1 to "Désactivé") + names.mapIndexed { i, n -> i to n }, { equalizer = false }) {
        preset = it; prefs.equalizer = it
    }
    if (editing) {
        var title by remember { mutableStateOf(track.title) }
        var artist by remember { mutableStateOf(track.artist) }
        AlertDialog(onDismissRequest = { editing = false }, title = { Text("Modifier") }, text = {
            Column {
                OutlinedTextField(title, { title = it.take(200) }, label = { Text("Titre") })
                OutlinedTextField(artist, { artist = it.take(200) }, label = { Text("Artiste") })
                Text("Seulement dans GagMusic. Le fichier ne change pas.", style = MaterialTheme.typography.bodySmall)
                TextButton({ editing = false; onEdit("", "") }) { Text("Revenir aux noms du fichier") }
            }
        }, confirmButton = { TextButton({ editing = false; onEdit(title, artist) }, enabled = title.isNotBlank()) { Text("Enregistrer") } },
            dismissButton = { TextButton({ editing = false }) { Text("Annuler") } })
    }
}

private fun sleepLabel(until: Long): String = when {
    until == -1L -> "Fin titre"
    until > System.currentTimeMillis() -> "${(until - System.currentTimeMillis() + 59_999) / 60_000} min"
    else -> "Minuteur"
}

@Composable
private fun TileIcon(icon: ImageVector) = Icon(icon, null, Modifier.size(34.dp), tint = LocalUniverse.current.accent)

@Composable
private fun RowScope.Tile(label: String, onClick: () -> Unit, enabled: Boolean = true, picture: @Composable () -> Unit) {
    val universe = LocalUniverse.current
    Column(Modifier.weight(1f).alpha(if (enabled) 1f else .35f).clip(RoundedCornerShape(22.dp))
        .background(Brush.verticalGradient(listOf(universe.accent.copy(alpha = .17f), universe.accent.copy(alpha = .06f))))
        .clickable(enabled = enabled, onClick = onClick).padding(vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Box(Modifier.height(48.dp), contentAlignment = Alignment.Center) { picture() }
        Text(label, style = MaterialTheme.typography.labelMedium, maxLines = 1)
    }
}

@Composable
private fun Line(icon: ImageVector, label: String, detail: String, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, tint = LocalUniverse.current.accent)
        Column(Modifier.weight(1f).padding(start = 14.dp)) {
            Text(label, style = MaterialTheme.typography.titleSmall)
            Text(detail, style = MaterialTheme.typography.labelSmall, maxLines = 1)
        }
        Icon(Icons.Outlined.ChevronRight, null)
    }
}

@Composable
private fun <T> Choices(title: String, options: List<Pair<T, String>>, onDismiss: () -> Unit, onPick: (T) -> Unit) {
    AlertDialog(onDismissRequest = onDismiss, title = { Text(title) }, text = {
        Column(Modifier.verticalScroll(rememberScrollState())) {
            options.forEach { (value, label) -> TextButton({ onPick(value); onDismiss() }, Modifier.fillMaxWidth()) { Text(label) } }
        }
    }, confirmButton = { TextButton(onDismiss) { Text("Fermer") } })
}

/** Only the lyrics, live, and the three correction buttons. */
@Composable
fun SyncScreen(track: Track, lyrics: SavedLyrics, automatic: AutoLyricState, vm: MainViewModel, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val prefs = remember { PlayerPrefs(context) }
    val universe = LocalUniverse.current
    val playback by vm.playback.collectAsStateWithLifecycle()
    var delay by remember(track.id) { mutableLongStateOf(prefs.delay(track.id)) }
    fun change(value: Long) { delay = value; prefs.setDelay(track.id, value) }
    val timed = remember(lyrics.original, lyrics.originalTiming) { LyricTiming.decode(lyrics.original, lyrics.originalTiming) }
    val position = playback.position - delay
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(Modifier.fillMaxSize().background(universe.background)
            .background(Brush.verticalGradient(listOf(universe.accent.copy(alpha = .25f), universe.background)))
            .padding(20.dp).testTag("sync_screen"), horizontalAlignment = Alignment.CenterHorizontally) {
            LyricsBody(track.id, lyrics.original, timed, LrcParser.activeIndex(timed, position), position, playback.playing,
                automatic, Modifier.weight(1f)) { vm.seek(it + delay) }
            val tenths = kotlin.math.abs(delay) / 100
            Box(Modifier.padding(16.dp).size(150.dp).clip(CircleShape).background(universe.accent.copy(alpha = .12f)), contentAlignment = Alignment.Center) {
                CircularProgressIndicator({ (tenths % 100) / 100f }, Modifier.fillMaxSize(), color = universe.accent, strokeWidth = 4.dp)
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("${if (delay > 0) "+" else if (delay < 0) "−" else ""}${tenths / 10},${tenths % 10} s", style = MaterialTheme.typography.headlineMedium)
                    Text("décalage", style = MaterialTheme.typography.labelMedium)
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
                Round("−0,5", "Plus tôt", 68) { change(delay - 500) }
                Round("↺", "Comme avant", 80) { change(0) }
                Round("+0,5", "Plus tard", 68) { change(delay + 500) }
            }
            TextButton(onDismiss, Modifier.padding(top = 10.dp)) { Text("Terminer", color = universe.accent) }
        }
    }
}

@Composable
private fun Round(symbol: String, label: String, size: Int, onClick: () -> Unit) {
    val universe = LocalUniverse.current
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(size.dp).clip(CircleShape).background(universe.accent.copy(alpha = if (size > 70) .5f else .18f))
            .clickable(onClickLabel = label, onClick = onClick), contentAlignment = Alignment.Center) {
            Text(symbol, style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
        }
        Text(label, Modifier.padding(top = 6.dp), style = MaterialTheme.typography.labelMedium)
    }
}
