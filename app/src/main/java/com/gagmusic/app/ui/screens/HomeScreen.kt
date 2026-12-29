package com.gagmusic.app.ui.screens

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.unit.dp
import com.gagmusic.app.ui.rememberKeptListState
import com.gagmusic.app.MainViewModel
import com.gagmusic.app.data.*
import com.gagmusic.app.ui.components.*
import com.gagmusic.app.ui.theme.LocalUniverse
import java.time.LocalDate
import com.gagmusic.app.ui.mostPlayed
import com.gagmusic.app.ui.HomeSection
import com.gagmusic.app.ui.HomeLayout
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers
import java.time.ZoneId
import android.content.Context
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.platform.LocalContext
import androidx.compose.runtime.produceState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.ExperimentalFoundationApi

@Composable
fun HomeScreen(tracks: List<Track>, data: LocalData, vm: MainViewModel, onStats: () -> Unit = {}, onLibrary: () -> Unit, onFavorites: () -> Unit, onHistory: () -> Unit, onPlaylist: (String) -> Unit, onTrackMenu: (Track) -> Unit = {}) {
    val added = remember(tracks) { tracks.sortedByDescending { it.dateAdded }.take(40) }
    val favorites = remember(tracks, data.favorites) { tracks.filter { it.id in data.favorites } }
    val byId = remember(tracks) { tracks.associateBy { it.id } }
    val recent = remember(tracks, data.events) { data.events.filter { inLocalDayWindow(it, 3) }.mapNotNull { byId[it.trackId] }.distinctBy { it.id }.take(40) }
    // The very last validated listen, however old: what "resume" offers when nothing is queued.
    val lastHeard = remember(tracks, data.events) { data.events.sortedByDescending { it.at }.firstNotNullOfOrNull { byId[it.trackId] } }
    val top = remember(tracks, data.events) { mostPlayed(tracks, data.events) }
    // Forgotten artists walk the whole history: computed away from the drawing thread.
    val forgotten by produceState(emptyList<List<Track>>(), tracks, data.events, data.catalog) {
        value = withContext(Dispatchers.Default) { forgottenArtists(tracks, data.events, LocalDate.now(), ZoneId.systemDefault(), data.catalog).take(12) }
    }
    // Read from the published view, never computed while drawing. A pinned recipe that no
    // longer holds anything leaves this list at the same moment it leaves the playlists tab.
    val smartView by vm.smartView.collectAsStateWithLifecycle()
    val pinnedCards = remember(smartView) { smartView.cards.filter { it.pinned } }
    val pinned = remember(data.playlists) { data.playlists.filter { it.pinnedAt != null && !it.isSmart }.sortedByDescending { it.pinnedAt } }

    val preferences = LocalContext.current.getSharedPreferences("home_layout", Context.MODE_PRIVATE)
    var layout by remember { mutableStateOf(HomeLayout.decode(preferences.getString("order", null), preferences.getString("hidden", null))) }
    var customizing by remember { mutableStateOf(false) }
    fun save(next: HomeLayout) {
        layout = next
        preferences.edit().putString("order", next.encodedOrder()).putString("hidden", next.encodedHidden()).apply()
    }

    LazyColumn(Modifier.fillMaxSize().testTag("home_list"), state = rememberKeptListState("home"), contentPadding = PaddingValues(top = 8.dp, bottom = 22.dp)) {
        if (tracks.isEmpty()) item(key = "empty") { EmptyState("Aucun morceau local", "Copiez votre musique sur le téléphone, puis revenez ici. Les fichiers de 60 secondes ou plus sont admis.") }
        layout.visible().forEach { section ->
            when (section) {
                HomeSection.RESUME -> item(key = section.name) { ResumeCard(byId, lastHeard, recent, vm) }
                HomeSection.LIBRARY -> if (tracks.isNotEmpty()) item(key = section.name) { LibraryLine(tracks, vm, onLibrary) }
                HomeSection.RECENT -> {
                    item(key = "recent-header") { SectionHeader("Écoutes récentes", "Les 3 derniers jours · écoutes validées", "Historique", onHistory) }
                    if (recent.isEmpty()) item(key = "recent-empty") { Notice("Une écoute apparaît après la durée choisie dans les Réglages.") }
                    else item(key = section.name) { TrackCarousel(recent, vm, onTrackMenu) }
                }
                HomeSection.MIXES -> {
                    item(key = "mixes-header") { SectionHeader("Mixes", "À partir de votre musique") }
                    item(key = section.name) { Mixes(favorites, top, vm, onFavorites) }
                }
                HomeSection.PINNED -> if (pinned.isNotEmpty() || pinnedCards.isNotEmpty()) {
                    item(key = "pinned-header") { SectionHeader("Éléments épinglés", "Vos playlists à portée de main") }
                    item(key = section.name) {
                        LazyRow(contentPadding = PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            items(pinnedCards, key = { "recipe:${it.recipe.name}" }) { card ->
                                CoverTile(card.tracks.firstOrNull()?.artwork, card.title, "${card.tracks.size} titres · intelligente") {
                                    onPlaylist(card.rowId ?: vm.ensureSmartPlaylist(card.recipe).id)
                                }
                            }
                            items(pinned, key = { it.id }) { list ->
                                val cover = list.cover ?: list.trackIds.firstNotNullOfOrNull { byId[it] }?.artwork
                                CoverTile(cover, list.name, "${list.trackIds.count { it in byId }} morceaux") { onPlaylist(list.id) }
                            }
                        }
                    }
                }
                HomeSection.ADDED -> if (added.isNotEmpty()) {
                    item(key = "added-header") { SectionHeader("Ajoutés récemment", "Votre musique, juste arrivée", "Tout voir", onLibrary) }
                    item(key = section.name) { TrackCarousel(added, vm, onTrackMenu) }
                }
                // Same card as the Stats tab; a cover from the local library stands in when Nova has no portrait.
                HomeSection.ARTIST -> item(key = section.name) {
                    com.novastats.app.ui.screens.ArtistOfTheWeekCard(onOpenCharts = onStats, fallbackImage = { name ->
                        tracks.firstOrNull { it.artist.equals(name, ignoreCase = true) }?.artwork
                    }, height = 150.dp)
                }
                HomeSection.REDISCOVER -> if (forgotten.isNotEmpty()) {
                    item(key = "rediscover-header") { SectionHeader("À redécouvrir", "Des artistes que vous n’écoutez plus depuis un moment") }
                    item(key = section.name) {
                        LazyRow(contentPadding = PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            items(forgotten, key = { it.first().id }) { titles ->
                                CoverTile(titles.first().artwork, titles.first().artist, "${titles.size} titre(s)") { vm.play(titles, titles.first()) }
                            }
                        }
                    }
                }
            }
        }
        item(key = "customize") {
            Box(Modifier.fillMaxWidth().padding(top = 18.dp), contentAlignment = Alignment.Center) {
                TextButton({ customizing = true }, Modifier.testTag("home_customize")) {
                    Icon(Icons.Outlined.Tune, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)); Text("Personnaliser l’Accueil")
                }
            }
        }
    }
    if (customizing) CustomizeHome(layout, ::save) { customizing = false }
}

