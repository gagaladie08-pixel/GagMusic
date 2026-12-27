package com.gagmusic.app.ui.screens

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
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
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
                   onDiagnostic: () -> Unit = {}, onAmbient: () -> Unit = {}, onWrapped: (Int) -> Unit = {}, onFilRouge: () -> Unit = {}) {
    val context = LocalContext.current
    var licenceDirectory by remember { mutableStateOf<String?>(null) }
    var artistSplitOpen by remember { mutableStateOf(false) }
    var licenceText by remember { mutableStateOf<String?>(null) }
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
    LazyColumn(Modifier.fillMaxSize().testTag("settings_list"), state = rememberKeptListState("settings"), contentPadding = PaddingValues(bottom = 24.dp)) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onBack, Modifier.padding(start = 4.dp)) { Icon(Icons.Outlined.ArrowBack, "Retour") }
                PageTitle("Réglages", "GagMusic ${BuildConfig.VERSION_NAME} · version de test", Modifier.weight(1f))
            }
        }
        item { SettingsCategory("Apparence") }
        item { SettingRow("Votre univers", LocalUniverse.current.name, Icons.Outlined.Palette, onAppearance) }
        item { SettingRow("Paroles en veille", "Sur l’écran verrouillé, jusqu’à ce que vous arrêtiez", Icons.Outlined.DarkMode, onAmbient) }
        item { SettingsCategory("Bibliothèque") }
        item { SettingRow("Relire la bibliothèque", "Réindexer l’affichage, sans toucher aux fichiers", Icons.Outlined.Refresh) { vm.repository.refresh(); vm.message("Actualisation de la bibliothèque demandée") } }
        item { SettingRow("Morceaux masqués", "${data.hidden.size} référence(s) · fichiers conservés", Icons.Outlined.VisibilityOff, onHidden) }
        item { SettingRow("Crédits d’artistes", artistSplit.label, Icons.Outlined.PeopleOutline) { artistSplitOpen = true } }
        // A reading tool, not a repair: it shows why a name produces a second card instead of
        // letting the cause be guessed from a screenshot.
        item { SettingRow("Diagnostic des artistes", "Caractères invisibles, espaces, noms inversés", Icons.Outlined.Info, onDiagnostic) }
        item { SettingRow("Fil Rouge", "Thèmes des paroles · modèles à télécharger", Icons.Outlined.Timeline, onFilRouge) }
        item { SettingsCategory("Écoute et historique") }
        items(com.gagmusic.app.data.WrappedCalendar.settingsEditions(java.time.LocalDate.now())) { year ->
            SettingRow("Gag Wrapped $year", "Revivre votre année", Icons.Outlined.AutoAwesome, { onWrapped(year) })
        }
        item { ListenThresholdSetting() }
        item { SettingRow("Historique local", "Vos écoutes validées", Icons.Outlined.History, onHistory) }
        item {
            Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp)) {
                Text("Sauvegarder l’historique", style = MaterialTheme.typography.titleSmall)
                Text(
                    "${data.events.size} écoute(s) · fichier JSON non chiffré, à l’emplacement de votre choix. L’import fusionne l’historique, ignore les doublons et ne remplace rien.",
                    style = MaterialTheme.typography.bodySmall,
                )
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedButton(
                        onClick = { exportHistory.launch("gagmusic-ecoutes-${LocalDate.now()}.json") },
                        modifier = Modifier.testTag("history_export"),
                    ) { Icon(Icons.Outlined.FileDownload, null); Spacer(Modifier.width(6.dp)); Text("Exporter") }
                    OutlinedButton(
                        onClick = { importHistory.launch(arrayOf("application/json", "text/plain")) },
                        modifier = Modifier.testTag("history_import"),
                    ) { Icon(Icons.Outlined.FileUpload, null); Spacer(Modifier.width(6.dp)); Text("Importer") }
                }
            }
        }
        item { SettingsCategory("Connexions et autorisations") }
        item { SettingRow("API et clés", "Enrichissement automatique sur Internet · clés chiffrées", Icons.Outlined.Key, onApi) }
        item { SettingRow("Autorisation de notification", "Commandes de lecture et écran verrouillé", Icons.Outlined.NotificationsNone, onNotifications) }
        item { SettingRow("Autorisations Android", "Gérer l’accès à votre musique", Icons.Outlined.Security, onSystem) }
        item { SettingsCategory("À propos") }
        item { SectionHeader("Privé par construction") }
        item { Notice("La lecture reste locale et sans compte obligatoire. Les recherches activées démarrent automatiquement quand Internet est disponible ; seuls les champs nécessaires sont envoyés au service concerné. Aucun audio, historique ni bibliothèque complète n’est transmis. ML Kit peut émettre les diagnostics Google déclarés après activation. Les sauvegardes automatiques Android sont désactivées.") }
        item { SectionHeader("Fonctions et limites actuelles") }
        item { Notice("Paroles, biographies et portraits peuvent s’enrichir automatiquement selon vos réglages. Les autres références, pochettes et traductions restent à votre initiative. Panorama, plusieurs recettes avancées, l’éditeur de règles, l’écriture des tags audio, la fusion d’albums, Listening Party et YouTube ne sont pas intégrés.") }
        item { SettingRow("Licences des polices", "25 familles embarquées · OFL / Ubuntu Font Licence", Icons.Outlined.Description) { licenceDirectory = "font-licenses" } }
        item { SettingRow("Licences des bibliothèques principales", "AndroidX, Media3, Kotlin, Coil et Guava", Icons.Outlined.Description) { licenceDirectory = "third-party" } }
        item { Notice("APK de test signé automatiquement, pas une version de production. Les signatures des compilations peuvent différer ; conservez vos données avant toute désinstallation. Les réglages et enrichissements sont stockés seulement dans GagMusic.") }
        item { SettingsCategory("Développeur") }
        // A visible, reversible switch: the queue can be tried without audio, on an empty
        // library or in a browser preview. Nothing is hidden and nothing plays.
        item {
            val demo by vm.demoMode.collectAsStateWithLifecycle()
            Row(Modifier.fillMaxWidth().clickable { vm.useSandbox(!demo) }.padding(horizontal = 20.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.SmartToy, null, Modifier.size(22.dp), tint = LocalUniverse.current.accent)
                Spacer(Modifier.width(16.dp))
                Column(Modifier.weight(1f)) {
                    Text("Mode démo de la file", style = MaterialTheme.typography.titleSmall)
                    Text(
                        "Sans audio : la file, ses gestes et ses repères fonctionnent même sans bibliothèque.",
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                Switch(demo, { vm.useSandbox(it) }, modifier = Modifier.testTag("settings_demo_mode"))
            }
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
    licenceDirectory?.let { directory -> AlertDialog(onDismissRequest = { licenceDirectory = null }, title = { Text(if (directory == "font-licenses") "Polices libres" else "Bibliothèques principales") }, text = {
        LazyColumn { items(context.assets.list(directory)?.filter { it.endsWith(".txt") }?.toList().orEmpty()) { name -> TextButton({ licenceText = context.assets.open("$directory/$name").bufferedReader().use { it.readText() } }) { Text(name.removeSuffix(".txt")) } } }
    }, confirmButton = { TextButton({ licenceDirectory = null }) { Text("Fermer") } }) }
    licenceText?.let { text -> AlertDialog(onDismissRequest = { licenceText = null }, title = { Text("Licence de la police") }, text = { LazyColumn { item { Text(text, style = MaterialTheme.typography.bodySmall) } } }, confirmButton = { TextButton({ licenceText = null }) { Text("Fermer") } }) }
}

@Composable
private fun SettingsCategory(title: String) {
    Text(title, Modifier.padding(start = 20.dp, end = 20.dp, top = 20.dp, bottom = 4.dp), style = MaterialTheme.typography.labelLarge, color = LocalUniverse.current.accent)
}

@Composable
private fun ListenThresholdSetting() {
    val app = LocalContext.current.applicationContext as? com.gagmusic.app.GagApplication ?: return
    val selected by app.settings.thresholdSec.collectAsStateWithLifecycle(initialValue = ScrobbleRules.DEFAULT_THRESHOLD_SEC)
    val scope = rememberCoroutineScope()
    Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp)) {
        Text("Durée pour compter une écoute", style = MaterialTheme.typography.titleSmall)
        Text(
            "Même règle pour GagMusic et Stats, pour les prochaines écoutes. Un titre plus court compte s’il est écouté jusqu’au bout.",
            style = MaterialTheme.typography.bodySmall,
        )
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ScrobbleRules.ALLOWED_THRESHOLDS_SEC.forEach { seconds ->
                FilterChip(
                    selected = selected == seconds,
                    onClick = { scope.launch { app.settings.setThreshold(seconds) } },
                    label = { Text("${seconds}s") },
                    modifier = Modifier.testTag("listen_threshold_$seconds"),
                )
            }
        }
    }
}

