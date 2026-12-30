@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
package com.gagmusic.app.ui.screens

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.gagmusic.app.data.*
import com.gagmusic.app.ui.components.*
import com.gagmusic.app.ui.theme.LocalUniverse

private const val ACTIVE_SCALE = 1.12f
private val ROW_SHAPE = RoundedCornerShape(20.dp)

/** A header button that is open or applied: filled with the accent, with a small bounce. */
@Composable
internal fun Modifier.activeControl(active: Boolean): Modifier {
    val size by animateFloatAsState(if (active) ACTIVE_SCALE else 1f, spring(dampingRatio = .4f), label = "control")
    val scaled = scale(size)
    val universe = LocalUniverse.current
    return if (active) scaled.background(universe.accent, controlShape(universe.id)) else scaled
}

@Composable
internal fun activeTint(active: Boolean): Color =
    if (active) LocalUniverse.current.background else LocalContentColor.current

@Composable
private fun PremiumSheet(title: String, onDismiss: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    val universe = LocalUniverse.current
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
                     containerColor = universe.surface, contentColor = universe.text) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(title, style = MaterialTheme.typography.titleLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
            content()
            Spacer(Modifier.height(16.dp))
        }
    }
}

@Composable
private fun IconDisc(icon: ImageVector) {
    val universe = LocalUniverse.current
    Box(Modifier.size(40.dp).background(universe.accent.copy(alpha = .18f), controlShape(universe.id)), Alignment.Center) {
        Icon(icon, null, Modifier.size(20.dp), tint = universe.accent)
    }
}

internal enum class AlbumAction(val section: String, val label: String, val icon: ImageVector, val dialog: String = "",
                                val editionsOnly: Boolean = false) {
    PLAY_NEXT("Écouter", "Lire ensuite", Icons.Outlined.QueueMusic),
    ADD("Écouter", "Ajouter à une playlist", Icons.Outlined.PlaylistAdd),
    INFO("Explorer", "Informations sur l’album", Icons.Outlined.Info, "info"),
    ARTISTS("Explorer", "Aller dans l’artiste", Icons.Outlined.Person, "artists"),
    COVER("Modifier", "Changer la pochette", Icons.Outlined.Image),
    REPRESENTATIVE("Modifier", "Choisir l’édition représentative", Icons.Outlined.Star, "representative", true),
    ORIGINAL("Modifier", "Choisir l’édition d’origine / ordre", Icons.Outlined.History, "original", true),
    SEPARATE("Modifier", "Séparer les éditions", Icons.Outlined.CallSplit, "separate", true),
    RECORDINGS("Modifier", "Vérifier les enregistrements communs", Icons.Outlined.CompareArrows, "recordings", true),
    KIND("Modifier", "Classer cette sortie", Icons.Outlined.Category, "kind"),
}

@Composable
internal fun AlbumActionsSheet(group: AlbumGroup, facts: String, onDismiss: () -> Unit, onPick: (AlbumAction) -> Unit) {
    PremiumSheet(group.name, onDismiss) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Artwork(group.artwork, group.name, Modifier.size(64.dp))
            Spacer(Modifier.width(12.dp))
            Text("${group.artist}\n$facts", style = MaterialTheme.typography.bodySmall)
        }
        AlbumAction.entries.filter { !it.editionsOnly || group.editions.size > 1 }.groupBy { it.section }
            .forEach { (section, actions) -> ActionSection(section, actions, onPick) }
    }
}

@Composable
private fun ActionSection(title: String, actions: List<AlbumAction>, onPick: (AlbumAction) -> Unit) {
    val universe = LocalUniverse.current
    Text(title, style = MaterialTheme.typography.labelLarge, color = universe.accent)
    Column(Modifier.fillMaxWidth().background(universe.background.copy(alpha = .5f), ROW_SHAPE).padding(vertical = 4.dp)) {
        actions.forEach { action ->
            Row(
                Modifier.fillMaxWidth().clickable { onPick(action) }.padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconDisc(action.icon)
                Spacer(Modifier.width(14.dp))
                Text(action.label, style = MaterialTheme.typography.bodyLarge)
            }
        }
    }
}

/** The release's own artist when the files name one of the credits, else the most present credit. */
internal fun mainArtistOf(group: AlbumGroup, credits: List<ArtistGroup>): ArtistGroup? {
    val owner = group.artist.normalized()
    val releaseIds = group.tracks.map { it.id }.toSet()
    return credits.firstOrNull { it.name.normalized() == owner }
        ?: credits.maxByOrNull { artist -> artist.tracks.count { it.id in releaseIds } }
}