/** Collects playback on its own, so position ticks redraw this card and nothing else. */
@Composable
private fun ResumeCard(byId: Map<String, Track>, lastHeard: Track?, recent: List<Track>, vm: MainViewModel) {
    val playback by vm.playback.collectAsStateWithLifecycle()
    val theme = LocalUniverse.current
    val queued = playback.currentId?.let { byId[it] }
    val track = queued ?: lastHeard ?: return
    val action = {
        if (queued != null) vm.toggle()
        else vm.play(if (recent.any { it.id == track.id }) recent else listOf(track), track)
    }
    GagCard(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 6.dp).testTag("home_resume").clickable(onClick = action)) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Artwork(track.artwork, track.title, Modifier.size(64.dp))
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(if (queued != null && playback.playing) "EN LECTURE" else "REPRENDRE L’ÉCOUTE", style = MaterialTheme.typography.labelMedium, color = theme.accent)
                Text(track.title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(track.artist, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (queued != null && playback.duration > 0) {
                    Spacer(Modifier.height(6.dp))
                    LinearProgressIndicator(progress = { (playback.position.toFloat() / playback.duration).coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth())
                }
            }
            IconButton(onClick = action) {
                if (queued != null && playback.playing) Icon(Icons.Outlined.Pause, "Mettre en pause", tint = theme.primary)
                else Icon(Icons.Outlined.PlayArrow, "Reprendre", tint = theme.primary)
            }
        }
    }
}

@Composable
private fun LibraryLine(tracks: List<Track>, vm: MainViewModel, onLibrary: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).clickable(onClick = onLibrary)) {
            Text("${tracks.size} morceaux", style = MaterialTheme.typography.titleMedium)
            Text(totalDurationLabel(tracks.sumOf { it.durationMs }), style = MaterialTheme.typography.bodySmall)
        }
        Button(onClick = { vm.play(tracks, shuffled = true) }) {
            Icon(Icons.Outlined.Shuffle, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)); Text("Aléatoire")
        }
    }
}

