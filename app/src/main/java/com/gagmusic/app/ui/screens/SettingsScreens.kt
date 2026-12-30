package com.gagmusic.app.ui.screens

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.gagmusic.app.ui.rememberKeptListState
import com.gagmusic.app.ui.ListScreenKeys
import com.gagmusic.app.BuildConfig
import com.gagmusic.app.MainViewModel
import com.gagmusic.app.data.*
import com.gagmusic.app.ui.components.*
import com.gagmusic.app.ambient.openFullScreenIntentSettings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import com.novastats.app.domain.ScrobbleRules
import java.time.LocalDate
import com.gagmusic.app.ui.theme.LocalUniverse

@Composable
fun SettingsScreen(data: LocalData, vm: MainViewModel, onBack: () -> Unit, onAppearance: () -> Unit, onHidden: () -> Unit, onHistory: () -> Unit, onSystem: () -> Unit, onNotifications: () -> Unit, onApi: () -> Unit,
                   artistSplit: ArtistSplit = ArtistSplit.SMART, onArtistSplit: (ArtistSplit) -> Unit = {},
                   onDiagnostic: () -> Unit = {}, onAmbient: () -> Unit = {}, onFilRouge: () -> Unit = {}) {
    val context = LocalContext.current
    var aboutOpen by rememberSaveable { mutableStateOf(false) }
    if (aboutOpen) {
        AboutScreen { aboutOpen = false }
        return
    }
    if (artistsPageOpen) {
        ArtistsScreen(artistSplit, onArtistSplit, onDiagnostic) { artistsPageOpen = false }
        return
    }
    val access = rememberAccessState()
    LazyColumn(Modifier.fillMaxSize().testTag("settings_list"), state = rememberKeptListState("settings"), contentPadding = PaddingValues(bottom = 24.dp)) {
        item { SettingsHeader("Réglages", "GagMusic ${BuildConfig.VERSION_NAME} · version de test", onBack) }
        item { UniverseCard(onAppearance) }
        item {
            SettingsSection("Apparence") {
                SettingRow(RowLabel("Paroles en veille", "Sur l’écran verrouillé", Icons.Outlined.DarkMode), onClick = onAmbient)
                FloatingLyricsSetting()
            }
        }
        item {
            SettingsSection("Bibliothèque") {
                SettingRow(RowLabel("Relire la bibliothèque", "Sans toucher aux fichiers", Icons.Outlined.Refresh)) { vm.repository.refresh(); vm.message("Actualisation de la bibliothèque demandée") }
                SettingRow(RowLabel("Morceaux masqués", "Fichiers conservés", Icons.Outlined.VisibilityOff), "${data.hidden.size}", onHidden)
                SettingRow(RowLabel("Artistes", "Crédits et diagnostic", Icons.Outlined.PeopleOutline)) { artistsPageOpen = true }
                SettingRow(RowLabel("Fil Rouge", "Thèmes des paroles · modèles à télécharger", Icons.Outlined.Timeline), onClick = onFilRouge)
            }
        }
        item { SettingsSection("Écoute") { ListenThresholdSetting() } }
        item { HistoryCard(data, vm, onHistory) }
        item {
            SettingsSection("Connexions et autorisations") {
                SettingRow(RowLabel("API et clés", "Enrichissement sur Internet · clés chiffrées", Icons.Outlined.Key), onClick = onApi)
                SettingRow(RowLabel("Autorisation de notification", "Commandes de lecture et écran verrouillé", Icons.Outlined.NotificationsNone), accessLabel(access.notifications), onNotifications)
                SettingRow(RowLabel("Autorisations Android", "Gérer l’accès à votre musique", Icons.Outlined.Security), accessLabel(access.music), onSystem)
            }
        }
        item {
            SettingsSection("À propos") {
                SettingRow(RowLabel("Revoir l’introduction", "Les 7 scènes du premier lancement", Icons.Outlined.PlayCircle)) { com.gagmusic.app.ui.onboarding.replayOnboarding(context) }
                SettingRow(RowLabel("À propos", "Confidentialité et licences", Icons.Outlined.Description)) { aboutOpen = true }
            }
        }
        if (BuildConfig.DEBUG) item { SettingsSection("Développeur") { DemoModeSetting(vm) } }
    }
}