@Composable
private fun SettingRow(title: String, subtitle: String, icon: androidx.compose.ui.graphics.vector.ImageVector, onClick: () -> Unit) {
    ListItem(headlineContent = { Text(title, style = MaterialTheme.typography.titleSmall) }, supportingContent = { Text(subtitle, style = MaterialTheme.typography.bodySmall) }, leadingContent = { GagIcon(icon, tint = LocalUniverse.current.accent) }, trailingContent = { Icon(Icons.Outlined.ChevronRight, null) }, modifier = Modifier.clickable(onClick = onClick).padding(horizontal = 8.dp), colors = ListItemDefaults.colors(containerColor = androidx.compose.ui.graphics.Color.Transparent))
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
    val now by com.gagmusic.app.ambient.AmbientSession.now.collectAsStateWithLifecycle()
    val preferences by settings.state.collectAsStateWithLifecycle()
    LazyColumn(Modifier.fillMaxSize(), state = rememberKeptListState("ambient"), contentPadding = PaddingValues(bottom = 24.dp)) {
        item { PageTitle("Paroles en veille", "Sur l’écran verrouillé · jusqu’à ce que vous arrêtiez") { IconButton(onBack) { Icon(Icons.Outlined.ArrowBack, "Retour") } } }
        item {
            Box(Modifier.fillMaxWidth().height(210.dp).padding(horizontal = 16.dp, vertical = 8.dp).clip(RoundedCornerShape(16.dp)).background(Color.Black)) {
                com.gagmusic.app.ambient.AmbientPreview(now, preferences, LocalUniverse.current.accent)
            }
        }
        item { OutlinedButton(onPreview, Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)) { Text("Ouvrir l’écran de veille maintenant") } }
        item { SectionHeader("Quand il s’ouvre tout seul") }
        item {
            val context = LocalContext.current
            val allowed = remember(preferences.autoOpen) {
                android.os.Build.VERSION.SDK_INT < 34 ||
                    context.getSystemService(android.app.NotificationManager::class.java)?.canUseFullScreenIntent() == true
            }
            AmbientToggle(
                "Dès que l’écran s’éteint pendant la lecture",
                if (allowed) "Uniquement si le morceau a des paroles synchronisées. Le réglage Android est accordé."
                else "Android doit d’abord vous donner l’autorisation « Plein écran » pour GagMusic.",
                preferences.autoOpen, settings::autoOpen, "ambient_auto_open",
            )
            if (preferences.autoOpen && !allowed) Button(
                onClick = { openFullScreenIntentSettings(context) },
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp).testTag("ambient_allow_full_screen"),
            ) { Text("Autoriser Android à ouvrir l’écran") }
            if (preferences.autoOpen && allowed) Notice("Android accepte l’ouverture. Sur certains téléphones, le constructeur peut encore refuser : si rien ne s’allume, le bouton ci-dessus reste la voie sûre.")
        }
        item { SectionHeader("Rendu") }
        item {
            Column(Modifier.padding(horizontal = 16.dp)) {
                com.gagmusic.app.ambient.AmbientLayout.entries.forEach { layout ->
                    Row(Modifier.fillMaxWidth().clickable { settings.layout(layout) }.padding(vertical = 10.dp).testTag("ambient_layout_${layout.name}"), verticalAlignment = Alignment.Top) {
                        RadioButton(preferences.layout == layout, { settings.layout(layout) })
                        Column(Modifier.padding(start = 8.dp)) {
                            Text(layout.label, style = MaterialTheme.typography.titleSmall)
                            Text(layout.description, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
        }
        item { SectionHeader("Taille du texte") }
        item {
            Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                com.gagmusic.app.ambient.AmbientSize.entries.forEach { size ->
                    FilterChip(selected = preferences.size == size, onClick = { settings.size(size) }, label = { Text(size.label) }, modifier = Modifier.testTag("ambient_size_${size.name}"))
                }
            }
        }
        item { SectionHeader("Détails") }
        item { AmbientToggle("Traduction sous la ligne", "Seulement quand elle a exactement les mêmes vers", preferences.translation, settings::translation, "ambient_translation") }
        item { AmbientToggle("Pochette en filigrane", "Très sombre, pour reconnaître l’album", preferences.artwork, settings::artwork, "ambient_artwork") }
        item { AmbientToggle("Heure", "Discrète, en haut à gauche", preferences.clock, settings::clock, "ambient_clock") }
        item { AmbientToggle("Anti-marquage de l’écran", "Le texte dérive lentement et les blancs restent gris", preferences.antiBurnIn, settings::antiBurnIn, "ambient_burn_in") }
        item { SectionHeader("Comment l’ouvrir") }
        item {
            Notice(
                if (tileAvailable) "Trois portes, selon ce que votre téléphone accepte : le bouton ci-dessus, la tuile « Paroles en veille » ajoutée au volet des réglages rapides (active seulement si un morceau joue avec des paroles connues), et le bouton de la notification de lecture. Android 16 refuse parfois l’ouverture depuis la tuile ; le bouton ci-dessus ne dépend d’aucune autorisation."
                else "Le volet des réglages rapides n’est pas accessible depuis cette version d’Android : utilisez le bouton ci-dessus."
            )
        }
        item { Notice("Android n’autorise pas une application à rallumer l’écran toute seule quand il s’éteint. L’écran de veille s’ouvre donc sur un geste, puis reste en place à travers le verrouillage jusqu’à ce que vous le quittiez — un appui long n’importe où, ou le bouton retour. L’empreinte sous l’écran peut ne pas répondre sur un écran posé au-dessus du verrouillage : l’appui long est toujours là.") }
        item { Notice("Les paroles montrées sont toujours celles du morceau réellement en lecture. Une traduction dont le nombre de vers ne correspond pas est écartée plutôt que décalée. Un morceau masqué ne ressurgit jamais ici.") }
    }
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
