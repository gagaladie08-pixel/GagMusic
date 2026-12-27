@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
package com.gagmusic.app.ui.screens

import com.gagmusic.app.ui.theme.LocalUniverse
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.gagmusic.app.MainViewModel
import com.gagmusic.app.data.*
import com.gagmusic.app.enrichment.AutoLyricState
import com.gagmusic.app.enrichment.AutoLyricStatus
import com.gagmusic.app.ui.components.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun TrackMenu(track: Track, inPlaylist: Boolean, vm: MainViewModel, onDismiss: () -> Unit, onInfo: () -> Unit, onAdd: () -> Unit, onArtist: () -> Unit, onAlbum: () -> Unit, onDelete: () -> Unit, onRemove: () -> Unit, onOnlineLyrics: () -> Unit, onCatalog: () -> Unit, onCover: () -> Unit, hasLyrics: Boolean, onTranslateLyrics: () -> Unit, onEditLyrics: () -> Unit, onLyricsInfo: () -> Unit, onCorrectArtists: () -> Unit = {}, removable: Boolean = true, onFilRouge: () -> Unit = {}) {
    val context = LocalContext.current
    ModalBottomSheet(onDismissRequest = onDismiss) {
        LazyColumn(Modifier.fillMaxHeight(.78f).testTag("track_menu"), contentPadding = PaddingValues(bottom = 24.dp)) {
            item { Row(Modifier.padding(20.dp), verticalAlignment = Alignment.CenterVertically) { Artwork(track.artwork, track.title, Modifier.size(56.dp)); Spacer(Modifier.width(14.dp)); Column { Text(track.title, style = MaterialTheme.typography.titleMedium); Text(track.artist, style = MaterialTheme.typography.bodySmall) } } }
            if (track.playable) {
                item { MenuRow(
                    MenuAction("Lire ensuite", Icons.Outlined.QueueMusic, strong = true) { vm.next(listOf(track)); onDismiss() },
                    MenuAction("Playlist", Icons.Outlined.PlaylistAdd) { onDismiss(); onAdd() },
                    MenuAction("Partager", Icons.Outlined.Share) {
                        runCatching { context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType(track.mimeType.ifBlank { "audio/*" }).putExtra(Intent.EXTRA_STREAM, Uri.parse(track.id)).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), "Partager le morceau")) }.onFailure { vm.message("Aucune application de partage compatible.") }
                        onDismiss()
                    }) }
                item { MenuTitle("Paroles") }
                item { MenuRow(
                    MenuAction(if (hasLyrics) "Autres paroles" else "Rechercher", Icons.Outlined.Search, tag = "menu_search_lyrics") { onDismiss(); onOnlineLyrics() },
                    MenuAction("Modifier / importer", Icons.Outlined.EditNote, tag = "menu_edit_lyrics") { onDismiss(); onEditLyrics() }) }
                item { MenuRow(
                    MenuAction("Traduire", Icons.Outlined.Translate, tag = "menu_translate_lyrics", enabled = hasLyrics) { onDismiss(); onTranslateLyrics() },
                    MenuAction("Source et synchro", Icons.Outlined.Sync, tag = "menu_lyrics_info") { onDismiss(); onLyricsInfo() }) }
                item { MenuRow(MenuAction("Tirer un Fil Rouge", Icons.Outlined.Timeline, tag = "menu_fil_rouge", enabled = hasLyrics) { onDismiss(); onFilRouge() }) }
                item { MenuTitle("Aller à") }
                item { MenuRow(*listOfNotNull(
                    if (track.shownAlbum.isNotEmpty()) MenuAction("L’album", Icons.Outlined.Album) { onDismiss(); onAlbum() } else null,
                    MenuAction("L’artiste", Icons.Outlined.PersonOutline) { onDismiss(); onArtist() }).toTypedArray()) }
            }
            item { MenuTitle("Fiche du morceau") }
            item { MenuRow(*listOfNotNull(
                MenuAction("Informations", Icons.Outlined.Info) { onDismiss(); onInfo() },
                if (track.playable) MenuAction("Corriger les artistes", Icons.Outlined.PeopleOutline, tag = "menu_artist_credits") { onDismiss(); onCorrectArtists() } else null).toTypedArray()) }
            if (track.playable) {
                item { MenuRow(
                    MenuAction("Comparer en ligne", Icons.Outlined.ManageSearch) { onDismiss(); onCatalog() },
                    MenuAction("Chercher une pochette", Icons.Outlined.ImageSearch) { onDismiss(); onCover() }) }
                // Removing a title by hand only exists where the list holds its own ids.
                if (inPlaylist && removable) item { MenuRow(MenuAction("Retirer de cette playlist", Icons.Outlined.PlaylistRemove) { onDismiss(); onRemove() }) }
                item { HorizontalDivider(Modifier.padding(horizontal = 20.dp, vertical = 10.dp)) }
                item { MenuRow(
                    MenuAction("Cacher", Icons.Outlined.VisibilityOff) { vm.hide(listOf(track)); onDismiss() },
                    MenuAction("Effacer du téléphone", Icons.Outlined.DeleteOutline, danger = true) { onDismiss(); onDelete() }) }
            }
        }
    }
}