/** Kept outside the composition: opening the diagnostic and coming back returns to this page. */
private var artistsPageOpen by mutableStateOf(false)

@Composable
private fun ArtistsScreen(artistSplit: ArtistSplit, onArtistSplit: (ArtistSplit) -> Unit, onDiagnostic: () -> Unit, onBack: () -> Unit) {
    var artistSplitOpen by remember { mutableStateOf(false) }
    BackHandler(onBack = onBack)
    Column(Modifier.fillMaxSize().testTag("artists_page")) {
        SettingsHeader("Artistes", "Crédits et diagnostic", onBack)
        SettingsCard {
            SettingRow(RowLabel("Crédits d’artistes", artistSplit.label, Icons.Outlined.PeopleOutline)) { artistSplitOpen = true }
            SettingRow(RowLabel("Diagnostic des artistes", "Caractères invisibles, espaces, noms inversés", Icons.Outlined.Info), onClick = onDiagnostic)
        }
    }
    if (artistSplitOpen) AlertDialog(
        onDismissRequest = { artistSplitOpen = false },
        title = { Text("Crédits d’artistes") },
        text = {
            Column {
                Text("Comment la bibliothèque sépare les interprètes d’un même titre.", style = MaterialTheme.typography.bodyMedium)
                Spacer(Modifier.height(12.dp))
                ArtistSplit.entries.forEach { option ->
                    Row(Modifier.fillMaxWidth().clickable { onArtistSplit(option); artistSplitOpen = false }
                        .padding(vertical = 10.dp).testTag("artist_split_${option.name}"), verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(selected = artistSplit == option, onClick = { onArtistSplit(option); artistSplitOpen = false })
                        Column(Modifier.padding(start = 8.dp)) {
                            Text(option.label, style = MaterialTheme.typography.titleSmall)
                            Text(
                                when (option) {
                                    ArtistSplit.SMART -> "« Rihanna, Drake » devient deux fiches. Virgules, &, ;, // et feat. sont coupés."
                                    ArtistSplit.TAG -> "Chaque morceau garde exactement le texte de son tag, même s’il cite deux personnes."
                                },
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton({ artistSplitOpen = false }) { Text("Fermer") } },
    )
}

private data class AccessState(val notifications: Boolean, val music: Boolean)

private fun readAccess(context: android.content.Context): AccessState {
    val permission = if (android.os.Build.VERSION.SDK_INT >= 33) android.Manifest.permission.READ_MEDIA_AUDIO
    else android.Manifest.permission.READ_EXTERNAL_STORAGE
    return AccessState(
        notifications = androidx.core.app.NotificationManagerCompat.from(context).areNotificationsEnabled(),
        music = context.checkSelfPermission(permission) == android.content.pm.PackageManager.PERMISSION_GRANTED,
    )
}

/** Read again on every resume, so that a change made in Android's settings shows at once. */
@Composable
private fun rememberAccessState(): AccessState {
    val context = LocalContext.current
    var access by remember { mutableStateOf(readAccess(context)) }
    LifecycleResumeEffect(Unit) {
        access = readAccess(context)
        onPauseOrDispose {}
    }
    return access
}

private fun accessLabel(granted: Boolean) = if (granted) "Autorisé" else "Requis"

@Composable
private fun AboutScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    var licenceDirectory by remember { mutableStateOf<String?>(null) }
    var licenceText by remember { mutableStateOf<String?>(null) }
    BackHandler(onBack = onBack)
    LazyColumn(Modifier.fillMaxSize().testTag("about_list"), contentPadding = PaddingValues(bottom = 24.dp)) {
        item { SettingsHeader("À propos", "GagMusic ${BuildConfig.VERSION_NAME}", onBack) }
        item { SectionHeader("Privé par construction") }
        item { Notice("La lecture reste locale et sans compte obligatoire. Les recherches activées démarrent automatiquement quand Internet est disponible ; seuls les champs nécessaires sont envoyés au service concerné. Aucun audio, historique ni bibliothèque complète n’est transmis. ML Kit peut émettre les diagnostics Google déclarés après activation. Les sauvegardes automatiques Android sont désactivées.") }
        item {
            SettingsSection("Licences") {
                SettingRow(RowLabel("Licences des polices", "25 familles embarquées · OFL / Ubuntu Font Licence", Icons.Outlined.Description)) { licenceDirectory = "font-licenses" }
                SettingRow(RowLabel("Bibliothèques principales", "AndroidX, Media3, Kotlin, Coil et Guava", Icons.Outlined.Description)) { licenceDirectory = "third-party" }
            }
        }
        item { Notice("APK de test signé automatiquement, pas une version de production. Les signatures des compilations peuvent différer ; conservez vos données avant toute désinstallation. Les réglages et enrichissements sont stockés seulement dans GagMusic.") }
    }
    licenceDirectory?.let { directory -> AlertDialog(onDismissRequest = { licenceDirectory = null }, title = { Text(if (directory == "font-licenses") "Polices libres" else "Bibliothèques principales") }, text = {
        LazyColumn { items(context.assets.list(directory)?.filter { it.endsWith(".txt") }?.toList().orEmpty()) { name -> TextButton({ licenceText = context.assets.open("$directory/$name").bufferedReader().use { it.readText() } }) { Text(name.removeSuffix(".txt")) } } }
    }, confirmButton = { TextButton({ licenceDirectory = null }) { Text("Fermer") } }) }
    licenceText?.let { text -> AlertDialog(onDismissRequest = { licenceText = null }, title = { Text("Licence de la police") }, text = { LazyColumn { item { Text(text, style = MaterialTheme.typography.bodySmall) } } }, confirmButton = { TextButton({ licenceText = null }) { Text("Fermer") } }) }
}

@Composable
private fun HistoryCard(data: LocalData, vm: MainViewModel, onHistory: () -> Unit) {
    val (export, import) = rememberHistoryTransfer(data, vm)
    SettingsCard(Modifier.padding(top = 20.dp)) {
        Column(Modifier.fillMaxWidth().clickable(onClick = onHistory).padding(horizontal = 18.dp, vertical = 14.dp)) {
            Text("${data.events.size}", style = MaterialTheme.typography.displaySmall, color = LocalUniverse.current.accent)
            Text("écoutes dans l’historique local  ›", style = MaterialTheme.typography.titleSmall)
        }
        Column(Modifier.padding(start = 18.dp, end = 18.dp, bottom = 16.dp)) {
            Text("Sauvegarde en JSON non chiffré. L’import fusionne, ignore les doublons et ne remplace rien.", style = MaterialTheme.typography.bodySmall)
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Button(export, Modifier.weight(1f).testTag("history_export")) { Icon(Icons.Outlined.FileDownload, null); Spacer(Modifier.width(6.dp)); Text("Exporter") }
                OutlinedButton(import, Modifier.weight(1f).testTag("history_import")) { Icon(Icons.Outlined.FileUpload, null); Spacer(Modifier.width(6.dp)); Text("Importer") }
            }
        }
    }
}

/** Returns the two actions "export" and "import", each opening the system file picker. */
@Composable
private fun rememberHistoryTransfer(data: LocalData, vm: MainViewModel): Pair<() -> Unit, () -> Unit> {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val exportHistory = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) scope.launch {
            runCatching {
                val json = vm.exportListenHistoryJson()
                withContext(Dispatchers.IO) {
                    val output = context.contentResolver.openOutputStream(uri, "wt")
                        ?: error("Impossible d’ouvrir le fichier de destination.")
                    output.use { it.write(json.toByteArray(Charsets.UTF_8)) }
                }
                data.events.size
            }.onSuccess { count -> vm.message("Export terminé : $count écoute(s) enregistrée(s) dans le fichier JSON.") }
                .onFailure { error -> vm.message("Export impossible : ${error.message ?: "erreur d’écriture"}") }
        }
    }
    val importHistory = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            runCatching {
                val json = withContext(Dispatchers.IO) {
                    val input = context.contentResolver.openInputStream(uri)
                        ?: error("Impossible de lire ce fichier.")
                    input.use { stream ->
                        val bytes = ByteArrayOutputStream()
                        val buffer = ByteArray(16 * 1024)
                        var total = 0
                        while (true) {
                            val read = stream.read(buffer)
                            if (read < 0) break
                            total += read
                            require(total <= ListenHistoryBackupCodec.MAX_BYTES) { "Le fichier dépasse la limite de 50 Mo." }
                            bytes.write(buffer, 0, read)
                        }
                        bytes.toByteArray().toString(Charsets.UTF_8)
                    }
                }
                vm.importListenHistoryJson(json)
            }.onSuccess { result ->
                vm.message("Import terminé : ${result.imported} écoute(s) ajoutée(s), ${result.skippedDuplicates} doublon(s) ignoré(s), ${result.unmatched} écoute(s) sans morceau correspondant.")
            }.onFailure { error -> vm.message("Import impossible : ${error.message ?: "fichier invalide"}") }
        }
    }
    return Pair(
        { exportHistory.launch("gagmusic-ecoutes-${LocalDate.now()}.json") },
        { importHistory.launch(arrayOf("application/json", "text/plain")) },
    )
}