@Composable
internal fun ReleaseArtistsSheet(group: AlbumGroup, credits: List<ArtistGroup>, main: ArtistGroup?,
                                 onDismiss: () -> Unit, onArtist: (String) -> Unit) {
    val releaseIds = remember(group) { group.editions.flatMap { it.tracks }.map { it.id }.toSet() }
    val ordered = credits.sortedByDescending { it.id == main?.id }
    PremiumSheet("Artistes de cette sortie", onDismiss) {
        ordered.forEach { artist ->
            val count = artist.tracks.count { it.id in releaseIds }
            ArtistCreditRow(artist.name, plural(count, "titre"), artist.id == main?.id) { onArtist(artist.id) }
        }
    }
}

@Composable
private fun ArtistCreditRow(name: String, figure: String, isMain: Boolean, onClick: () -> Unit) {
    val universe = LocalUniverse.current
    val fill = if (isMain) universe.accent.copy(alpha = .18f) else universe.background.copy(alpha = .5f)
    Row(
        Modifier.fillMaxWidth().background(fill, ROW_SHAPE).clickable(onClick = onClick).padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Artwork(LocalStatsInsights.current?.photo(name), name, Modifier.size(if (isMain) 64.dp else 46.dp), round = true, artist = true)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(name, style = if (isMain) MaterialTheme.typography.titleMedium else MaterialTheme.typography.bodyLarge)
            Text(figure, style = MaterialTheme.typography.bodySmall)
        }
        Icon(Icons.Outlined.ChevronRight, null, tint = universe.accent)
    }
}

private class SortCategory(val label: String, val icon: ImageVector, val choices: List<Pair<CatalogSort, String>>)

private val NAME_SORT = SortCategory("Nom", Icons.Outlined.SortByAlpha,
    listOf(CatalogSort.NAME_ASC to "A → Z", CatalogSort.NAME_DESC to "Z → A"))
private val TRACK_SORT = SortCategory("Nombre de titres", Icons.Outlined.FormatListNumbered,
    listOf(CatalogSort.MOST_TRACKS to "Plus", CatalogSort.FEWEST_TRACKS to "Moins"))
private val PLAY_SORT = SortCategory("Écoutes", Icons.Outlined.PlayCircle,
    listOf(CatalogSort.MOST_PLAYS to "Plus", CatalogSort.LEAST_PLAYS to "Moins"))
private val DURATION_SORT = SortCategory("Durée", Icons.Outlined.Schedule,
    listOf(CatalogSort.LONGEST to "Plus long", CatalogSort.SHORTEST to "Plus court"))
private val YEAR_SORT = SortCategory("Année", Icons.Outlined.Event,
    listOf(CatalogSort.NEWEST to "Récents", CatalogSort.OLDEST to "Anciens"))
private val ARTIST_SORT = SortCategory("Artiste", Icons.Outlined.Person,
    listOf(CatalogSort.ARTIST_ASC to "A → Z", CatalogSort.ARTIST_DESC to "Z → A"))

@Composable
internal fun SortSheet(artists: Boolean, selected: CatalogSort, onDismiss: () -> Unit, onPick: (CatalogSort) -> Unit) {
    val categories = if (artists) listOf(NAME_SORT, TRACK_SORT, PLAY_SORT, DURATION_SORT)
                     else listOf(NAME_SORT, ARTIST_SORT, YEAR_SORT, TRACK_SORT, DURATION_SORT, PLAY_SORT)
    PremiumSheet(if (artists) "Trier les artistes" else "Trier les albums", onDismiss) {
        categories.forEach { SortRow(it, selected, onPick) }
    }
}

@Composable
private fun SortRow(category: SortCategory, selected: CatalogSort, onPick: (CatalogSort) -> Unit) {
    val universe = LocalUniverse.current
    val current = category.choices.any { it.first == selected }
    val fill = if (current) universe.accent.copy(alpha = .18f) else universe.background.copy(alpha = .5f)
    Row(Modifier.fillMaxWidth().background(fill, ROW_SHAPE).padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
        IconDisc(category.icon)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(category.label, style = MaterialTheme.typography.titleSmall)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                category.choices.forEach { (sort, label) ->
                    FilterChip(sort == selected, { onPick(sort) }, { Text(label) }, Modifier.testTag("catalog_sort_${sort.name}"))
                }
            }
        }
    }
}
