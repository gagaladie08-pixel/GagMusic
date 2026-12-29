package com.gagmusic.app.ui.screens

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.view.WindowManager
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.SecureFlagPolicy
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.gagmusic.app.MainViewModel
import com.gagmusic.app.enrichment.*
import com.gagmusic.app.ui.components.*
import com.gagmusic.app.ui.theme.LocalUniverse
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import java.util.Locale

private enum class ApiSection(val label: String) {
    LISTENING("Écoute"), LIBRARY("Bibliothèque"), SERVICES("Services"), PRIVACY("Confidentialité")
}

@Composable
fun ApiSettingsScreen(vm: MainViewModel, onBack: () -> Unit) {
    val credentials by vm.credentials.status.collectAsStateWithLifecycle()
    val artistAutomation by vm.artistPreferences.state.collectAsStateWithLifecycle()
    val automaticLyrics by vm.lyricPreferences.automatic.collectAsStateWithLifecycle()
    val libraryRun by vm.automaticArtists.queue.collectAsStateWithLifecycle()
    val lyricLibraryRun by vm.automaticLibraryLyrics.state.collectAsStateWithLifecycle()
    val downloadedLanguages by vm.translation.downloadedLanguages.collectAsStateWithLifecycle()
    val packDownload by vm.translation.packDownload.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    var section by remember { mutableStateOf(ApiSection.SERVICES) }
    var packFilter by remember { mutableStateOf("") }
    var packsWifiOnly by remember { mutableStateOf(true) }
    var packsConsent by remember { mutableStateOf(false) }
    var deletingPacks by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<SecretSlot?>(null) }
    var deletingAll by remember { mutableStateOf(false) }
    var feedback by remember { mutableStateOf("") }
    var sourceDetails by remember { mutableStateOf(false) }
    val uri = LocalUriHandler.current
    val supportedPacks = remember { LocalTranslation.supportedLanguages() }

    LazyColumn(Modifier.fillMaxSize().testTag("api_settings"), contentPadding = PaddingValues(bottom = 24.dp)) {
        item {
            PageTitle("API et clés", "Réglages regroupés par usage") {
                IconButton(onBack) { Icon(Icons.Outlined.ArrowBack, "Retour") }
            }
        }
        item {
            ScrollableTabRow(selectedTabIndex = section.ordinal, edgePadding = 12.dp, modifier = Modifier.testTag("api_sections")) {
                ApiSection.entries.forEach { destination ->
                    Tab(
                        selected = section == destination,
                        onClick = { section = destination },
                        text = { Text(destination.label, maxLines = 1) },
                        modifier = Modifier.testTag("api_tab_${destination.name.lowercase()}"),
                    )
                }
            }
        }
        when (section) {
            ApiSection.LISTENING -> {
                item { ShortIntro("Pendant l’écoute", "Les recherches activées démarrent dès qu’Internet est disponible. Elles continuent pendant la lecture.") }
                item {
                    SettingSwitch("Paroles", "Morceau en cours prioritaire ; les autres suivent, des ajouts récents aux plus anciens.", automaticLyrics,
                        { vm.lyricPreferences.automatic(it) }, "automatic_lyrics")
                }
                item {
                    SettingSwitch("Biographies", "Artistes classés selon leur nombre de titres. Un texte choisi reste intact.", artistAutomation.biography,
                        { vm.artistPreferences.biography(it) }, "automatic_artist_biography")
                }
                item { DetailDisclosure("Quelles données partent ?", "Uniquement les métadonnées utiles à la recherche (titre, artiste, album ou durée selon le service). Aucun audio, historique ou envoi de la bibliothèque complète. Les champs choisis ou verrouillés ne sont pas remplacés.") }
            }
            ApiSection.LIBRARY -> {
                item { ShortIntro("Toute la bibliothèque", "Les paroles manquantes sont traitées par date d’ajout ; les artistes par nombre de titres décroissant.") }
                if (lyricLibraryRun.total > 0) item {
                    RunStatus("Paroles", lyricLibraryRun.done, lyricLibraryRun.total, lyricLibraryRun.current,
                        lyricLibraryRun.running, lyricLibraryRun.lastNote)
                }
                item {
                    Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 4.dp)) {
                        Text("La connexion ne lance plus automatiquement une recherche sur toute la bibliothèque. La recherche complète est volontaire et peut être arrêtée.", style = MaterialTheme.typography.bodySmall)
                        TextButton(
                            onClick = { if (lyricLibraryRun.running) vm.stopLibraryLyrics() else vm.startLibraryLyrics() },
                            modifier = Modifier.testTag("library_lyrics"),
                        ) { Text(if (lyricLibraryRun.running) "Arrêter la recherche" else "Lancer la recherche des paroles") }
                    }
                }
                item {
                    OutlinedCard(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp)) {
                        Column(Modifier.padding(16.dp)) {
                            Text("Biographies et portraits", style = MaterialTheme.typography.titleMedium)
                            Text("Artistes les plus présents en premier. Les champs manuels et verrouillés sont ignorés.", style = MaterialTheme.typography.bodySmall)
                            Spacer(Modifier.height(8.dp))
                            val running = libraryRun?.running == true
                            TextButton({ if (running) vm.stopLibraryPhotos() else vm.startLibraryPhotos() }, Modifier.testTag("library_photos")) {
                                Text(if (running) "Arrêter" else "Reprendre la file")
                            }
                        }
                    }
                }
                libraryRun?.takeIf { it.total > 0 }?.let { run ->
                    item { RunStatus("Artistes", run.done, run.total, run.current, run.running, run.lastNote) }
                }
                item { Text("Biographies et portraits admissibles peuvent être recherchés pendant l’écoute, uniquement si vous l’avez autorisé. Vos choix manuels restent prioritaires ; sources et crédits sont conservés hors ligne.", Modifier.padding(horizontal = 18.dp, vertical = 8.dp), style = MaterialTheme.typography.bodySmall) }
            }
            ApiSection.SERVICES -> {
                item { ShortIntro("Services et clés", "Les clés sont facultatives. Une clé enregistrée n’est pas testée automatiquement.") }
                item {
                    OutlinedCard(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 5.dp)) {
                        Column(Modifier.padding(14.dp)) {
                            Text("Sources utilisées", style = MaterialTheme.typography.titleSmall)
                            Text("Paroles et métadonnées utilisent d’abord les services publics sans clé. Les autres sources restent optionnelles.", style = MaterialTheme.typography.bodySmall)
                            TextButton({ sourceDetails = !sourceDetails }) { Text(if (sourceDetails) "Masquer les détails" else "Détails des sources") }
                            if (sourceDetails) {
                                Text("Paroles : LRCLIB, lrc.red et LiriQo pour l’automatique ; autres sources seulement si proposées. Artistes : MusicBrainz, Wikidata, Wikipédia FR, Commons et Openverse. iTunes et pochettes sont lancés après un choix explicite.", style = MaterialTheme.typography.bodySmall)
                                Text("Genius, Discogs et TheAudioDB ne collectent pas de portraits. fanart.tv reste conditionnel. Aucun connecteur privé de plateforme n’est activé.", style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
                item { SectionHeader("Packs de traduction · langue vers français") }
                item { Text("Télécharge chaque langue une seule fois. La traduction reste sur l’appareil. ML Kit ne communique pas la taille ni les octets restants : l’avancement est donc indiqué par modèle, sans faux pourcentage.", Modifier.padding(horizontal = 18.dp), style = MaterialTheme.typography.bodySmall) }
                item {
                    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(packsConsent, { packsConsent = it }, Modifier.testTag("translation_packs_consent"))
                            Text("J’accepte l’activation de ML Kit et ses diagnostics déclarés pour gérer les packs.", style = MaterialTheme.typography.bodySmall)
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(packsWifiOnly, { packsWifiOnly = it }, Modifier.testTag("translation_packs_wifi"))
                            Text("Télécharger en Wi-Fi uniquement", style = MaterialTheme.typography.bodySmall)
                        }
                        OutlinedTextField(packFilter, { packFilter = it }, Modifier.fillMaxWidth().testTag("translation_pack_search"),
                            singleLine = true, label = { Text("Filtrer les langues") })
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            TextButton({ if (packsConsent) vm.refreshTranslationPacks() },
                                enabled = packsConsent && packDownload.phase !in setOf(PackDownloadPhase.DOWNLOADING, PackDownloadPhase.DELETING),
                                modifier = Modifier.testTag("translation_packs_refresh")) { Text("Actualiser") }
                            TextButton({ if (packsConsent) deletingPacks = true },
                                enabled = packsConsent && packDownload.phase !in setOf(PackDownloadPhase.DOWNLOADING, PackDownloadPhase.DELETING),
                                modifier = Modifier.testTag("translation_packs_delete")) { Text("Supprimer les packs") }
                        }
                    }
                }
                if (packDownload.phase in setOf(PackDownloadPhase.DOWNLOADING, PackDownloadPhase.DELETING, PackDownloadPhase.FAILED)) item {
                    Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 6.dp)) {
                        if (packDownload.phase == PackDownloadPhase.DOWNLOADING || packDownload.phase == PackDownloadPhase.DELETING)
                            LinearProgressIndicator(Modifier.fillMaxWidth())
                        Text(when {
                            packDownload.phase == PackDownloadPhase.DELETING -> "Suppression des modèles…"
                            packDownload.phase == PackDownloadPhase.FAILED -> "Téléchargement non confirmé · ${packDownload.sourceName}"
                            packDownload.totalModels == 0 -> "${packDownload.sourceName} · préparation du pack…"
                            else -> "${packDownload.sourceName} · modèles ${packDownload.completedModels}/${packDownload.totalModels}${packDownload.currentModelCode.takeIf(String::isNotBlank)?.let { " · $it → français" }.orEmpty()}"
                        }, style = MaterialTheme.typography.labelMedium)
                        if (packDownload.note.isNotBlank()) Text(packDownload.note, style = MaterialTheme.typography.labelSmall)
                    }
                }
                items(supportedPacks.filter { it.frenchName.contains(packFilter, true) || it.code.contains(packFilter, true) }, key = { "translation_pack_${it.code}" }) { language ->
                    val ready = language.code in downloadedLanguages
                    ListItem(
                        headlineContent = { Text(language.frenchName.replaceFirstChar { it.titlecase(Locale.FRENCH) }) },
                        supportingContent = { Text(if (language.code == "en") "Anglais intégré · modèle français requis" else "${language.code} → fr · ${if (ready) "pack prêt" else "pack absent"}") },
                        trailingContent = {
                            TextButton(onClick = { if (packsConsent && packDownload.phase !in setOf(PackDownloadPhase.DOWNLOADING, PackDownloadPhase.DELETING))
                                vm.downloadTranslationPack(language.code, packsWifiOnly) },
                                enabled = packsConsent && packDownload.phase !in setOf(PackDownloadPhase.DOWNLOADING, PackDownloadPhase.DELETING),
                                modifier = Modifier.testTag("translation_pack_${language.code}")) {
                                Text(if (ready) "Téléchargé" else "Télécharger")
                            }
                        },
                    )
                }
                if (feedback.isNotBlank()) item { Notice(feedback) }
                items(SecretSlot.entries, key = { it.name }) { slot ->
                    OutlinedCard(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp).testTag("credential_${slot.name}")) {
                        Column(Modifier.padding(12.dp)) {
                            Text(slot.label, style = MaterialTheme.typography.titleSmall)
                            Text(slot.help, style = MaterialTheme.typography.bodySmall)
                            val status = credentials[slot] ?: CredentialStatus.ABSENT
                            Text(when (status) {
                                CredentialStatus.STORED -> "Enregistré · non testé"
                                CredentialStatus.UNREADABLE -> "Illisible · ressaisir ou supprimer"
                                else -> "Non renseigné"
                            }, style = MaterialTheme.typography.labelSmall, modifier = Modifier.testTag("credential_status_${slot.name}"))
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                TextButton({ editing = slot }, Modifier.testTag("credential_edit_${slot.name}")) {
                                    Text(if (status == CredentialStatus.ABSENT) "Ajouter" else "Remplacer")
                                }
                                if (status != CredentialStatus.ABSENT) TextButton({ scope.launch {
                                    try { vm.credentials.remove(slot); feedback = "Identifiant supprimé de ce téléphone." }
                                    catch (e: Exception) { feedback = e.publicMessage() }
                                } }, Modifier.testTag("credential_delete_${slot.name}")) { Text("Supprimer") }
                                TextButton({ runCatching { uri.openUri(slot.website) }.onFailure { feedback = "Aucun navigateur disponible." } }) { Text("Site") }
                            }
                        }
                    }
                }
            }
            ApiSection.PRIVACY -> {
                item { ShortIntro("Confidentialité et sécurité", "La musique et les enrichissements sauvegardés restent sur cet appareil.") }
                item { DetailDisclosure("Données transmises", "Quand une recherche est activée et qu’Internet est disponible, seuls les champs nécessaires à la requête sont transmis au fournisseur concerné. Aucun audio, historique d’écoute ni liste de bibliothèque n’est envoyé automatiquement. La traduction ML Kit est calculée sur l’appareil, après activation volontaire.") }
                item { DetailDisclosure("Clés enregistrées", "Chiffrement AES-GCM avec Android Keystore. Les valeurs ne sont pas intégrées à l’APK ni restaurées après fermeture. La saisie est masquée et protégée contre les captures. Cela ne protège pas un appareil compromis.") }
                item {
                    OutlinedCard(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 5.dp)) {
                        Column(Modifier.padding(14.dp)) {
                            Text("Traduction locale facultative", style = MaterialTheme.typography.titleSmall)
                            Text("ML Kit traduit sur l’appareil ; ses diagnostics Google sont décrits dans la documentation.", style = MaterialTheme.typography.bodySmall)
                            TextButton({ runCatching { uri.openUri("https://developers.google.com/ml-kit/android-data-disclosure") } }) { Text("Confidentialité ML Kit") }
                            TextButton({ runCatching { uri.openUri("https://cloud.google.com/translate") } }) { Text("À propos de Google Translate") }
                        }
                    }
                }
                if (feedback.isNotBlank()) item { Notice(feedback) }
                item {
                    OutlinedButton({ deletingAll = true }, Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp).testTag("delete_all_credentials")) {
                        Text("Effacer tous les identifiants")
                    }
                }
            }
        }
    }
    editing?.let { slot -> CredentialEditor(slot, vm, { editing = null }) {
        feedback = "Identifiant chiffré et enregistré uniquement sur ce téléphone. Aucun test réseau effectué."
        editing = null
    } }
    if (deletingPacks) AlertDialog(
        onDismissRequest = { deletingPacks = false },
        title = { Text("Supprimer les packs de langue ?") },
        text = { Text("Les modèles ML Kit téléchargés seront retirés de cet appareil. Les VF déjà sauvegardées ne seront pas supprimées.") },
        confirmButton = { TextButton({ deletingPacks = false; vm.deleteTranslationPacks() }, modifier = Modifier.testTag("translation_packs_delete_confirm")) { Text("Supprimer") } },
        dismissButton = { TextButton({ deletingPacks = false }) { Text("Annuler") } },
    )
    if (deletingAll) AlertDialog(
        onDismissRequest = { deletingAll = false },
        title = { Text("Effacer tous les identifiants ?") },
        text = { Text("Les clés et le courriel lrc.red seront retirés de ce téléphone. Vos musiques et contenus sauvegardés seront conservés. Cela ne révoque pas les clés chez les fournisseurs.") },
        confirmButton = { TextButton({ scope.launch {
            try { vm.credentials.clear(); feedback = "Tous les identifiants locaux ont été effacés." }
            catch (e: Exception) { feedback = e.publicMessage() }
            deletingAll = false
        } }) { Text("Tout effacer") } },
        dismissButton = { TextButton({ deletingAll = false }) { Text("Annuler") } },
    )
}