@Composable
private fun DemoModeSetting(vm: MainViewModel) {
    val demo by vm.demoMode.collectAsStateWithLifecycle()
    val label = RowLabel("Mode démo de la file", "Sans audio : la file et ses gestes fonctionnent sans bibliothèque.", Icons.Outlined.SmartToy)
    SettingsRowLayout(label, Modifier.clickable { vm.useSandbox(!demo) }) {
        Switch(demo, { vm.useSandbox(it) }, modifier = Modifier.testTag("settings_demo_mode"))
    }
}

@Composable
private fun FloatingLyricsSetting() {
    val context = LocalContext.current
    val prefs = remember { com.gagmusic.app.playback.PlayerPrefs(context) }
    var enabled by remember { mutableStateOf(prefs.floatingLyrics) }
    fun change(value: Boolean) { enabled = value; prefs.floatingLyrics = value }
    val label = RowLabel("Fenêtre flottante", "Paroles en direct en quittant le lecteur", Icons.Outlined.PictureInPicture)
    SettingsRowLayout(label, Modifier.clickable { change(!enabled) }.testTag("settings_floating_lyrics")) { Switch(enabled, ::change) }
}

@Composable
private fun ListenThresholdSetting() {
    val app = LocalContext.current.applicationContext as? com.gagmusic.app.GagApplication ?: return
    val selected by app.settings.thresholdSec.collectAsStateWithLifecycle(initialValue = ScrobbleRules.DEFAULT_THRESHOLD_SEC)
    val scope = rememberCoroutineScope()
    Column(Modifier.fillMaxWidth().padding(14.dp)) {
        Text("Durée pour compter une écoute", style = MaterialTheme.typography.titleSmall)
        Text("Même règle pour GagMusic et Stats. Un titre plus court compte s’il est écouté jusqu’au bout.", style = MaterialTheme.typography.bodySmall)
        Spacer(Modifier.height(10.dp))
        ThresholdSelector(ScrobbleRules.ALLOWED_THRESHOLDS_SEC.toList(), selected) { scope.launch { app.settings.setThreshold(it) } }
    }
}

