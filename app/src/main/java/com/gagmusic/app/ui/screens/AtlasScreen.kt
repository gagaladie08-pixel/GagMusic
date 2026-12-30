package com.gagmusic.app.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Shuffle
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.gagmusic.app.MainViewModel
import com.gagmusic.app.data.*
import com.gagmusic.app.ui.components.Artwork
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
fun AtlasScreen(tracks: List<Track>, data: LocalData, vm: MainViewModel, playlistId: String, onBack: () -> Unit) {
    val context = LocalContext.current
    val since = remember { AtlasStore.since(context) }
    val half by AtlasStore.half.collectAsState()
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var open by rememberSaveable { mutableStateOf<String?>(null) }
    val kind = AtlasKind.entries[tab]
    val genres by produceState(emptyMap<String, String>(), tracks) {
        value = withContext(Dispatchers.IO) { readGenres(context) }
    }
    val playable = remember(tracks, data.hidden) { playableTracks(tracks, data.hidden) }
    val events = vm.atlasEvents()
    // Grouping a large library is never done on the drawing thread.
    val territories by produceState<List<Territory>?>(null, playable, data.catalog, events, half, genres, kind) {
        value = withContext(Dispatchers.Default) {
            val groups = when (kind) {
                AtlasKind.ARTIST -> CatalogIndex.of(playable, data.catalog).artists.map { Triple(it.id, it.name, it.tracks) }
                AtlasKind.ALBUM -> CatalogIndex.of(playable, data.catalog).albums.map { Triple(it.id, it.name, it.tracks) }
                AtlasKind.GENRE -> playable.filter { it.id in genres }.groupBy { genres.getValue(it.id) }
                    .map { Triple(it.key, it.key, it.value) }
            }
            atlasTerritories(kind, groups, atlasExplored(events, half, since), events.groupingBy { it.trackId }.eachCount())
        }
    }
    val explored = remember(events, half) { atlasExplored(events, half, since) }
    val territory = territories?.firstOrNull { it.id == open }
    BackHandler(open != null) { open = null }

    Column(Modifier.fillMaxSize()) {
        Row(Modifier.padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton({ if (open != null) open = null else onBack() }) { Icon(Icons.Outlined.ArrowBack, "Retour") }
            Text(territory?.name ?: "Atlas Nova", style = MaterialTheme.typography.titleLarge, maxLines = 1)
        }
        if (territory == null) {
            TabRow(tab) {
                AtlasKind.entries.forEachIndexed { index, item ->
                    Tab(tab == index, { tab = index; open = null }, text = { Text(item.label) })
                }
            }
            val list = territories
            if (list == null) LinearProgressIndicator(Modifier.fillMaxWidth())
            else if (list.isEmpty()) Text(
                "Il faut au moins ${kind.minimum} titres" + if (kind == AtlasKind.GENRE) " d’un même genre renseigné." else ".",
                Modifier.padding(20.dp),
            )
            else LazyColumn(Modifier.fillMaxSize()) {
                items(list, key = { it.id }) { item ->
                    AtlasRow(
                        item.artwork, item.name,
                        "${item.explored} sur ${item.tracks.size}" + if (item.conquered) " · Conquis" else "",
                        item.conquered, kind == AtlasKind.ARTIST,
                    ) { open = item.id }
                }
            }
        } else {
            val todo = territory.tracks.filter { it.id !in explored }
            val done = territory.tracks.filter { it.id in explored }
            fun play(selected: Track?) = vm.play(territory.tracks, selected, sourcePlaylist = playlistId)
            LazyColumn(Modifier.fillMaxSize()) {
                item {
                    Column(Modifier.padding(20.dp)) {
                        Artwork(territory.artwork, territory.name, Modifier.size(96.dp), round = kind == AtlasKind.ARTIST, artist = kind == AtlasKind.ARTIST)
                        Spacer(Modifier.height(12.dp))
                        Text("${territory.explored} sur ${territory.tracks.size} explorés" + if (territory.conquered) " · Conquis" else "")
                        LinearProgressIndicator(
                            progress = { territory.explored.toFloat() / territory.tracks.size },
                            modifier = Modifier.fillMaxWidth().padding(vertical = 10.dp),
                        )
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Button({ play(null) }, Modifier.weight(1f)) { Text(if (territory.conquered) "Réécouter" else "Explorer") }
                            IconButton({ vm.play(territory.tracks, shuffled = true) }) { Icon(Icons.Outlined.Shuffle, "Lecture aléatoire") }
                        }
                    }
                }
                listOf("À découvrir" to todo, "Déjà explorés" to done).forEach { (title, section) ->
                    if (section.isNotEmpty()) item(key = title) {
                        Text("$title (${section.size})", Modifier.padding(horizontal = 20.dp, vertical = 8.dp), style = MaterialTheme.typography.titleSmall)
                    }
                    items(section, key = { it.id }) { track ->
                        val subtitle = when (kind) {
                            AtlasKind.ARTIST -> track.album
                            AtlasKind.ALBUM -> if (track.number > 0) "Piste ${track.number}" else track.artist
                            AtlasKind.GENRE -> track.artist
                        }
                        AtlasRow(track.artwork, track.title, subtitle, false, false) { play(track) }
                    }
                }
            }
        }
    }
}

@Composable
private fun AtlasRow(artwork: String?, title: String, subtitle: String, greyed: Boolean, round: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).alpha(if (greyed) .45f else 1f).padding(horizontal = 20.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Artwork(artwork, title, Modifier.size(48.dp), round = round, artist = round)
        Column(Modifier.padding(start = 12.dp)) {
            Text(title, maxLines = 1)
            Text(subtitle, maxLines = 1, style = MaterialTheme.typography.bodySmall)
        }
    }
}