@Composable
private fun ShortIntro(title: String, description: String) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 12.dp)) {
        Text(title, style = MaterialTheme.typography.titleLarge)
        Spacer(Modifier.height(4.dp))
        Text(description, style = MaterialTheme.typography.bodySmall, color = LocalUniverse.current.text.copy(alpha = .76f))
    }
}

@Composable
private fun SettingSwitch(title: String, description: String, checked: Boolean, onChecked: (Boolean) -> Unit, tag: String) {
    ListItem(
        headlineContent = { Text(title) },
        supportingContent = { Text(description, maxLines = 2) },
        trailingContent = { Switch(checked, onChecked, Modifier.testTag(tag)) },
    )
}

@Composable
private fun DetailDisclosure(title: String, details: String) {
    var expanded by remember(title) { mutableStateOf(false) }
    OutlinedCard(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 5.dp)) {
        Column(Modifier.padding(horizontal = 14.dp, vertical = 8.dp)) {
            TextButton(onClick = { expanded = !expanded }, contentPadding = PaddingValues(horizontal = 0.dp)) {
                Text(if (expanded) "− $title" else "+ $title")
            }
            if (expanded) Text(details, style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
private fun RunStatus(label: String, done: Int, total: Int, current: String, running: Boolean, note: String) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 5.dp)) {
        if (running) LinearProgressIndicator(progress = { done.toFloat() / total.coerceAtLeast(1) }, modifier = Modifier.fillMaxWidth())
        Text("$label · $done / $total${if (current.isNotBlank() && running) " · $current" else ""}", style = MaterialTheme.typography.labelMedium)
        if (note.isNotBlank()) Text(note, style = MaterialTheme.typography.labelSmall, color = LocalUniverse.current.text.copy(alpha = .65f))
    }
}