@Composable
fun HiddenScreen(allTracks: List<Track>, data: LocalData, vm: MainViewModel, onBack: () -> Unit) {
    val hidden = allTracks.filter { it.id in data.hidden }
    LazyColumn(Modifier.fillMaxSize(), state = rememberKeptListState(ListScreenKeys.HIDDEN)) {
        item { PageTitle("Morceaux masqués", "Réafficher ne modifie aucun fichier") { IconButton(onBack) { Icon(Icons.Outlined.ArrowBack, "Retour") } } }
        if (hidden.isEmpty()) item { EmptyState("Rien à réafficher", "Les morceaux cachés apparaîtront ici lorsqu’ils seront accessibles.", Icons.Outlined.VisibilityOff) }
        items(hidden, key = { it.id }) { track -> ListItem(headlineContent = { Text(track.title) }, supportingContent = { Text(track.artist) }, leadingContent = { Artwork(track.artwork, track.title, Modifier.size(46.dp)) }, trailingContent = { IconButton({ vm.unhide(track) }) { Icon(Icons.Outlined.Visibility, "Réafficher ${track.title}") } }) }
    }
}

@Composable
fun HistoryScreen(tracks: List<Track>, data: LocalData, onBack: () -> Unit, onPlay: (Track) -> Unit) {
    val byId = remember(tracks) { tracks.associateBy { it.id } }
    val displayed = data.events.filter { it.trackId in byId }
    val unavailable = data.events.count { it.trackId !in byId && it.trackId !in data.hidden }
    LazyColumn(Modifier.fillMaxSize(), state = rememberKeptListState(ListScreenKeys.HISTORY)) {
        item { PageTitle("Historique", "Uniquement les écoutes validées · conservées localement") { IconButton(onBack) { Icon(Icons.Outlined.ArrowBack, "Retour") } } }
        if (unavailable > 0) item { Notice("$unavailable événement(s) de fichiers non affichables conservé(s). Leurs lignes ne sont pas proposées à la lecture ; les événements ne sont pas effacés.") }
        if (displayed.isEmpty()) item { EmptyState("L’histoire reste à écrire", "Écoutez un morceau assez longtemps pour le valider. Les pauses et déplacements du curseur n’ajoutent pas de temps.", Icons.Outlined.History) }
        items(displayed, key = { it.id }) { event ->
            byId[event.trackId]?.let { track -> ListItem(headlineContent = { Text(track.title, maxLines = 1) }, supportingContent = { Text("${track.artist}\n${event.localDate} · ${java.time.Instant.ofEpochMilli(event.at).atZone(java.time.ZoneId.of(event.zone)).toLocalTime().withSecond(0).withNano(0)} · ${event.zone}", style = MaterialTheme.typography.bodySmall) }, leadingContent = { Artwork(track.artwork, track.title, Modifier.size(48.dp)) }, modifier = Modifier.clickable { onPlay(track) }) }
        }
    }
}

