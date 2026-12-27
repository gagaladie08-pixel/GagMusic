package com.gagmusic.app.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.work.WorkInfo
import androidx.work.WorkManager
import com.gagmusic.app.GagApplication
import com.gagmusic.app.MainViewModel
import com.gagmusic.app.data.Track
import com.gagmusic.app.filrouge.*
import com.gagmusic.app.ui.components.Artwork
import com.gagmusic.app.ui.components.PageTitle
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

@Composable
fun FilRougeScreen(tracks: List<Track>, vm: MainViewModel, seedId: String?, onSeedUsed: () -> Unit, onNotifications: () -> Unit, onBack: () -> Unit) {
    val context = LocalContext.current
    val fil = remember(context) { (context.applicationContext as GagApplication).filRouge }
    val work = remember(context) { WorkManager.getInstance(context.applicationContext) }
    val scope = rememberCoroutineScope()
    val threads by fil.threads.collectAsStateWithLifecycle()
    val analysis by remember { work.getWorkInfosForUniqueWorkFlow(FilRouge.ANALYSIS_WORK) }.collectAsStateWithLifecycle(emptyList())
    var active by remember { mutableStateOf(fil.active) }
    var openId by remember { mutableStateOf<String?>(null) }
    var theme by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var coverage by remember { mutableStateOf<Coverage?>(null) }
    var seed by remember { mutableStateOf<Track?>(null) }
    var proposals by remember { mutableStateOf<List<Theme>>(emptyList()) }
    var renaming by remember { mutableStateOf<FilThread?>(null) }

    fun run(block: suspend () -> Unit) {
        if (busy) return
        busy = true
        scope.launch {
            try { block() } catch (error: CancellationException) { throw error } catch (error: Exception) {
                vm.message(error.message ?: "Fil Rouge : opération impossible")
            } finally { busy = false }
        }
    }
    fun analyze() { onNotifications(); fil.analyzeInBackground() }
    fun pull(name: String, query: String, from: String? = null) = run {
        openId = fil.pull(name, query, from).id
        coverage?.let { if (it.analyzed < it.withLyrics) { analyze(); vm.message("Résultats partiels : l’analyse continue, touchez « Actualiser » ensuite.") } }
    }

    LaunchedEffect(Unit) { fil.reload() }
    val analysisState = analysis.firstOrNull()
    LaunchedEffect(active, tracks.size, analysisState?.state, analysisState?.progress) { coverage = fil.coverage() }
    LaunchedEffect(seedId, tracks.size) {
        val track = tracks.firstOrNull { it.id == seedId } ?: return@LaunchedEffect
        onSeedUsed()
        if (!fil.installed(active)) { vm.message("Téléchargez d’abord le modèle ${active.label}."); return@LaunchedEffect }
        run {
            val found = fil.themesOf(track)
            if (found.size == 1) openId = fil.pull(found[0].label, found[0].description, track.id).id
            else { seed = track; proposals = found }
            analyze()
        }
    }

    seed?.let { track ->
        AlertDialog(onDismissRequest = { seed = null }, title = { Text("Quel thème suivre ?") }, text = {
            Column { proposals.forEach { item -> TextButton({ seed = null; pull(item.label, item.description, track.id) }) { Text(item.label) } } }
        }, confirmButton = { TextButton({ seed = null }) { Text("Annuler") } })
    }
    renaming?.let { thread ->
        var name by remember(thread.id) { mutableStateOf(thread.name) }
        AlertDialog(onDismissRequest = { renaming = null }, title = { Text("Nom du fil") },
            text = { OutlinedTextField(name, { name = it.take(60) }, singleLine = true) },
            confirmButton = { TextButton({ renaming = null; run { fil.save(thread.copy(name = name.trim())) } }, enabled = name.isNotBlank()) { Text("Enregistrer") } },
            dismissButton = { TextButton({ renaming = null }) { Text("Annuler") } })
    }

    val open = threads.firstOrNull { it.id == openId }
    LazyColumn(Modifier.fillMaxSize().testTag("fil_rouge"), contentPadding = PaddingValues(bottom = 24.dp)) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton({ if (open != null) openId = null else onBack() }, Modifier.padding(start = 4.dp)) { Icon(Icons.Outlined.ArrowBack, "Retour") }
                PageTitle(open?.name ?: "Fil Rouge", open?.let { "${it.tracks.size} chanson(s) · ${it.model.label}" } ?: "Un thème, d’une chanson à l’autre", Modifier.weight(1f))
            }
        }
        if (busy) item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
        if (open != null) {
            val byId = tracks.associateBy { it.id }
            val listed = open.tracks.mapNotNull { row -> byId[row.trackId]?.let { it to row } }
            item {
                Row(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button({ vm.play(listed.map { it.first }); run { fil.listened(open) } }, enabled = listed.isNotEmpty()) { Text("Tout lire") }
                    FilterChip(open.kept, { run { fil.save(open.copy(kept = !open.kept, listenedAt = System.currentTimeMillis())) } }, { Text("Garder") })
                    IconButton({ run { fil.refresh(open) } }) { Icon(Icons.Outlined.Refresh, "Actualiser") }
                    IconButton({ renaming = open }) { Icon(Icons.Outlined.Edit, "Renommer") }
                    IconButton({ openId = null; run { fil.delete(open) } }) { Icon(Icons.Outlined.DeleteOutline, "Supprimer le fil") }
                }
            }
            items(listed, key = { it.first.id }) { (track, row) ->
                ListItem(
                    headlineContent = { Text("${track.title} · ${track.artist}") },
                    supportingContent = { Text("« ${row.excerpt} »") },
                    leadingContent = { Artwork(track.artwork, track.title, Modifier.size(48.dp)) },
                    modifier = Modifier.clickable { vm.play(listed.map { it.first }, track); run { fil.listened(open) } },
                )
            }
        } else {
            item {
                Column(Modifier.padding(horizontal = 16.dp)) {
                    OutlinedTextField(theme, { theme = it.take(120) }, label = { Text("Écrivez un thème") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                    Spacer(Modifier.height(8.dp))
                    Button({ pull(theme.trim().replaceFirstChar { it.titlecase() }, theme.trim()) }, enabled = theme.isNotBlank() && !busy && fil.installed(active)) { Text("Tirer le fil") }
                    Spacer(Modifier.height(8.dp))
                    coverage?.let { Text("${it.analyzed} / ${it.withLyrics} chanson(s) analysée(s) · ${it.withoutLyrics} sans paroles, exclue(s)", style = MaterialTheme.typography.bodySmall) }
                    val running = analysisState?.state == WorkInfo.State.RUNNING
                    TextButton({ analyze() }, enabled = fil.installed(active) && !running) { Text(if (running) "Analyse en cours…" else "Analyser les paroles") }
                }
            }
            items(threads, key = { it.id }) { thread ->
                ListItem(
                    headlineContent = { Text(thread.name) },
                    supportingContent = { Text("${thread.tracks.size} chanson(s)" + if (thread.kept) " · gardé" else " · supprimé après 30 jours sans écoute") },
                    leadingContent = { Icon(Icons.Outlined.Timeline, null) },
                    modifier = Modifier.clickable { openId = thread.id },
                )
            }
            item { HorizontalDivider(Modifier.padding(16.dp)) }
            item { Text("Modèle sur le téléphone", Modifier.padding(horizontal = 16.dp), style = MaterialTheme.typography.titleMedium) }
            items(EmbedModel.entries.toList(), key = { it.name }) { model ->
                ModelRow(model, fil, work, model == active,
                    onUse = { fil.active = model; active = model },
                    onDownload = { onNotifications(); fil.download(model) },
                    onRemove = { run { fil.remove(model) } })
            }
            item {
                var mobile by remember { mutableStateOf(fil.mobileData) }
                ListItem(headlineContent = { Text("Autoriser les données mobiles") }, supportingContent = { Text("Sinon, téléchargement en Wi-Fi seulement") },
                    trailingContent = { Switch(mobile, { mobile = it; fil.mobileData = it }) })
            }
        }
    }
}

