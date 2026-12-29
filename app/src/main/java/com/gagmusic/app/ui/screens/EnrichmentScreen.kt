package com.gagmusic.app.ui.screens

import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.clickable
import com.gagmusic.app.data.timingQuality
import com.gagmusic.app.data.shownAlbum
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.gagmusic.app.MainViewModel
import com.gagmusic.app.data.*
import com.gagmusic.app.enrichment.*
import com.gagmusic.app.ui.components.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

enum class EnrichmentMode(val label: String) { LYRICS("Rechercher des paroles"), CATALOG("Comparer les métadonnées"), BIOGRAPHY("Biographie en ligne"), PHOTOS("Photos d’artiste"), COVERS("Pochettes en ligne"), TRANSLATE("Traduire les paroles") }
data class EnrichmentRequest(val mode: EnrichmentMode, val track: Track? = null, val artistId: String = "", val name: String = "", val albumKey: String = "")

@Stable
internal class RemoteWork(private val scope: CoroutineScope) {
    var busy by mutableStateOf(false); private set
    var message by mutableStateOf("")
    private var job: Job? = null
    private var generation = 0
    fun run(block: suspend () -> Unit) {
        if (busy) return
        busy = true; message = ""
        val token = ++generation
        job = scope.launch {
            try { block() }
            catch (cancelled: CancellationException) { throw cancelled }
            catch (e: Exception) { if (token == generation) message = e.publicMessage() }
            finally { if (token == generation) busy = false }
        }
    }
    fun cancel() { generation++; job?.cancel(); busy = false; message = "Opération annulée. Les contenus sauvegardés restent intacts." }
}
@Composable internal fun rememberRemoteWork(): RemoteWork { val scope = rememberCoroutineScope(); return remember(scope) { RemoteWork(scope) } }

@Composable
fun EnrichmentDialog(request: EnrichmentRequest, vm: MainViewModel, onDismiss: () -> Unit, onKeys: () -> Unit, onPaste: (Track) -> Unit = {}) {
    // Shared working previews are bounded in cache; closing this screen must not delete
    // previews still used by current-artist automation or another enrichment.
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Column(Modifier.fillMaxSize().safeDrawingPadding().testTag("enrichment_screen")) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onDismiss) { Icon(Icons.Outlined.ArrowBack, "Fermer la recherche") }
                    Text(request.mode.label, Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                    IconButton(onKeys) { Icon(Icons.Outlined.Settings, "Ouvrir les réglages des services et packs") }
                }
                HorizontalDivider()
                when (request.mode) {
                    EnrichmentMode.LYRICS -> LyricsSearch(request.track!!, vm, onDismiss) { onPaste(request.track) }
                    EnrichmentMode.CATALOG -> CatalogSearch(request.track!!, vm)
                    EnrichmentMode.BIOGRAPHY -> BiographySearch(request, vm, onDismiss)
                    EnrichmentMode.PHOTOS -> ArtistPhotoSearch(request, vm, onDismiss)
                    EnrichmentMode.COVERS -> CoverSearch(request, vm, onDismiss)
                    EnrichmentMode.TRANSLATE -> TranslationScreen(request.track!!, vm, onDismiss, onKeys)
                }
            }
        }
    }
}

@Composable
internal fun QueryFields(title: String, onTitle: (String) -> Unit, artist: String, onArtist: (String) -> Unit, album: String? = null, onAlbum: (String) -> Unit = {}, enabled: Boolean = true) {
    Column(Modifier.padding(horizontal = 20.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(title, { onTitle(it.take(300)) }, Modifier.fillMaxWidth().testTag("remote_title"), label = { Text("Titre / album recherché") }, singleLine = true, enabled = enabled)
        OutlinedTextField(artist, { onArtist(it.take(300)) }, Modifier.fillMaxWidth().testTag("remote_artist"), label = { Text("Artiste") }, singleLine = true, enabled = enabled)
        if (album != null) OutlinedTextField(album, { onAlbum(it.take(300)) }, Modifier.fillMaxWidth(), label = { Text("Album (facultatif)") }, singleLine = true, enabled = enabled)
    }
}
@Composable
internal fun WorkStatus(work: RemoteWork) {
    if (work.busy) Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp), verticalAlignment = Alignment.CenterVertically) {
        CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp); Spacer(Modifier.width(10.dp)); Text("Opération en cours…", Modifier.weight(1f)); TextButton(work::cancel) { Text("Annuler") }
    }
    if (work.message.isNotBlank()) Notice(work.message)
}
@Composable
internal fun CreditView(credit: Credit) {
    val handler = LocalUriHandler.current
    Text(credit.provider, style = MaterialTheme.typography.labelLarge)
    if (credit.licence.isNotBlank()) Text(credit.licence, style = MaterialTheme.typography.bodySmall)
    if (credit.author.isNotBlank()) Text(credit.author, style = MaterialTheme.typography.bodySmall)
    if (credit.details.isNotBlank()) Text(credit.details, style = MaterialTheme.typography.bodySmall)
    if (credit.url.isNotBlank()) TextButton({ runCatching { RemoteSafety.https(credit.url); handler.openUri(credit.url) } }) { Text("Ouvrir la source") }
}