/**
 * Everything about the night screen, in one place.
 *
 * Each choice is applied and stored immediately: a screen you only look at in the dark must not
 * depend on a "save" you forgot to press. The preview at the top uses the same rules the real
 * screen uses, so what is shown here is what will appear.
 */
@Composable
fun AmbientSettingsScreen(settings: com.gagmusic.app.ambient.AmbientSettings, onBack: () -> Unit, onPreview: () -> Unit, tileAvailable: Boolean) {
    val preferences by settings.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    // Read again on every return to the screen: the permission is granted in Android's own settings.
    var allowed by remember { mutableStateOf(canOpenFullScreen(context)) }
    LifecycleResumeEffect(Unit) {
        allowed = canOpenFullScreen(context)
        onPauseOrDispose {}
    }
    var detailsOpen by rememberSaveable { mutableStateOf(false) }
    LazyColumn(Modifier.fillMaxSize(), state = rememberKeptListState("ambient"), contentPadding = PaddingValues(bottom = 24.dp)) {
        item { SettingsHeader("Paroles en veille", "Sur l’écran verrouillé · jusqu’à ce que vous arrêtiez", onBack) }
        item { AmbientPreviewCard(onPreview) }
        item {
            SettingsSection("Quand il s’ouvre tout seul") {
                AmbientToggle(
                    "Dès que l’écran s’éteint pendant la lecture",
                    "Uniquement si le morceau a des paroles synchronisées.",
                    preferences.autoOpen, settings::autoOpen, "ambient_auto_open",
                )
                if (!allowed) FullScreenPermission { openFullScreenIntentSettings(context) }
            }
        }
        item {
            SettingsSection("Comment l’ouvrir") {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (tileAvailable) Text("• La tuile des réglages rapides")
                    Text("• Le bouton de la notification de lecture")
                    TextButton({ detailsOpen = !detailsOpen }, Modifier.testTag("ambient_more")) { Text(if (detailsOpen) "Réduire" else "En savoir plus") }
                    if (detailsOpen) AmbientDetails(tileAvailable)
                }
            }
        }
    }
}

