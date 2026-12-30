package com.gagmusic.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.gagmusic.app.ui.theme.LocalUniverse

/** What the top of a playlist page shows. [arts] are the covers to melt together, main one first. */
class PlaylistHeroData(val name: String, val arts: List<String>, val count: String, val renewal: String?, val onKeepCopy: (() -> Unit)?)

/** The covers dissolve into one another: no tiles, no edges, one shared tint. */
@Composable
private fun BlendedCovers(arts: List<String>, modifier: Modifier) {
    val universe = LocalUniverse.current
    Box(modifier.clipToBounds().background(Brush.linearGradient(listOf(universe.primary.copy(alpha = .5f), universe.surface)))) {
        arts.firstOrNull()?.let { AsyncImage(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
        // Where each other cover glows through, as a share of the frame.
        val spots = listOf(.88f to .18f, .08f to .62f, .84f to .72f)
        arts.drop(1).take(3).forEachIndexed { index, art ->
            val (x, y) = spots[index]
            AsyncImage(art, null, Modifier.fillMaxSize().graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen).drawWithContent {
                drawContent()
                drawRect(Brush.radialGradient(listOf(Color.Black.copy(alpha = .85f), Color.Transparent),
                    center = Offset(size.width * x, size.height * y), radius = size.width * .55f), blendMode = BlendMode.DstIn)
            }, contentScale = ContentScale.Crop)
        }
        if (arts.size > 1) Box(Modifier.fillMaxSize().background(universe.accent.copy(alpha = .2f)))
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(
            0f to universe.background.copy(alpha = .65f), .25f to Color.Transparent, .5f to Color.Transparent, 1f to universe.background)))
    }
}

@Composable
fun PlaylistHero(hero: PlaylistHeroData, enabled: Boolean, onBack: (() -> Unit)?, onPlay: () -> Unit, onShuffle: () -> Unit,
                 onSearch: () -> Unit, extraActions: @Composable RowScope.() -> Unit) {
    val universe = LocalUniverse.current
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.fillMaxWidth().aspectRatio(1f)) {
            BlendedCovers(hero.arts, Modifier.fillMaxSize())
            Row(Modifier.fillMaxWidth().padding(6.dp), verticalAlignment = Alignment.CenterVertically) {
                if (onBack != null) IconButton(onBack) { Icon(Icons.Outlined.ArrowBack, "Retour", tint = universe.text) }
                Spacer(Modifier.weight(1f))
                IconButton(onSearch) { Icon(Icons.Outlined.Search, "Rechercher", tint = universe.text) }
                extraActions()
            }
            Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(hero.name, Modifier.testTag("page_title"), style = MaterialTheme.typography.headlineMedium, color = universe.text,
                    textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(hero.count, style = MaterialTheme.typography.bodySmall, color = universe.text.copy(alpha = .85f))
                if (hero.renewal != null) Surface(Modifier.padding(top = 8.dp), shape = MaterialTheme.shapes.large, color = universe.accent.copy(alpha = .22f), contentColor = universe.text) {
                    Text(hero.renewal, Modifier.padding(horizontal = 14.dp, vertical = 6.dp), style = MaterialTheme.typography.labelMedium)
                }
            }
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Button(onPlay, Modifier.weight(1f).height(52.dp).semantics { contentDescription = "Tout lire" }, enabled = enabled) {
                Icon(Icons.Outlined.PlayArrow, null); Spacer(Modifier.width(6.dp)); Text("Lecture")
            }
            OutlinedButton(onShuffle, Modifier.weight(1f).height(52.dp), enabled = enabled) {
                Icon(Icons.Outlined.Shuffle, null); Spacer(Modifier.width(6.dp)); Text("Aléatoire")
            }
        }
        if (hero.onKeepCopy != null) TextButton(hero.onKeepCopy, enabled = enabled) { Text("+  Garder une copie") }
    }
}

/** Stays at the top once the large header has scrolled away. */
@Composable
fun PlaylistBar(hero: PlaylistHeroData, enabled: Boolean, onBack: (() -> Unit)?, onPlay: () -> Unit, modifier: Modifier = Modifier) {
    val universe = LocalUniverse.current
    Surface(modifier.fillMaxWidth().testTag("playlist_bar"), color = universe.surface, contentColor = universe.text) {
        Row(Modifier.padding(horizontal = 6.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            if (onBack != null) IconButton(onBack) { Icon(Icons.Outlined.ArrowBack, "Retour") }
            BlendedCovers(hero.arts, Modifier.size(44.dp))
            Column(Modifier.weight(1f).padding(horizontal = 10.dp)) {
                Text(hero.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(listOfNotNull(hero.count, hero.renewal).joinToString(" · "), style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            FilledIconButton(onPlay, enabled = enabled) { Icon(Icons.Outlined.PlayArrow, "Lire la playlist") }
        }
    }
}