@Composable
private fun LyricsSearch(track: Track, vm: MainViewModel, onDismiss: () -> Unit, onPaste: () -> Unit) {
    var title by remember { mutableStateOf(track.title) }
    var artist by remember { mutableStateOf(track.artist) }
    var album by remember { mutableStateOf(track.shownAlbum) }
    var more by remember { mutableStateOf(false) }
    var searched by remember { mutableStateOf(false) }
    var results by remember { mutableStateOf(emptyList<LyricCandidate>()) }
    var notices by remember { mutableStateOf(emptyList<String>()) }
    var preview by remember { mutableStateOf<LyricCandidate?>(null) }
    var rights by remember(preview?.id) { mutableStateOf(false) }
    val work = rememberRemoteWork()
    val saveWork = rememberRemoteWork()
    val accent = com.gagmusic.app.ui.theme.LocalUniverse.current.accent
    val uri = LocalUriHandler.current
    fun search() {
        val query = MusicQuery(title, artist, album, track.durationMs)
        work.run {
            query.checked()
            searched = false; results = emptyList(); notices = emptyList()
            suspend fun ask(providers: List<Provider>) = coroutineScope {
                providers.forEach { provider -> launch {
                    try {
                        results = (results + vm.remote.lyrics(provider, query)).distinctBy { it.credit.provider + ":" + it.id }
                    } catch (cancelled: CancellationException) { throw cancelled }
                    catch (e: Exception) { notices = notices + "${provider.label} : ${e.publicMessage()}" }
                } }
            }
            ask(listOf(Provider.LRCRED, Provider.LRCLIB, Provider.LIRIQO))
            // The backup sources are only asked when the three main ones found nothing.
            if (results.isEmpty()) ask(listOf(Provider.BETTER, Provider.TEXTYL, Provider.OVH))
            searched = true
        }
    }
    // Closest version first: same artist, then closest duration.
    val ordered = results.sortedWith(compareBy<LyricCandidate> { !it.artist.equals(artist.trim(), ignoreCase = true) }
        .thenBy { if (it.durationMs > 0) kotlin.math.abs(it.durationMs - track.durationMs) else Long.MAX_VALUE })
    Column(Modifier.fillMaxSize()) {
        LazyColumn(Modifier.weight(1f).testTag("lyrics_search"), contentPadding = PaddingValues(bottom = 24.dp)) {
            item { QueryFields(title, { title = it }, artist, { artist = it }, if (more) album else null, { album = it }, !work.busy) }
            item { TextButton({ more = !more }, Modifier.padding(horizontal = 12.dp)) { Text(if (more) "Moins de critères" else "Plus de critères") } }
            item { Button({ search() }, Modifier.fillMaxWidth().padding(horizontal = 20.dp).heightIn(min = 54.dp).testTag("search_lyrics_core"), enabled = !work.busy) {
                Icon(Icons.Outlined.Search, null); Spacer(Modifier.width(8.dp)); Text("Rechercher") } }
            item { Text("Titre, artiste, album et durée (${durationLabel(track.durationMs)}) sont envoyés aux sources.",
                Modifier.padding(horizontal = 20.dp, vertical = 8.dp), style = MaterialTheme.typography.bodySmall) }
            item { WorkStatus(work) }
            if (searched && results.isEmpty()) item { Notice("Rien trouvé. Essayez un autre titre, collez vos paroles ou cherchez sur le Web.") }
            if (searched && results.isEmpty()) items(notices) { Text(it, Modifier.padding(horizontal = 20.dp), style = MaterialTheme.typography.bodySmall) }
            itemsIndexed(ordered, key = { _, it -> it.credit.provider + it.id }) { index, candidate ->
                val synced = candidate.text.isNotBlank() && candidate.asSavedLyrics().timingQuality() >= 2
                val load = { work.run { preview = vm.remote.loadLyrics(candidate) } }
                Card(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 6.dp).clickable(enabled = !work.busy) { load() },
                    colors = CardDefaults.cardColors(containerColor = accent.copy(alpha = if (index == 0) .18f else .07f))) {
                    Column(Modifier.padding(16.dp)) {
                        if (index == 0) Text("Meilleure correspondance", color = accent, style = MaterialTheme.typography.labelMedium)
                        Text(listOf(candidate.artist, candidate.album).filter { it.isNotBlank() }.joinToString(" · "), style = MaterialTheme.typography.titleSmall)
                        Text(listOfNotNull(candidate.title, if (candidate.durationMs > 0) durationLabel(candidate.durationMs) else null,
                            if (candidate.text.isBlank()) candidate.timing else if (synced) "Synchronisées" else "Texte seul").joinToString(" · "),
                            style = MaterialTheme.typography.labelMedium)
                        if (candidate.text.isNotBlank()) Text(candidate.text.lineSequence().map { it.replace(Regex("""\[[^\]]*]|<[^>]*>"""), "").trim() }
                            .filter { it.isNotEmpty() }.take(2).joinToString("\n"), Modifier.padding(top = 8.dp), maxLines = 2, style = MaterialTheme.typography.bodyMedium)
                        Text(candidate.credit.provider, style = MaterialTheme.typography.labelSmall)
                        if (index == 0) Button({ load() }, Modifier.fillMaxWidth().padding(top = 8.dp), enabled = !work.busy) { Text("Utiliser ces paroles") }
                    }
                }
            }
        }
        Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
            TextButton(onPaste) { Text("Coller mes paroles") }
            TextButton({ runCatching { uri.openUri("https://www.google.com/search?q=" + java.net.URLEncoder.encode("$artist $title paroles", "UTF-8")) } }) { Text("Chercher sur le Web") }
        }
    }
    preview?.let { candidate -> LyricsPreviewSheet(track, candidate, vm, rights, { rights = it }, saveWork,
        onClose = { if (!saveWork.busy) preview = null }, onSave = { saveWork.run {
        val previous = vm.repository.data.value.lyrics[track.id] ?: SavedLyrics()
        val same = previous.original == candidate.text
        vm.repository.mutate { saveLyrics(track.id, candidate.asSavedLyrics().copy(french = if (same) previous.french else "", frenchSource = if (same) previous.frenchSource else "")) }
        vm.message("Paroles choisies sauvegardées hors ligne dans GagMusic")
        preview = null; onDismiss()
    } }) }
}