/** A still picture of the night screen; touching it opens the real one. */
@Composable
private fun AmbientPreviewCard(onOpen: () -> Unit) {
    val accent = LocalUniverse.current.primary
    SettingsCard {
        Column(
            Modifier.fillMaxWidth().background(Color.Black).clickable(onClickLabel = "Ouvrir l’écran de veille", onClick = onOpen)
                .testTag("ambient_preview").padding(vertical = 28.dp, horizontal = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text("La ligne précédente", color = Color.White.copy(alpha = 0.5f), style = MaterialTheme.typography.bodyMedium)
            Text("La ligne en cours", color = Color.White, style = MaterialTheme.typography.headlineSmall)
            Box(Modifier.width(48.dp).height(3.dp).background(accent))
            Text("La ligne suivante", color = Color.White.copy(alpha = 0.5f), style = MaterialTheme.typography.bodyMedium)
            Text("Toucher pour ouvrir", color = Color.White.copy(alpha = 0.75f), style = MaterialTheme.typography.labelLarge)
        }
    }
}

private fun canOpenFullScreen(context: android.content.Context): Boolean =
    android.os.Build.VERSION.SDK_INT < 34 ||
        context.getSystemService(android.app.NotificationManager::class.java)?.canUseFullScreenIntent() == true

@Composable
private fun FullScreenPermission(onAllow: () -> Unit) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)) {
        Text("Autorisation requise", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.error)
        Spacer(Modifier.height(6.dp))
        Button(onAllow, Modifier.fillMaxWidth().testTag("ambient_allow_full_screen")) { Text("Autoriser Android à ouvrir l’écran") }
    }
}

@Composable
private fun AmbientDetails(tileAvailable: Boolean) {
    val style = MaterialTheme.typography.bodySmall
    if (tileAvailable) Text("La tuile n’est active que si un morceau joue avec des paroles connues. Android 16 la refuse parfois ; l’aperçu en haut de page ne dépend d’aucune autorisation.", style = style)
    else Text("Le volet des réglages rapides n’est pas accessible depuis cette version d’Android.", style = style)
    Text("Même avec l’autorisation, certains constructeurs refusent l’ouverture automatique.", style = style)
    Text("La veille reprend le mode immersif du lecteur, sans commandes. La luminosité suit l’heure : 30 % le matin, 40 % en journée, 20 % le soir, 15 % la nuit. Appui long ou retour pour quitter.", style = style)
    Text("Les paroles montrées sont celles du morceau en lecture. Un morceau masqué ne ressurgit jamais ici.", style = style)
}

@Composable
private fun AmbientToggle(title: String, subtitle: String, checked: Boolean, onChange: (Boolean) -> Unit, tag: String) {
    Row(Modifier.fillMaxWidth().clickable { onChange(!checked) }.padding(horizontal = 16.dp, vertical = 6.dp).testTag(tag), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(subtitle, style = MaterialTheme.typography.bodySmall)
        }
        Switch(checked, onChange)
    }
}