@Composable
private fun Mixes(favorites: List<Track>, top: List<Track>, vm: MainViewModel, onFavorites: () -> Unit) {
    val theme = LocalUniverse.current
    LazyRow(contentPadding = PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            MixCard("Vos favoris", if (favorites.isEmpty()) "Touchez le cœur d’un morceau pour l’ajouter" else "${favorites.size} morceaux",
                Icons.Outlined.FavoriteBorder, onFavorites, if (favorites.isEmpty()) null else ({ vm.play(favorites) }))
        }
        item {
            MixCard("Vos plus écoutés", if (top.isEmpty()) "Apparaît après vos premières écoutes" else "${top.size} titres",
                Icons.Outlined.TrendingUp, { if (top.isNotEmpty()) vm.play(top) }, if (top.isEmpty()) null else ({ vm.play(top) }))
        }
        // The place kept for the DJ-style mixes, to be designed separately.
        item {
            GagCard(Modifier.width(164.dp).testTag("home_dj_placeholder")) {
                Column(Modifier.padding(16.dp).height(132.dp)) {
                    GagIcon(Icons.Outlined.GraphicEq, tint = theme.accent)
                    Spacer(Modifier.height(12.dp)); Text("Mix DJ", style = MaterialTheme.typography.titleMedium)
                    Text("Bientôt disponible", style = MaterialTheme.typography.bodySmall)
                }
            }
        }
    }
}

@Composable
private fun MixCard(title: String, subtitle: String, icon: androidx.compose.ui.graphics.vector.ImageVector, onOpen: () -> Unit, onPlay: (() -> Unit)?) {
    val theme = LocalUniverse.current
    GagCard(Modifier.width(164.dp).clickable(onClick = onOpen)) {
        Column(Modifier.padding(16.dp).height(132.dp)) {
            GagIcon(icon, tint = theme.primary)
            Spacer(Modifier.height(12.dp)); Text(title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, maxLines = 2)
            Spacer(Modifier.weight(1f))
            if (onPlay != null) Text("Lire →", Modifier.clickable(onClick = onPlay), color = theme.primary, style = MaterialTheme.typography.labelLarge)
        }
    }
}

@Composable
private fun CoverTile(artwork: String?, title: String, subtitle: String, onClick: () -> Unit) {
    Column(Modifier.width(132.dp).clickable(onClick = onClick)) {
        Artwork(artwork, title, Modifier.fillMaxWidth().aspectRatio(1f))
        Spacer(Modifier.height(8.dp))
        Text(title, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
        Text(subtitle, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun CustomizeHome(layout: HomeLayout, onChange: (HomeLayout) -> Unit, onDismiss: () -> Unit) {
    AlertDialog(onDismissRequest = onDismiss, title = { Text("Personnaliser l’Accueil") }, text = {
        Column(Modifier.verticalScroll(rememberScrollState())) {
            layout.order.forEachIndexed { index, section ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(section !in layout.hidden, { onChange(layout.toggle(section)) })
                    Text(section.label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                    IconButton({ onChange(layout.move(section, -1)) }, enabled = index > 0) { Icon(Icons.Outlined.KeyboardArrowUp, "Monter ${section.label}") }
                    IconButton({ onChange(layout.move(section, 1)) }, enabled = index < layout.order.lastIndex) { Icon(Icons.Outlined.KeyboardArrowDown, "Descendre ${section.label}") }
                }
            }
        }
    }, confirmButton = { TextButton(onDismiss) { Text("Fermer") } }, dismissButton = { TextButton({ onChange(HomeLayout()) }) { Text("Par défaut") } })
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun TrackCarousel(tracks: List<Track>, vm: MainViewModel, onMenu: (Track) -> Unit) {
    LazyRow(state = rememberKeptListState("home_row:${tracks.firstOrNull()?.id}"), contentPadding = PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        items(tracks, key = { it.id }) { track ->
            Column(Modifier.width(142.dp).combinedClickable(onClick = { vm.play(tracks, track) }, onLongClick = { onMenu(track) })) {
                Artwork(track.artwork, track.title, Modifier.fillMaxWidth().aspectRatio(1f))
                Spacer(Modifier.height(9.dp))
                Text(track.title, modifier = Modifier.titleMarquee(), style = MaterialTheme.typography.titleSmall, maxLines = 1)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    LyricBadge(track.id)
                    Text(track.artist, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}