private fun Context.activity(): Activity? = when (this) { is Activity -> this; is ContextWrapper -> baseContext.activity(); else -> null }

@Composable
private fun CredentialEditor(slot: SecretSlot, vm: MainViewModel, onDismiss: () -> Unit, onSaved: () -> Unit) {
    var input by remember(slot) { mutableStateOf("") }
    var visible by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val window = LocalContext.current.activity()?.window
    DisposableEffect(lifecycle, window) {
        val alreadySecure = window?.attributes?.flags?.and(WindowManager.LayoutParams.FLAG_SECURE) != 0
        window?.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        val observer = LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_STOP) { input = ""; visible = false } }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer); if (!alreadySecure) window?.clearFlags(WindowManager.LayoutParams.FLAG_SECURE) }
    }
    AlertDialog(onDismissRequest = { if (!busy) { input = ""; onDismiss() } }, properties = DialogProperties(securePolicy = SecureFlagPolicy.SecureOn),
        title = { Text(slot.label) }, text = {
            Column {
                Text(slot.help, style = MaterialTheme.typography.bodySmall)
                Spacer(Modifier.height(14.dp))
                OutlinedTextField(input, { input = it.take(4096); error = "" }, Modifier.fillMaxWidth().testTag("credential_input"), singleLine = true,
                    label = { Text("Nouvelle valeur · jamais affichée ensuite") }, enabled = !busy,
                    visualTransformation = if (visible) VisualTransformation.None else PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, keyboardType = KeyboardType.Password),
                    trailingIcon = { IconButton({ visible = !visible }) { Icon(if (visible) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility, if (visible) "Masquer la saisie" else "Voir la saisie") } })
                if (error.isNotBlank()) Text(error, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                Text("Aucun appel de vérification. Aucun mot de passe de compte à saisir ici.", style = MaterialTheme.typography.bodySmall)
            }
        }, confirmButton = { TextButton({
            scope.launch {
                busy = true
                try { vm.credentials.save(slot, input); input = ""; onSaved() }
                catch (cancelled: CancellationException) { throw cancelled }
                catch (e: Exception) { error = e.publicMessage() }
                finally { busy = false }
            }
        }, enabled = !busy && input.isNotBlank(), modifier = Modifier.testTag("credential_save")) { Text(if (busy) "Chiffrement…" else "Enregistrer") } },
        dismissButton = { TextButton({ input = ""; onDismiss() }, enabled = !busy) { Text("Annuler") } })
}