private class MenuAction(val label: String, val icon: androidx.compose.ui.graphics.vector.ImageVector, val tag: String = "",
                         val enabled: Boolean = true, val strong: Boolean = false, val danger: Boolean = false, val onClick: () -> Unit)

@Composable
private fun MenuTitle(label: String) = Text(label, Modifier.padding(start = 20.dp, top = 8.dp), style = MaterialTheme.typography.labelLarge, color = LocalUniverse.current.accent)

/** Tiles of equal width, in the theme's cut-corner style. */
@Composable
private fun MenuRow(vararg actions: MenuAction) {
    val universe = LocalUniverse.current
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        actions.forEach { action ->
            val content = if (action.danger) MaterialTheme.colorScheme.error else if (action.strong) universe.background else universe.text
            Surface(onClick = action.onClick, enabled = action.enabled,
                modifier = Modifier.weight(1f).heightIn(min = 68.dp).then(if (action.tag.isEmpty()) Modifier else Modifier.testTag(action.tag)),
                shape = androidx.compose.foundation.shape.CutCornerShape(topStart = 14.dp, bottomEnd = 14.dp),
                color = if (action.strong) universe.accent else universe.accent.copy(alpha = .1f),
                contentColor = if (action.enabled) content else content.copy(alpha = .35f)) {
                Column(Modifier.padding(8.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                    Icon(action.icon, null)
                    Text(action.label, style = MaterialTheme.typography.labelMedium, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                }
            }
        }
    }
}

@Composable
fun LyricsDetailsDialog(track: Track, lyrics: SavedLyrics, automatic: AutoLyricState, onDismiss: () -> Unit) {
    val lines = remember(lyrics.original, lyrics.originalTiming) { LyricTiming.decode(lyrics.original, lyrics.originalTiming) }
    AlertDialog(onDismissRequest = onDismiss, title = { Text("Source et synchronisation") }, text = {
        Column(Modifier.verticalScroll(rememberScrollState())) {
            Text(track.title, style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(12.dp))
            Text(when {
                lines.any { row -> row.words.any { it.endMs != null } } -> "Karaoké : remplissage des segments selon leurs débuts et fins natifs. Les segments peuvent être des mots ou des syllabes."
                lines.any { it.words.isNotEmpty() } -> "Karaoké : changement de couleur aux débuts natifs des segments. Sans fin fournie, aucune durée de remplissage n’est inventée."
                lines.isNotEmpty() -> "Synchronisation par ligne uniquement. Cette version n’a pas de temps de mots : elle ne permet pas un vrai remplissage karaoké mot à mot. Vous pouvez chercher une autre version dans les trois points."
                else -> "Texte non synchronisé : aucun temps de ligne ou de mot exploitable."
            }, style = MaterialTheme.typography.bodyMedium)
            Spacer(Modifier.height(12.dp))
            if (automatic.trackId == track.id) {
                if (automatic.status == AutoLyricStatus.SAVED) Text("Votre version sauvegardée a priorité ; elle n’est jamais remplacée automatiquement.", style = MaterialTheme.typography.bodySmall)
                else if (automatic.note.isNotBlank()) Text(automatic.note, style = MaterialTheme.typography.bodySmall)
                automatic.diagnostics.forEach { Text(it, style = MaterialTheme.typography.bodySmall) }
            }
            Text("Les recherches démarrent automatiquement quand Internet est disponible. Elles vérifient titre, artiste et durée, pas l’identité audio. Les paroles retenues, leur source et leurs temps natifs restent sur cet appareil pour la réouverture hors ligne. Aucune traduction automatique.", style = MaterialTheme.typography.bodySmall)
            if (lyrics.originalSource.isNotBlank()) { Spacer(Modifier.height(12.dp)); Text("Original", style = MaterialTheme.typography.labelLarge); SavedAttribution(lyrics.originalSource) }
            if (lyrics.frenchSource.isNotBlank()) { Spacer(Modifier.height(12.dp)); Text("Français", style = MaterialTheme.typography.labelLarge); SavedAttribution(lyrics.frenchSource) }
        }
    }, confirmButton = { TextButton(onDismiss) { Text("Fermer") } })
}

@Composable
fun TrackInfoDialog(track: Track, lyricsSource: String = "", onLyrics: (() -> Unit)? = null, hasLyrics: Boolean = true, onDismiss: () -> Unit) {
    AlertDialog(onDismissRequest = onDismiss, title = { Text("Informations du morceau") }, text = {
        Column(Modifier.verticalScroll(rememberScrollState())) {
            Artwork(track.artwork, track.title, Modifier.size(92.dp))
            Spacer(Modifier.height(16.dp))
            if (!hasLyrics) {
                Text("Fil Rouge : sans paroles, ce morceau est exclu des fils.", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
                Spacer(Modifier.height(10.dp))
            }
            if (onLyrics != null) {
                Text("Source des paroles", style = MaterialTheme.typography.labelMedium)
                Text(lyricsSource.lineSequence().firstOrNull().orEmpty().ifBlank { "Aucune" }, style = MaterialTheme.typography.bodyMedium)
                TextButton(onLyrics) { Text("Détails et synchronisation") }
            }
            listOf("Titre" to track.title, "Artiste" to track.artist, "Album" to track.shownAlbum.ifBlank { "Non renseigné" }, "Durée" to if (track.pending) "Durée inconnue · en attente" else durationLabel(track.durationMs), "Année musicale" to track.year.takeIf { it > 0 }?.toString().orEmpty().ifBlank { "Non renseignée" }, "Piste" to track.number.takeIf { it > 0 }?.toString().orEmpty().ifBlank { "Non renseignée" }, "Fichier" to track.fileName, "Format" to track.mimeType, "Taille" to "%.2f Mo".format(track.size / 1_000_000.0), "Ajout dans l’index Android" to java.time.Instant.ofEpochMilli(track.dateAdded).atZone(java.time.ZoneId.systemDefault()).toLocalDate().toString(), "URI locale" to track.id).forEach { (label, value) ->
                Text(label, style = MaterialTheme.typography.labelMedium); Text(value, style = MaterialTheme.typography.bodyMedium); Spacer(Modifier.height(10.dp))
            }
        }
    }, confirmButton = { TextButton(onDismiss) { Text("Fermer") } })
}

@Composable
fun AddToPlaylistDialog(tracks: List<Track>, lists: List<LocalPlaylist>, vm: MainViewModel, onDismiss: () -> Unit) {
    var selected by remember { mutableStateOf(emptySet<String>()) }
    var newName by remember { mutableStateOf("") }
    AlertDialog(onDismissRequest = onDismiss, title = { Text("Ajouter à une playlist") }, text = {
        Column {
            Text("${tracks.size} morceau(x) · nouveaux titres au début, sans doublon du même fichier.", style = MaterialTheme.typography.bodySmall)
            LazyColumn(Modifier.heightIn(max = 230.dp)) {
                // A recipe holds no files of its own: offering it here would look like it could
                // swallow the tracks, and it would then recompute them away. Only classic
                // playlists can receive a title.
                items(lists.filterNot { it.isSmart }, key = { it.id }) { playlist -> Row(Modifier.fillMaxWidth().clickable { selected = if (playlist.id in selected) selected - playlist.id else selected + playlist.id }, verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(playlist.id in selected, { selected = if (it) selected + playlist.id else selected - playlist.id }); Text(playlist.name, Modifier.weight(1f))
                } }
            }
            Spacer(Modifier.height(10.dp))
            OutlinedTextField(newName, { newName = it.take(100) }, label = { Text("Créer une classique") }, singleLine = true)
            TextButton({ vm.createPlaylist(newName, tracks); onDismiss() }, enabled = newName.isNotBlank()) { Icon(Icons.Outlined.Add, null); Text("Créer et y ajouter les morceaux") }
        }
    }, confirmButton = { TextButton({ vm.addToPlaylists(selected, tracks); onDismiss() }, enabled = selected.isNotEmpty()) { Text("Ajouter (${selected.size})") } }, dismissButton = { TextButton(onDismiss) { Text("Fermer") } })
}

@Composable
fun CreatePlaylistDialog(vm: MainViewModel, onDismiss: () -> Unit, onCreated: (LocalPlaylist, Boolean) -> Unit) {
    var name by remember { mutableStateOf("") }
    var pickTracks by remember { mutableStateOf(false) }
    AlertDialog(onDismissRequest = onDismiss, title = { Text("Créer une playlist") }, text = {
        Column {
            Text("Classique", style = MaterialTheme.typography.titleMedium)
            Text("Une liste locale, vide ou remplie par vos soins.", style = MaterialTheme.typography.bodySmall)
            Spacer(Modifier.height(12.dp)); OutlinedTextField(name, { name = it.take(100) }, label = { Text("Nom de la playlist") }, singleLine = true)
            Row(verticalAlignment = Alignment.CenterVertically) { Checkbox(pickTracks, { pickTracks = it }); Text("Choisir des morceaux après la création", style = MaterialTheme.typography.bodySmall) }
            // A smart playlist is not created and not named: it appears on its own in the
            // Playlists tab when the library has what its recipe needs. Saying this here is
            // better than a button that would ask the user to name something they cannot name.
            Text("Les playlists intelligentes apparaissent seules, avec le nom de leur recette, dès que votre bibliothèque a de quoi les remplir.", style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 8.dp))
        }
    }, confirmButton = { TextButton({ vm.createPlaylist(name) { playlist -> onDismiss(); onCreated(playlist, pickTracks) } }, enabled = name.isNotBlank()) { Text("Créer") } }, dismissButton = { TextButton(onDismiss) { Text("Annuler") } })
}

@Composable
fun TrackPickerDialog(tracks: List<Track>, playlist: LocalPlaylist, vm: MainViewModel, onDismiss: () -> Unit) {
    var query by remember { mutableStateOf("") }
    var chosen by remember { mutableStateOf(emptySet<String>()) }
    val filtered = searchTracks(tracks, query)
    AlertDialog(onDismissRequest = onDismiss, title = { Text("Ajouter à ${playlist.name}") }, text = {
        Column {
            OutlinedTextField(query, { query = it }, label = { Text("Rechercher") }, singleLine = true)
            LazyColumn(Modifier.heightIn(min = 120.dp, max = 360.dp)) {
                items(filtered, key = { it.id }) { track ->
                    val exists = track.id in playlist.trackIds
                    Row(Modifier.fillMaxWidth().clickable(enabled = !exists) { chosen = if (track.id in chosen) chosen - track.id else chosen + track.id }, verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(track.id in chosen || exists, { checked -> chosen = if (checked) chosen + track.id else chosen - track.id }, enabled = !exists)
                        Column(Modifier.weight(1f)) { Text(track.title, maxLines = 1); Text(if (exists) "Déjà présent" else track.artist, style = MaterialTheme.typography.bodySmall, maxLines = 1) }
                    }
                }
            }
        }
    }, confirmButton = { TextButton({ vm.addToPlaylists(setOf(playlist.id), tracks.filter { it.id in chosen }); onDismiss() }, enabled = chosen.isNotEmpty()) { Text("Ajouter (${chosen.size})") } }, dismissButton = { TextButton(onDismiss) { Text("Annuler") } })
}