@Composable
private fun ModelRow(model: EmbedModel, fil: FilRouge, work: WorkManager, selected: Boolean, onUse: () -> Unit, onDownload: () -> Unit, onRemove: () -> Unit) {
    val infos by remember(model) { work.getWorkInfosForUniqueWorkFlow(FilRouge.downloadWork(model)) }.collectAsStateWithLifecycle(emptyList())
    val info = infos.firstOrNull()
    var removed by remember(model, info?.state) { mutableStateOf(false) }
    val installed = !removed && fil.installed(model)
    val status = when {
        installed -> "Téléchargé"
        info?.state == WorkInfo.State.RUNNING -> "${info.progress.getString("label").orEmpty()} · ${info.progress.getInt("percent", 0)} %"
        info?.state == WorkInfo.State.ENQUEUED -> if (fil.mobileData) "En attente du réseau" else "En attente du Wi-Fi"
        info?.state == WorkInfo.State.FAILED -> "Échec : ${info.outputData.getString("error").orEmpty()}"
        else -> model.sizeLabel
    }
    ListItem(
        headlineContent = { Text(model.label) },
        supportingContent = { Text(status) },
        leadingContent = { RadioButton(selected, onUse) },
        trailingContent = {
            if (installed) TextButton({ removed = true; onRemove() }) { Text("Supprimer") }
            else TextButton(onDownload, enabled = info?.state != WorkInfo.State.RUNNING) { Text("Télécharger") }
        },
    )
}
