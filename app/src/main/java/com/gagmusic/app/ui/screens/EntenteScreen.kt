package com.gagmusic.app.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.gagmusic.app.EntenteViewModel
import com.gagmusic.app.data.ententeId
import com.gagmusic.app.ui.components.Notice
import com.gagmusic.app.ui.components.PageTitle

@Composable
fun EntenteScreen(vm: EntenteViewModel, modifier: Modifier = Modifier) {
    val state by vm.state.collectAsStateWithLifecycle()
    val liked by vm.liked.collectAsStateWithLifecycle()
    val saved by vm.saved.collectAsStateWithLifecycle()
    var name by rememberSaveable { mutableStateOf(vm.savedName) }
    var code by rememberSaveable { mutableStateOf("") }
    var agreed by rememberSaveable { mutableStateOf(false) }
    val side = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 4.dp)

    LazyColumn(modifier.fillMaxSize().testTag("entente_screen"), contentPadding = PaddingValues(bottom = 24.dp)) {
        item { PageTitle("Terrain d’Entente", "Une playlist commune, de 2 à 5 personnes") }
        state.message?.let { item { Notice(it, Modifier) } }
        if (!state.active) {
            item { OutlinedTextField(name, { name = it }, side, singleLine = true, label = { Text("Votre nom") }) }
            item {
                Row(side, verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(agreed, { agreed = it })
                    Text("J’accepte de partager mes titres, artistes et nombres d’écoutes avec les participants. Aucun fichier n’est envoyé.")
                }
            }
            item {
                Button({ vm.enter(name, null) }, side, enabled = agreed && !state.joining) {
                    Text(if (state.joining) "Connexion…" else "Créer un terrain")
                }
            }
            item { OutlinedTextField(code, { code = it }, side, singleLine = true, label = { Text("Code reçu") }) }
            item { OutlinedButton({ vm.enter(name, code) }, side, enabled = agreed && !state.joining && code.isNotBlank()) { Text("Rejoindre") } }
            if (saved.isNotEmpty()) {
                item { Text("Dernière playlist commune", side, style = MaterialTheme.typography.titleMedium) }
                items(saved) { Text(it, side) }
            }
        } else {
            item { Text("Code : ${state.code}", side, style = MaterialTheme.typography.headlineSmall) }
            item { Text(state.members.joinToString(" · ") { it.name }, side) }
            if (state.list.isEmpty()) item { Notice("En attente d’au moins deux personnes d’accord.", Modifier) }
            if (state.finished) item { Notice("La playlist est terminée.", Modifier) }
            state.current?.let { entry ->
                item { Text(entry.title, side, style = MaterialTheme.typography.titleLarge) }
                item { Text("${entry.artist} · titre de ${state.name(state.dj)}", side) }
                item {
                    Row(side, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button({ vm.togglePause() }) {
                            Text(if (state.paused) "Reprendre" else if (state.isDj) "Pause (tous)" else "Pause (moi)")
                        }
                        OutlinedButton({ vm.vote() }, enabled = !state.voted) {
                            Text(if (state.votes > 0) "Passer ${state.votes}/${state.needed}" else "Passer")
                        }
                    }
                }
                item { OutlinedButton({ vm.like(entry) }, side) { Text("J’aime ce titre") } }
            }
            item { TextButton({ vm.leave() }, side) { Text("Quitter") } }
            items(state.list) { entry ->
                val mark = if (ententeId(entry.key) == state.currentId) "▶ " else ""
                Column(side) {
                    Text("$mark${entry.title}")
                    Text("${entry.artist} · titre de ${state.name(entry.owner)}", style = MaterialTheme.typography.bodySmall)
                }
            }
        }
        if (liked.isNotEmpty()) {
            item { Text("À me procurer", side, style = MaterialTheme.typography.titleMedium) }
            items(liked) { Text(it, side) }
        }
    }
}
