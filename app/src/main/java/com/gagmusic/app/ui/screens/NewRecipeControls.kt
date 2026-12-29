package com.gagmusic.app.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.gagmusic.app.MainViewModel
import com.gagmusic.app.data.*

@Composable
internal fun ReactionButtons(playlist: LocalPlaylist, track: Track, vm: MainViewModel) {
    var liked by remember { mutableStateOf<Boolean?>(null) }
    Row(Modifier.padding(start = 20.dp)) {
        TextButton({ liked = true }) { Text("👍 Plus comme ça") }
        TextButton({ liked = false }) { Text("👎 Moins de ça") }
    }
    liked?.let { sign ->
        fun send(artist: Boolean) { vm.reactChameleon(playlist, track, sign, artist); liked = null }
        AlertDialog(onDismissRequest = { liked = null }, title = { Text("Ce titre ou cet artiste ?") },
            confirmButton = { TextButton({ send(false) }) { Text("Ce titre") } },
            dismissButton = { TextButton({ send(true) }) { Text("Cet artiste") } })
    }
}

/** The controls of Passerelle, Odyssée Nova and Caméléon, under the header of their list. */
@Composable
internal fun NewRecipeControls(playlist: LocalPlaylist, shown: List<Track>, tracks: List<Track>, vm: MainViewModel) {
    val spec = playlist.smart ?: return
    var picking by remember { mutableStateOf("") }
    var from by remember { mutableStateOf("") }
    Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp)) {
        when (spec.recipe) {
            SmartRecipe.PASSERELLE -> {
                val turn = spec.params.second.substringAfter('|', "0").toIntOrNull() ?: 0
                TextButton({ picking = "from" }) { Text("Choisir départ et arrivée") }
                TextButton({ vm.choosePassage(playlist, "", "", turn + 1) }) { Text("Surprends-moi") }
                TextButton({ vm.choosePassage(playlist, spec.params.seed, spec.params.second.substringBefore('|'), turn + 1) }) { Text("Autre chemin") }
                TextButton({ vm.savePlaylist(LocalPlaylist(java.util.UUID.randomUUID().toString(), "Passerelle enregistrée", shown.map { it.id }, System.currentTimeMillis())); vm.message("Chemin enregistré") }) { Text("Enregistrer") }
            }
            SmartRecipe.ODYSSEE_NOVA -> TextButton({ picking = "finale" }) { Text("Choisir la conclusion (facultatif)") }
            SmartRecipe.CAMELEON -> {
                val reactions = decodeReactions(spec.params.second)
                fun keep(list: List<Reaction>) = vm.savePlaylist(playlist.copy(smart = spec.copy(params = spec.params.copy(second = encodeReactions(list)))))
                if (reactions.isNotEmpty()) {
                    TextButton({ picking = "settings" }) { Text("Mes réglages (${reactions.size})") }
                    if (picking == "settings") AlertDialog(onDismissRequest = { picking = "" }, title = { Text("Mes réglages") },
                        text = { LazyColumn { items(reactions) { r ->
                            val name = if (r.scope == "A") r.key else tracks.firstOrNull { it.id == r.key }?.title ?: "Titre absent"
                            Text("${if (r.liked) "👍" else "👎"} $name · toucher pour annuler", Modifier.fillMaxWidth().clickable { keep(reactions - r) }.padding(vertical = 10.dp))
                        } } },
                        confirmButton = { TextButton({ picking = "" }) { Text("Fermer") } },
                        dismissButton = { TextButton({ keep(emptyList()); picking = "" }) { Text("Tout remettre à zéro") } })
                }
            }
            else -> {}
        }
    }
    if (picking == "from" || picking == "to" || picking == "finale") {
        var query by remember(picking) { mutableStateOf("") }
        AlertDialog(onDismissRequest = { picking = "" },
            title = { Text(when (picking) { "from" -> "Titre de départ"; "to" -> "Titre d’arrivée"; else -> "Titre de conclusion" }) },
            text = { Column {
                OutlinedTextField(query, { query = it }, singleLine = true, label = { Text("Rechercher") })
                LazyColumn(Modifier.heightIn(max = 360.dp)) { items(tracks.filter { it.playable && (it.title + " " + it.artist).contains(query, true) }, key = { it.id }) { t ->
                    Text("${t.title} · ${t.artist}", Modifier.fillMaxWidth().clickable {
                        when (picking) {
                            "from" -> { from = t.id; picking = "to" }
                            "to" -> { vm.choosePassage(playlist, from, t.id, 0); picking = "" }
                            else -> { vm.savePlaylist(playlist.copy(smart = spec.copy(params = spec.params.copy(seed = t.id)))); picking = "" }
                        }
                    }.padding(vertical = 10.dp))
                } }
            } },
            confirmButton = { TextButton({ picking = "" }) { Text("Annuler") } })
    }
}