/** 60 % of the screen: the chosen version follows the song, so it can be checked before saving. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun LyricsPreviewSheet(track: Track, candidate: LyricCandidate, vm: MainViewModel, rights: Boolean, onRights: (Boolean) -> Unit,
                               saveWork: RemoteWork, onClose: () -> Unit, onSave: () -> Unit) {
    val playback by vm.playback.collectAsStateWithLifecycle()
    val automatic by vm.automaticLyrics.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val prefs = remember { com.gagmusic.app.playback.PlayerPrefs(context) }
    val delay = prefs.delay(track.id)
    val fix = prefs.fix(track.id)
    val saved = remember(candidate) { candidate.asSavedLyrics() }
    val timed = remember(saved, fix) { LyricFix.of(saved.original, fix).apply(LyricTiming.decode(saved.original, saved.originalTiming)) }
    val current = playback.currentId == track.id
    val position = if (current) playback.position - delay else -1L
    ModalBottomSheet(onDismissRequest = onClose, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.fillMaxWidth().fillMaxHeight(.6f).padding(horizontal = 16.dp).testTag("lyrics_preview")) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("${candidate.title} — ${candidate.artist}", style = MaterialTheme.typography.titleSmall, maxLines = 1)
                    Text("${candidate.credit.provider} · ${candidate.timing}", style = MaterialTheme.typography.labelSmall, maxLines = 1)
                }
                if (current) IconButton(vm::toggle) { Icon(if (playback.playing) Icons.Outlined.Pause else Icons.Outlined.PlayArrow, if (playback.playing) "Pause" else "Lecture") }
            }
            if (!current) Text("Lancez ce morceau pour voir les paroles défiler.", style = MaterialTheme.typography.bodySmall)
            LyricsBody(track.id, saved.original, timed, LrcParser.activeIndex(timed, position), position, current && playback.playing,
                automatic, Modifier.weight(1f)) { if (current) vm.seek(it + delay) }
            Row(Modifier.fillMaxWidth().clickable { onRights(!rights) }, verticalAlignment = Alignment.CenterVertically) {
                Checkbox(rights, onRights)
                Text("J’ai vérifié la version et les droits de conserver ce texte pour mon usage.", style = MaterialTheme.typography.bodySmall)
            }
            WorkStatus(saveWork)
            Row(Modifier.fillMaxWidth().padding(bottom = 8.dp), horizontalArrangement = Arrangement.End) {
                TextButton(onClose, enabled = !saveWork.busy) { Text("Annuler") }
                Button(onSave, enabled = rights && !saveWork.busy) { Text("Choisir et sauvegarder") }
            }
        }
    }
}

@Composable
private fun CatalogSearch(track: Track, vm: MainViewModel) {
    var title by remember { mutableStateOf(track.title) }
    var artist by remember { mutableStateOf(track.artist) }
    var album by remember { mutableStateOf(track.album) }
    var country by remember { mutableStateOf("") }
    var results by remember { mutableStateOf(emptyList<CatalogCandidate>()) }
    var tags by remember { mutableStateOf(emptyList<String>()) }
    val work = rememberRemoteWork()
    fun query() = MusicQuery(title, artist, album, track.durationMs)
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
        item { Notice("Consultation et comparaison seulement. Les champs saisis sont envoyés au fournisseur demandé. Pas d’écriture dans les tags, pas de fusion de variantes et aucune modification de durée ou de disponibilité du fichier local.") }
        item { Notice("Valeurs locales : ${track.title} — ${track.artist}\n${track.album} · ${durationLabel(track.durationMs)}\nLe pays de boutique ne détermine pas votre localisation.") }
        item { QueryFields(title, { title = it }, artist, { artist = it }, album, { album = it }, !work.busy) }
        item { Button({ work.run { results = vm.remote.recordings(query()) } }, Modifier.fillMaxWidth().padding(horizontal = 20.dp), enabled = !work.busy) { Text("Chercher dans MusicBrainz") } }
        item { WorkStatus(work) }
        items(results, key = { it.id }) { candidate -> CatalogCard(candidate) }
        if (tags.isNotEmpty()) item { Notice("Tags Last.fm (pas tous des genres) : ${tags.joinToString(" · ")}\nConsultation de travail uniquement ; aucun cache permanent ni écriture automatique.") }
        item { SectionHeader("Comparer une autre source si utile") }
        item { OutlinedTextField(country, { country = it.take(2).uppercase(java.util.Locale.ROOT) }, Modifier.fillMaxWidth().padding(horizontal = 20.dp), label = { Text("Boutique iTunes · pays à 2 lettres, ex. FR") }, singleLine = true, enabled = !work.busy) }
        item { TextButton({ work.run { results = vm.remote.itunes(query(), country) } }, Modifier.padding(horizontal = 20.dp), enabled = !work.busy && country.length == 2) { Text("Comparer avec iTunes Search") } }
        item { TextButton({ work.run { tags = vm.remote.lastFmTags(query()); if (tags.isEmpty()) work.message = "Last.fm : aucun tag retourné pour cette recherche." } }, Modifier.padding(horizontal = 20.dp), enabled = !work.busy) { Text("Compléter les tags · Last.fm (clé)") } }
        item { TextButton({ work.run { results = vm.remote.discogs(query()) } }, Modifier.padding(horizontal = 20.dp), enabled = !work.busy) { Text("Édition / crédits difficiles · Discogs (jeton)") } }
        item { TextButton({ work.run { results = vm.remote.genius("$artist $title") } }, Modifier.padding(horizontal = 20.dp), enabled = !work.busy) { Text("Références Genius (jeton)") } }
        item { Notice("MusicBrainz est le pivot ; les autres consultations sont volontaires et bornées. Deezer et TheAudioDB sont sautés faute d’accès gratuit confirmé. Les images Last.fm/Deezer ne sont jamais conservées. Les données de travail ne sont pas un nouveau catalogue local.") }
    }
}

@Composable
internal fun CatalogCard(candidate: CatalogCandidate, action: (@Composable () -> Unit)? = null) {
    OutlinedCard(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 6.dp)) {
        Column(Modifier.padding(14.dp)) {
            Text(candidate.title, style = MaterialTheme.typography.titleMedium)
            Text(listOf(candidate.artist, candidate.album, candidate.year, if (candidate.durationMs > 0) durationLabel(candidate.durationMs) else "").filter { it.isNotBlank() }.joinToString(" · "))
            if (candidate.details.isNotBlank()) Text(candidate.details, style = MaterialTheme.typography.bodySmall)
            CreditView(candidate.credit)
            action?.invoke()
        }
    }
}
