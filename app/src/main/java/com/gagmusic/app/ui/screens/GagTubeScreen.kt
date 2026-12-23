package com.gagmusic.app.ui.screens

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.os.Build
import android.util.Size
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.gagmusic.app.clips.ClipPlayerActivity
import com.gagmusic.app.data.*
import com.gagmusic.app.ui.components.EmptyState
import com.gagmusic.app.ui.components.PageTitle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val videoPermission: String
    get() = if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_VIDEO else Manifest.permission.READ_EXTERNAL_STORAGE

private fun canReadVideos(context: Context): Boolean {
    fun granted(permission: String) = ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED
    // Android 14 also lets the user share only some videos.
    return granted(videoPermission) || (Build.VERSION.SDK_INT >= 34 && granted(Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED))
}

/** The music videos already on the phone. */
@Composable
fun GagTubeScreen(tracks: List<Track>, onBeforePlay: () -> Unit) {
    val context = LocalContext.current
    val store = remember { ClipStore(context.applicationContext) }
    val scope = rememberCoroutineScope()
    var allowed by remember { mutableStateOf(canReadVideos(context)) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { allowed = canReadVideos(context) }
    var videos by remember { mutableStateOf<List<Video>?>(null) }
    var choices by remember { mutableStateOf(store.choices()) }
    var shown by rememberSaveable { mutableStateOf(ClipKind.CLIP) }
    var query by rememberSaveable { mutableStateOf("") }

    // Also runs on coming back from Android's settings or after adding a video.
    LifecycleResumeEffect(Unit) {
        allowed = canReadVideos(context)
        val job = if (allowed) scope.launch {
            videos = withContext(Dispatchers.IO) { runCatching { store.videos() }.getOrDefault(emptyList()) }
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

    val known = remember(tracks) { ClipRules.knownNames(tracks.map { it.artist }, tracks.map { it.title }) }
    val sorted by produceState<Map<ClipKind, List<Video>>?>(null, videos, known, choices) {
        val list = videos ?: return@produceState
        value = withContext(Dispatchers.Default) { list.groupBy { ClipRules.classify(it, known, choices[it.id]) } }
    }
    val groups = sorted
    if (groups == null) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        return
    }
    val visible = groups[shown].orEmpty().filter { query.isBlank() || ClipRules.normalize(query) in ClipRules.normalize(it.name) }

    fun choose(video: Video, isClip: Boolean) {
        store.choose(video.id, isClip)
        choices = store.choices()
    }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
        item { PageTitle("GagTube", "Les clips de votre téléphone") {} }
        item {
            Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(ClipKind.CLIP to "Clips", ClipKind.TO_CHECK to "À vérifier", ClipKind.IGNORED to "Ignorées").forEach { (kind, label) ->
                    FilterChip(selected = shown == kind, onClick = { shown = kind }, label = { Text("$label (${groups[kind].orEmpty().size})") })
                }
            }
        }
        item {
            OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp),
                label = { Text("Rechercher") }, singleLine = true, leadingIcon = { Icon(Icons.Outlined.Search, null) })
        }
        if (visible.isEmpty()) item {
            val message = when {
                query.isNotBlank() -> "Essayez un autre nom."
                shown == ClipKind.CLIP -> "Regardez dans « À vérifier » et « Ignorées » pour ajouter vos clips."
                else -> "Aucune vidéo dans cette liste."
            }
            EmptyState("Rien ici", message, Icons.Outlined.OndemandVideo)
        }
        items(visible, key = { it.id }) { video ->
            val title = ClipRules.displayName(video.name)
            ListItem(
                leadingContent = { ClipThumbnail(video.id) },
                headlineContent = { Text(title, maxLines = 2, overflow = TextOverflow.Ellipsis) },
                supportingContent = { Text("${durationLabel(video.durationMs)} · ${video.folder.substringAfterLast('/')}", maxLines = 1) },
                trailingContent = {
                    Row {
                        if (shown != ClipKind.CLIP) IconButton({ choose(video, true) }) { Icon(Icons.Outlined.Check, "C’est un clip : $title") }
                        if (shown != ClipKind.IGNORED) IconButton({ choose(video, false) }) { Icon(Icons.Outlined.Close, "Pas un clip : $title") }
                    }
                },
                colors = ListItemDefaults.colors(containerColor = androidx.compose.ui.graphics.Color.Transparent),
                modifier = Modifier.clickable {
                    onBeforePlay()
                    context.startActivity(ClipPlayerActivity.intent(context, visible.map { it.id }, visible.indexOf(video)))
                },
            )
        }
    }
}

@Composable
private fun ClipThumbnail(id: Long) {
    val context = LocalContext.current
    val image by produceState<Bitmap?>(null, id) {
        if (Build.VERSION.SDK_INT >= 29) value = withContext(Dispatchers.IO) {
            runCatching { context.contentResolver.loadThumbnail(ClipStore.uri(id), Size(320, 180), null) }.getOrNull()
        }
    }
    Box(Modifier.size(96.dp, 54.dp).clip(RoundedCornerShape(8.dp)), contentAlignment = Alignment.Center) {
        image?.let { Image(it.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
            ?: Icon(Icons.Outlined.OndemandVideo, null)
    }
}
