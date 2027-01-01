package com.gagmusic.app.ui.screens

import android.app.Activity
import android.os.Build
import android.provider.MediaStore
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.gagmusic.app.clips.ClipItem
import com.gagmusic.app.clips.ClipSession
import com.gagmusic.app.clips.ClipStill
import com.gagmusic.app.clips.shareVideos
import com.gagmusic.app.data.ClipStore
import com.gagmusic.app.data.Video
import com.gagmusic.app.data.VideoFolder
import com.gagmusic.app.data.durationLabel
import com.gagmusic.app.data.videoFolders
import com.gagmusic.app.ui.components.EmptyState

/** GagTube's Vidéo tab: the phone's videos that are not clips, by folder. A long press selects several. */
@Composable
internal fun TubeVideos(
    videos: List<Video>,
    opened: String?,
    onOpen: (String?) -> Unit,
    onBeforePlay: () -> Unit,
    onClips: (Set<Long>) -> Unit,
    onDeleted: () -> Unit,
) {
    val folders = remember(videos) { videoFolders(videos) }
    val folder = folders.firstOrNull { it.path == opened }
    if (folder == null) {
        if (folders.isEmpty()) EmptyState("Rien ici", "Aucune vidéo à afficher.", Icons.Outlined.OndemandVideo)
        else LazyVerticalGrid(GridCells.Fixed(2), Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 16.dp, top = 12.dp, end = 16.dp, bottom = 24.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            items(folders, key = { it.path }) { entry -> FolderCard(entry) { onOpen(entry.path) } }
        }
    } else FolderPage(folder, { onOpen(null) }, onBeforePlay, onClips, onDeleted)
}

@Composable
private fun FolderCard(folder: VideoFolder, onClick: () -> Unit) {
    Column(Modifier.clickable(onClick = onClick)) {
        ClipStill(folder.videos.first().id, Modifier.fillMaxWidth().aspectRatio(16f / 9f))
        Text(folder.name, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleSmall)
        Text(if (folder.videos.size == 1) "1 vidéo" else "${folder.videos.size} vidéos", style = MaterialTheme.typography.bodySmall)
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FolderPage(
    folder: VideoFolder,
    onBack: () -> Unit,
    onBeforePlay: () -> Unit,
    onClips: (Set<Long>) -> Unit,
    onDeleted: () -> Unit,
) {
    val context = LocalContext.current
    var chosen by remember(folder.path) { mutableStateOf(emptySet<Long>()) }
    // A video that left the folder is no longer selected.
    val selected = chosen.intersect(folder.videos.mapTo(HashSet()) { it.id })
    var deleting by remember { mutableStateOf(emptySet<Long>()) }
    val delete = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            if (ClipSession.current?.id in deleting) ClipSession.close()
            chosen = emptySet()
            onDeleted()
        }
        deleting = emptySet()
    }

    BackHandler { if (selected.isEmpty()) onBack() else chosen = emptySet() }

    fun play(queue: List<Video>, start: Video) {
        onBeforePlay()
        // A blank statsArtist: these are not listens.
        ClipSession.start(context, queue.map { ClipItem(it.id, it.name.substringBeforeLast('.'), folder.name, statsArtist = "", statsTitle = "", plain = true) },
            queue.indexOfFirst { it.id == start.id }.coerceAtLeast(0))
    }
    // Android asks the user to confirm. Before Android 11 there is no such request, so it is not offered.
    fun remove(ids: Set<Long>) {
        if (Build.VERSION.SDK_INT < 30 || ids.isEmpty()) return
        deleting = ids
        runCatching {
            val request = MediaStore.createDeleteRequest(context.contentResolver, ids.map(ClipStore::uri))
            delete.launch(IntentSenderRequest.Builder(request.intentSender).build())
        }.onFailure {
            deleting = emptySet()
            Toast.makeText(context, "Suppression impossible. Essayez avec moins de vidéos.", Toast.LENGTH_LONG).show()
        }
    }

    Column(Modifier.fillMaxSize()) {
        if (selected.isEmpty()) Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onBack) { Icon(Icons.Outlined.ArrowBack, "Retour aux dossiers") }
            Text(folder.name, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleMedium)
        } else Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("${selected.size} choisie(s)", Modifier.weight(1f))
            IconButton({ chosen = folder.videos.mapTo(HashSet()) { it.id } }) { Icon(Icons.Outlined.SelectAll, "Tout sélectionner") }
            IconButton({ onClips(selected); chosen = emptySet() }) { Icon(Icons.Outlined.MusicVideo, "Ce sont des clips") }
            IconButton({ shareVideos(context, folder.videos.map { it.id }.filter { it in selected }) }) { Icon(Icons.Outlined.Share, "Partager") }
            if (Build.VERSION.SDK_INT >= 30) IconButton({ remove(selected) }) { Icon(Icons.Outlined.Delete, "Supprimer") }
            IconButton({ chosen = emptySet() }) { Icon(Icons.Outlined.Close, "Annuler la sélection") }
        }
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
            items(folder.videos, key = { it.id }) { video ->
                val picked = video.id in selected
                fun toggle() { chosen = if (picked) selected - video.id else selected + video.id }
                Row(
                    Modifier.fillMaxWidth()
                        .background(if (picked) MaterialTheme.colorScheme.primary.copy(alpha = .22f) else Color.Transparent)
                        .combinedClickable(onLongClick = ::toggle, onClick = { if (selected.isEmpty()) play(folder.videos, video) else toggle() })
                        .padding(start = 16.dp, top = 6.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    ClipStill(video.id, Modifier.size(96.dp, 54.dp))
                    Column(Modifier.weight(1f).padding(start = 12.dp)) {
                        Text(video.name.substringBeforeLast('.'), maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text(durationLabel(video.durationMs), style = MaterialTheme.typography.labelSmall)
                    }
                    var menu by remember { mutableStateOf(false) }
                    Box {
                        IconButton({ menu = true }) { Icon(Icons.Outlined.MoreVert, "Options : ${video.name}") }
                        DropdownMenu(menu, { menu = false }) {
                            DropdownMenuItem({ Text("C’est un clip") }, { menu = false; onClips(setOf(video.id)) })
                            DropdownMenuItem({ Text("Partager") }, { menu = false; shareVideos(context, listOf(video.id)) })
                            if (Build.VERSION.SDK_INT >= 30) DropdownMenuItem({ Text("Supprimer du téléphone") }, { menu = false; remove(setOf(video.id)) })
                        }
                    }
                }
            }
        }
    }
}
