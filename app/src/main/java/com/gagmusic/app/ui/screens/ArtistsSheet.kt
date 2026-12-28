package com.gagmusic.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CutCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.gagmusic.app.data.Track
import com.gagmusic.app.ui.components.Artwork
import com.gagmusic.app.ui.components.LocalStatsInsights
import com.gagmusic.app.ui.theme.LocalUniverse

/** The artists of one song, in the order the song names them. [artists] holds id to name. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ArtistsSheet(track: Track, artists: List<Pair<String, String>>, onOpen: (String) -> Unit, onCorrect: () -> Unit, onDismiss: () -> Unit) {
    val universe = LocalUniverse.current
    val insights = LocalStatsInsights.current
    val card = CutCornerShape(topStart = 16.dp, bottomEnd = 16.dp)
    val ordered = artists.sortedBy { (_, name) -> track.artist.indexOf(name.trim(), ignoreCase = true).let { if (it < 0) Int.MAX_VALUE else it } }
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = universe.background) {
        LazyColumn(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp), contentPadding = PaddingValues(bottom = 24.dp)) {
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Artwork(track.artwork, track.title, Modifier.size(60.dp))
                    Column(Modifier.padding(start = 14.dp)) {
                        Text(track.title, style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(if (ordered.size > 1) "${ordered.size} artistes sur ce morceau" else "1 artiste sur ce morceau", style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
            items(ordered, key = { it.first }) { (id, raw) ->
                val name = raw.trim()
                Surface(onClick = { onOpen(id) }, shape = card, color = universe.accent.copy(alpha = .1f), contentColor = universe.text) {
                    Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        val photo = insights?.photo(name)
                        if (photo != null) Artwork(photo, name, Modifier.size(52.dp), artist = true)
                        else Box(Modifier.size(52.dp).clip(card).background(universe.accent.copy(alpha = .35f)), contentAlignment = Alignment.Center) {
                            Text(name.split(" ").filter { it.isNotEmpty() }.take(2).joinToString("") { it.take(1).uppercase() }, style = MaterialTheme.typography.titleMedium)
                        }
                        Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
                            Text(name, style = MaterialTheme.typography.titleMedium)
                            Text("Voir la page de l’artiste", style = MaterialTheme.typography.bodySmall, color = universe.text.copy(alpha = .6f))
                        }
                        Icon(Icons.Outlined.ChevronRight, null, tint = universe.accent)
                    }
                }
            }
            item { OutlinedButton(onCorrect, Modifier.fillMaxWidth().height(52.dp), shape = card) { Text("Corriger les participants") } }
        }
    }
}
