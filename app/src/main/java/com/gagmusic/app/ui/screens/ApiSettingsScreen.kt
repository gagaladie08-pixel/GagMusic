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
    val scope = rememberCoroutineScope()
    var section by remember { mutableStateOf(ApiSection.LISTENING) }
    var editing by remember { mutableStateOf<SecretSlot?>(null) }
    var deletingAll by remember { mutableStateOf(false) }
    var feedback by remember { mutableStateOf("") }
    var sourceDetails by remember { mutableStateOf(false) }
    val uri = LocalUriHandler.current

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
                item {
                    SettingSwitch("Portraits", "Attribution automatique seulement si l’identité et la licence sont vérifiées.", artistAutomation.portrait,
                        { vm.artistPreferences.portrait(it) }, "automatic_artist_portrait")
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
                item { DetailDisclosure("Données transmises", "Quand une recherche est activée et qu’Internet est disponible, seuls les champs nécessaires à la requête sont transmis au fournisseur concerné. Aucun audio, historique d’écoute ni liste de bibliothèque n’est envoyé automatiquement. Azure demande une confirmation distincte.") }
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
    if (deletingAll) AlertDialog(
        onDismissRequest = { deletingAll = false },
        title = { Text("Effacer tous les identifiants ?") },
        text = { Text("Les clés, la région Azure et le courriel lrc.red seront retirés de ce téléphone. Vos musiques et contenus sauvegardés seront conservés. Cela ne révoque pas les clés chez les fournisseurs.") },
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
        }, enabled = !busy && (input.isNotBlank() || slot == SecretSlot.AZURE_REGION), modifier = Modifier.testTag("credential_save")) { Text(if (busy) "Chiffrement…" else "Enregistrer") } },
        dismissButton = { TextButton({ input = ""; onDismiss() }, enabled = !busy) { Text("Annuler") } })
}
