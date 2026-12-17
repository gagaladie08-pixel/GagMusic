package com.gagmusic.app.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.gagmusic.app.MainViewModel
import com.gagmusic.app.data.*
import com.gagmusic.app.enrichment.*
import com.gagmusic.app.ui.components.*

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun TranslationScreen(track: Track, vm: MainViewModel, onDismiss: () -> Unit, onManagePacks: () -> Unit) {
    val sourceLyrics = remember(track.id) { vm.lyricsFor(track.id) }
    val localAtOpen = remember(track.id) { vm.repository.data.value.lyrics[track.id]?.original }
    val original = sourceLyrics.original
    val languages = remember { LocalTranslation.supportedLanguages() }
    var language by remember { mutableStateOf("") }
    var languageMenu by remember { mutableStateOf(false) }
    var acknowledged by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf<TranslationResult?>(null) }
    var engine by remember { mutableStateOf("") }
    var progress by remember { mutableStateOf("") }
    var savingConfirmed by remember { mutableStateOf(false) }
    val work = rememberRemoteWork()
    val saveWork = rememberRemoteWork()
    val selectedLabel = when (language) {
        AUTO_MIXED_LANGUAGE -> "Multilingue · détection ligne par ligne"
        else -> languages.firstOrNull { it.code == language }?.frenchName.orEmpty()
    }
    fun canTranslate(): Boolean = language.isNotBlank() && acknowledged && original.isNotBlank() && !work.busy

    LazyColumn(Modifier.fillMaxSize().testTag("translation_screen"), contentPadding = PaddingValues(bottom = 24.dp)) {
        item {
            Column(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 12.dp)) {
                Text("Traduire les paroles", style = MaterialTheme.typography.titleLarge)
                Spacer(Modifier.height(4.dp))
                Text("Traduction locale sur le téléphone · aucun service distant de traduction.", style = MaterialTheme.typography.bodySmall)
            }
        }
        item { Notice("${track.title} — ${track.artist}\nLa VO reste inchangée. La VF précédente ne sera remplacée qu’après ta confirmation.") }
        if (original.isBlank()) item { Notice("Ajoute ou choisis d’abord des paroles originales. Aucun service n’est appelé.") }
        item {
            ExposedDropdownMenuBox(expanded = languageMenu, onExpandedChange = { if (!work.busy) languageMenu = it }, modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp)) {
                OutlinedTextField(
                    value = selectedLabel,
                    onValueChange = {},
                    readOnly = true,
                    label = { Text("Langue source") },
                    trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = languageMenu) },
                    modifier = Modifier.menuAnchor().fillMaxWidth().testTag("translation_language_picker"),
                    enabled = !work.busy,
                )
                ExposedDropdownMenu(expanded = languageMenu, onDismissRequest = { languageMenu = false }) {
                    DropdownMenuItem(text = { Text("Multilingue · détecter chaque ligne") }, onClick = {
                        language = AUTO_MIXED_LANGUAGE; result = null; progress = ""; languageMenu = false
                    }, modifier = Modifier.testTag("translation_language_auto"))
                    languages.forEach { option ->
                        DropdownMenuItem(text = { Text("${option.frenchName.replaceFirstChar { it.titlecase() }} · ${option.code}") }, onClick = {
                            language = option.code; result = null; progress = ""; languageMenu = false
                        }, modifier = Modifier.testTag("translation_language_${option.code}"))
                    }
                }
            }
        }
        item { TextButton({ onManagePacks() }, Modifier.fillMaxWidth().padding(horizontal = 20.dp).testTag("manage_translation_packs")) { Text("Gérer les packs dans les paramètres") } }
        item { Notice("Les packs sont téléchargés une seule fois depuis Réglages → Services. En multilingue, les lignes de langue incertaine restent intactes ; les horodatages de la VO sont repris ligne par ligne, sans minutage des mots français.") }
        item {
            Row(Modifier.padding(horizontal = 20.dp), verticalAlignment = Alignment.CenterVertically) {
                Checkbox(acknowledged, { acknowledged = it }, Modifier.testTag("translation_local_consent"))
                Text("J’accepte l’activation de ML Kit et ses diagnostics déclarés pour cette traduction.", style = MaterialTheme.typography.bodySmall)
            }
        }
        item {
            Button({ work.run {
                result = null; savingConfirmed = false
                progress = "Détection et traduction locales…"
                try {
                    result = vm.translation.translate(TranslationPlan(original), language) { completed, total ->
                        progress = "$completed / $total lignes traitées sur l’appareil"
                    }
                } catch (e: Exception) { progress = ""; throw e }
                engine = "Google Translate · ML Kit sur l’appareil"
                progress = result?.note ?: "Traduction proposée, pas encore sauvegardée."
            } }, Modifier.fillMaxWidth().padding(horizontal = 20.dp).testTag("translate_local"), enabled = canTranslate()) {
                Text("Traduire sur cet appareil")
            }
        }
        item { WorkStatus(work) }
        if (progress.isNotBlank()) item { Notice(progress) }
        if (result != null) {
            item { SectionHeader("Proposition française", "Ligne par ligne · vérifie avant de sauvegarder") }
            item {
                Column(Modifier.padding(horizontal = 20.dp)) {
                    GoogleTranslationAttribution()
                    Text(result!!.text, style = MaterialTheme.typography.bodyLarge)
                }
            }
            item { Notice("La VO et ses horodatages sont conservés. La VF suit les mêmes lignes ; aucun minutage de mots n’est fabriqué.") }
            item {
                Row(Modifier.padding(horizontal = 20.dp), verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(savingConfirmed, { savingConfirmed = it }, Modifier.testTag("translation_save_consent"))
                    Text("Conserver cette VO et remplacer ma VF par cette proposition.", style = MaterialTheme.typography.bodySmall)
                }
            }
            item { WorkStatus(saveWork) }
            item {
                Button({ saveWork.run {
                    val source = Credit(engine, "https://translate.google.com/", details = "$language → fr · traduction locale par ligne ; horodatages repris de la VO, pas de minutage des mots français.").text()
                    vm.repository.mutate {
                        val current = snapshot().lyrics[track.id]
                        if (current?.original != localAtOpen && current?.original != original) throw RemoteFailure("La VO a changé pendant la traduction. Rien n’a été sauvegardé ; recommence avec le texte actuel.")
                        saveLyrics(track.id, (current?.takeIf { it.original == original } ?: sourceLyrics).copy(french = result!!.text, frenchSource = source))
                    }
                    vm.message("VF choisie sauvegardée hors ligne ; VO conservée")
                    onDismiss()
                } }, Modifier.fillMaxWidth().padding(horizontal = 20.dp), enabled = savingConfirmed && !work.busy && !saveWork.busy) {
                    Text("Choisir et sauvegarder cette VF")
                }
            }
        }
        item { Notice("ML Kit fonctionne sans envoyer les paroles à un service distant. Les lignes répétées sont traitées sans synchronisation mot à mot ; une traduction automatique peut perdre le contexte poétique.") }
    }
}
