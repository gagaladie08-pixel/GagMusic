package com.gagmusic.app.ui.screens

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.gagmusic.app.MainViewModel
import com.gagmusic.app.data.*
import com.gagmusic.app.playback.PlayerPrefs
import com.gagmusic.app.ui.components.*
import com.gagmusic.app.ui.theme.LocalUniverse
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private enum class LyricsView(val label: String) { ORIGINAL("Original"), FRENCH("Français"), BOTH("Les deux") }

/** Full screen, reading first: the raw text only shows up after "Modifier". */
@Composable
fun LyricsEditor(track: Track, saved: SavedLyrics, vm: MainViewModel, onDismiss: () -> Unit, onSearch: () -> Unit, onTranslate: () -> Unit, onSync: () -> Unit) {
    val universe = LocalUniverse.current
    val baseline = remember(track.id) { saved }
    var original by remember(track.id) { mutableStateOf(baseline.original) }
    var french by remember(track.id) { mutableStateOf(baseline.french) }
    var view by remember(track.id) { mutableStateOf(LyricsView.ORIGINAL) }
    var editing by remember(track.id) { mutableStateOf(baseline.original.isBlank()) }
    var info by remember { mutableStateOf(false) }
    var discard by remember { mutableStateOf(false) }
    val dirty = original != baseline.original || french != baseline.french
    val editingFrench = view == LyricsView.FRENCH
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val import = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            val result = withContext(Dispatchers.IO) { runCatching {
                context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { reader ->
                    val text = StringBuilder(); val buffer = CharArray(4096)
                    while (true) { val n = reader.read(buffer); if (n < 0) break; text.append(buffer, 0, n); require(text.length <= 200_000) { "Fichier trop volumineux" } }
                    text.toString()
                } ?: error("Lecture impossible")
            } }
            result.onSuccess { if (editingFrench) french = it else original = it }.onFailure { vm.message("Import impossible : choisissez un fichier texte ou LRC de moins de 200 000 caractères.") }
        }
    }

    val playback by vm.playback.collectAsStateWithLifecycle()
    val current = playback.currentId == track.id
    val prefs = remember { PlayerPrefs(context) }
    val delay = prefs.delay(track.id)
    val fix = prefs.fix(track.id)
    val timed = remember(original, fix) {
        LyricFix.of(original, fix).apply(LyricTiming.decode(original, if (original == baseline.original) baseline.originalTiming else ""))
    }
    val translated = remember(french) { LrcParser.parse(french) }
    fun plain(text: String) = text.lines().map { it.trim() }.filter { it.isNotEmpty() }.map { null as Long? to it }
    /** Time (when known) and words, then the translation under them in the two-language view. */
    val rows: List<Pair<Pair<Long?, String>, String?>> = remember(view, original, french, timed, translated) {
        val source = if (timed.isNotEmpty()) timed.map { (it.timeMs as Long?) to it.text } else plain(original)
        val target = if (translated.isNotEmpty()) translated.map { (it.timeMs as Long?) to it.text } else plain(french)
        when (view) {
            LyricsView.ORIGINAL -> source.map { it to null }
            LyricsView.FRENCH -> target.map { it to null }
            LyricsView.BOTH -> source.mapIndexed { index, line -> line to
                (if (source.size == target.size) target[index].second else translated.firstOrNull { it.timeMs == timed.getOrNull(index)?.timeMs }?.text) }
        }
    }
    val active = if (current && rows.firstOrNull()?.first?.first != null) rows.indexOfLast { (it.first.first ?: 0L) <= playback.position - delay } else -1
    val list = rememberLazyListState()
    LaunchedEffect(active) { if (active >= 0 && !list.isScrollInProgress) list.animateScrollToItem((active - 2).coerceAtLeast(0)) }

    fun close() { if (dirty) discard = true else onDismiss() }
    fun save() {
        val voChanged = original != baseline.original
        val fr = if (voChanged && french == baseline.french) "" else french
        val originalCredit = if (voChanged && baseline.originalSource.isNotBlank()) baseline.originalSource + "\nAdaptation manuelle dans GagMusic." else baseline.originalSource
        val frenchCredit = if (fr.isBlank()) "" else if (fr != baseline.french && baseline.frenchSource.isNotBlank()) baseline.frenchSource + "\nAdaptation manuelle dans GagMusic." else baseline.frenchSource
        vm.saveLyrics(track.id, SavedLyrics(original, fr, originalCredit, frenchCredit, if (voChanged) "" else baseline.originalTiming)); onDismiss()
    }
    BackHandler { close() }

    val credit = if (editingFrench) baseline.frenchSource else baseline.originalSource
    Surface(Modifier.fillMaxSize(), color = universe.background, contentColor = universe.text) {
        Box(Modifier.fillMaxSize()) {
            Artwork(track.artwork, track.title, Modifier.fillMaxSize().blur(40.dp))
            Box(Modifier.fillMaxSize().background(universe.background.copy(alpha = .88f)))
            Column(Modifier.fillMaxSize().safeDrawingPadding().padding(horizontal = 16.dp).testTag("lyrics_editor")) {
                Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconButton({ close() }) { Icon(Icons.Outlined.Close, "Fermer") }
                    Artwork(track.artwork, track.title, Modifier.padding(horizontal = 8.dp).size(48.dp).clip(RoundedCornerShape(12.dp)))
                    Column(Modifier.weight(1f)) {
                        Text(track.title, Modifier.titleMarquee(), style = MaterialTheme.typography.titleMedium, maxLines = 1)
                        Text(track.artist, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    IconButton({ info = true }) { Icon(Icons.Outlined.Info, "Informations et source") }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    LyricsView.entries.forEach { option ->
                        if (option != LyricsView.BOTH || (french.isNotBlank() && !editing))
                            FilterChip(view == option, { view = option }, { Text(option.label) })
                    }
                }
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    val provider = credit.lineSequence().firstOrNull()?.trim().orEmpty()
                    val kind = if (rows.isEmpty()) "aucune parole" else if (rows.first().first.first != null) "synchronisées" else "texte seul"
                    Text(listOf(provider, kind).filter { it.isNotEmpty() }.joinToString(" · "), Modifier.weight(1f),
                        style = MaterialTheme.typography.labelMedium, color = universe.accent, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    TextButton({ if (!editing && view == LyricsView.BOTH) view = LyricsView.ORIGINAL; editing = !editing }) { Text(if (editing) "Lire" else "Modifier") }
                }
                if (editingFrench && baseline.frenchSource.startsWith("Google Translate") || view == LyricsView.BOTH && baseline.frenchSource.startsWith("Google Translate")) GoogleTranslationAttribution()
                if (editing) OutlinedTextField(if (editingFrench) french else original,
                    { if (editingFrench) french = it.take(200_000) else original = it.take(200_000) },
                    Modifier.fillMaxWidth().weight(1f), label = { Text(if (editingFrench) "Votre version française" else "Texte ou LRC horodaté") })
                else if (rows.isEmpty()) Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                    Text(if (editingFrench) "Pas encore de version française." else "Pas encore de paroles.")
                } else LazyColumn(Modifier.fillMaxWidth().weight(1f), state = list) {
                    itemsIndexed(rows) { index, row ->
                        val (line, second) = row
                        Row(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
                            val time = line.first
                            if (time != null) Text("%d:%02d".format(time / 60_000, time / 1_000 % 60), Modifier.width(44.dp).padding(top = 4.dp),
                                style = MaterialTheme.typography.labelSmall, color = universe.text.copy(alpha = .45f))
                            Column(Modifier.weight(1f)) {
                                Text(line.second.ifBlank { "♪" }, style = MaterialTheme.typography.titleMedium,
                                    color = if (index == active) universe.accent else universe.text)
                                if (!second.isNullOrBlank()) Text(second, style = MaterialTheme.typography.bodyMedium, color = universe.text.copy(alpha = .6f))
                            }
                        }
                    }
                }
                Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
                    LyricsAction(Icons.Outlined.Search, "Rechercher", !dirty, onSearch)
                    LyricsAction(Icons.Outlined.Translate, "Traduire", !dirty && baseline.original.isNotBlank(), onTranslate)
                    LyricsAction(Icons.Outlined.Timer, "Synchro", !dirty && current && timed.isNotEmpty(), onSync)
                    LyricsAction(Icons.Outlined.FileOpen, "Importer", true) {
                        if (view == LyricsView.BOTH) view = LyricsView.ORIGINAL
                        import.launch(arrayOf("text/*", "application/octet-stream"))
                    }
                }
                if (dirty) Button({ save() }, Modifier.fillMaxWidth().padding(bottom = 8.dp)) { Text("Sauvegarder") }
            }
        }
    }
    if (info) AlertDialog(onDismissRequest = { info = false }, title = { Text("Informations et source") }, text = {
        Column(Modifier.verticalScroll(rememberScrollState())) {
            Text("Sauvegarde dans GagMusic uniquement, pas dans le fichier audio. Les recherches et traductions demandent une commande distincte. Une VO modifiée invalide l’ancienne VF non corrigée ; les sources sont conservées avec mention des adaptations. Les paroles automatiques et leur synchronisation sont conservées sur cet appareil. Sauvegarder ici donne priorité à votre version choisie ou modifiée ; vérifiez vos droits de conservation.", style = MaterialTheme.typography.bodySmall)
            if (credit.isNotBlank()) SavedAttribution(credit)
        }
    }, confirmButton = { TextButton({ info = false }) { Text("Fermer") } })
    if (discard) AlertDialog(onDismissRequest = { discard = false }, title = { Text("Abandonner les modifications ?") },
        confirmButton = { TextButton({ discard = false; onDismiss() }) { Text("Abandonner") } },
        dismissButton = { TextButton({ discard = false }) { Text("Continuer") } })
}

@Composable
private fun LyricsAction(icon: ImageVector, label: String, enabled: Boolean, onClick: () -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        FilledTonalIconButton(onClick, Modifier.size(52.dp), enabled = enabled) { Icon(icon, label) }
        Text(label, style = MaterialTheme.typography.labelSmall)
    }
}
