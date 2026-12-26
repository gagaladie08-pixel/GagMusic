package com.gagmusic.app.ui.screens

import android.graphics.BitmapFactory
import android.os.SystemClock
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.gagmusic.app.PartyViewModel
import com.gagmusic.app.PlaybackUi
import com.gagmusic.app.RelayStatus
import com.gagmusic.app.data.LrcParser
import com.gagmusic.app.data.LyricTiming
import com.gagmusic.app.data.PARTY_CODE_LENGTH
import com.gagmusic.app.data.PARTY_MAX_MEMBERS
import com.gagmusic.app.data.PARTY_MAX_PASSWORD
import com.gagmusic.app.data.PARTY_MAX_CHAT
import com.gagmusic.app.data.PartyChatLine
import com.gagmusic.app.playback.SoundReport
import com.gagmusic.app.data.PartyMessage
import com.gagmusic.app.data.PartyRole
import com.gagmusic.app.data.PartyRules
import com.gagmusic.app.data.PartySession
import com.gagmusic.app.data.PartyState
import com.gagmusic.app.data.SavedLyrics
import com.gagmusic.app.data.Track
import com.gagmusic.app.ui.components.Artwork
import com.gagmusic.app.ui.components.GagCard
import com.gagmusic.app.ui.components.LyricsWindowView
import com.gagmusic.app.ui.components.Notice
import com.gagmusic.app.ui.components.PageTitle
import com.gagmusic.app.ui.components.lyricWindow
import com.gagmusic.app.ui.rememberKeptListState
import com.gagmusic.app.ui.theme.LocalUniverse
import com.gagmusic.app.ui.theme.universeShape
import kotlinx.coroutines.delay

/**
 * What the host's own player offers to the party screen: the song, its lyrics and the four commands.
 * Guests never use it; they see what the relay sends them.
 */
class HostPlayer(
    val playback: PlaybackUi,
    val track: Track?,
    val lyrics: SavedLyrics,
    val onToggle: () -> Unit,
    val onPrevious: () -> Unit,
    val onNext: () -> Unit,
    val onSeek: (Long) -> Unit,
)

@Composable
fun PartyScreen(vm: PartyViewModel, host: HostPlayer, modifier: Modifier = Modifier) {
    val state by vm.state.collectAsStateWithLifecycle()
    val session = state.session
    when {
        session == null -> EntryScreen(vm, state, host, modifier)
        !state.live -> LobbyScreen(vm, session, modifier)
        else -> SessionScreen(vm, session, host, modifier)
    }
}

private enum class EntryForm { HOME, CREATE, JOIN }

@Composable
private fun EntryScreen(vm: PartyViewModel, state: PartyState, host: HostPlayer, modifier: Modifier) {
    val relayStatus by vm.relayStatus.collectAsStateWithLifecycle()
    val clipboard = LocalClipboardManager.current
    val homeHeight = (LocalConfiguration.current.screenHeightDp * .5f).dp
    val relayUrl by vm.relayUrl.collectAsStateWithLifecycle()
    var form by rememberSaveable { mutableStateOf(EntryForm.HOME) }
    var name by rememberSaveable { mutableStateOf(vm.savedName) }
    var password by rememberSaveable { mutableStateOf("") }
    var code by rememberSaveable { mutableStateOf("") }
    BackHandler(enabled = form != EntryForm.HOME) { form = EntryForm.HOME }
    LaunchedEffect(relayUrl) { vm.wakeRelay() }
    val side = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp)
    LazyColumn(modifier.fillMaxSize().testTag("party_screen"), state = rememberKeptListState("party"), contentPadding = PaddingValues(bottom = 24.dp)) {
        item { PageTitle("Listening Party", "Le même morceau, en même temps · $PARTY_MAX_MEMBERS personnes au maximum") }
        item { Seats() }
        if (relayUrl != null) item { RelayStatusLine(relayStatus, vm::wakeRelay) }
        // Without a relay address nothing can leave this phone: say it instead of letting a code look useful.
        if (relayUrl == null) item { Notice("Aucun serveur n’est réglé : une session reste sur cet appareil et personne ne peut la rejoindre.", Modifier.testTag("party_offline_notice")) }
        state.message?.let { message -> item { Notice(messageText(message), Modifier.testTag("party_message")) } }
        when (form) {
            EntryForm.HOME -> item {
                Column(Modifier.fillMaxWidth().heightIn(min = homeHeight), verticalArrangement = Arrangement.Center) {
                    host.track?.let { NowSharing(it) }
                    Text("Créez une session pour partager ce que vous écoutez, ou rejoignez celle d’un proche avec son code.",
                        Modifier.padding(horizontal = 20.dp, vertical = 4.dp), style = MaterialTheme.typography.bodyMedium)
                    Button({ form = EntryForm.CREATE }, Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp).height(60.dp).testTag("party_home_create")) {
                        Icon(Icons.Outlined.Add, null, Modifier.size(22.dp))
                        Spacer(Modifier.width(10.dp))
                        Text("Créer une session")
                    }
                    OutlinedButton({ form = EntryForm.JOIN }, Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 4.dp).height(60.dp).testTag("party_home_join")) {
                        Icon(Icons.Outlined.Groups, null, Modifier.size(22.dp))
                        Spacer(Modifier.width(10.dp))
                        Text("Rejoindre une session")
                    }
                }
            }
            EntryForm.CREATE -> {
                item { SectionTitle("Créer une session") }
                item {
                    OutlinedTextField(name, { name = it.take(24) }, side.testTag("party_name"), singleLine = true, label = { Text("Nom d’utilisateur") })
                }
                item {
                    OutlinedTextField(password, { password = it.take(PARTY_MAX_PASSWORD) }, side.testTag("party_password"), singleLine = true,
                        label = { Text("Mot de passe de la session (facultatif)") },
                        visualTransformation = PasswordVisualTransformation(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                        supportingText = { Text("Seuls ceux qui le connaissent pourront rejoindre. Laissez vide pour une session ouverte.") })
                }
                item {
                    Button({ vm.create(name, password) }, Modifier.padding(horizontal = 20.dp, vertical = 12.dp).testTag("party_create"), enabled = !state.joining) {
                        Text(if (state.joining) "Connexion…" else "Créer la session")
                    }
                }
                if (state.joining) item { SleepingServerNote() }
                item { TextButton({ form = EntryForm.HOME }, Modifier.padding(horizontal = 12.dp).testTag("party_back")) { Text("Retour") } }
            }
            EntryForm.JOIN -> {
                item { SectionTitle("Rejoindre une session") }
                item {
                    OutlinedTextField(code, { code = PartyRules.normalizeCode(it) }, side.testTag("party_code"), singleLine = true,
                        label = { Text("Code de la session") }, keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters),
                        trailingIcon = {
                            IconButton({ clipboard.getText()?.let { code = codeFrom(it.text) } }, Modifier.testTag("party_paste")) {
                                Icon(Icons.Outlined.ContentPaste, "Coller le code")
                            }
                        })
                }
                item {
                    OutlinedTextField(name, { name = it.take(24) }, side.testTag("party_name"), singleLine = true, label = { Text("Nom d’utilisateur") })
                }
                item {
                    OutlinedTextField(password, { password = it.take(PARTY_MAX_PASSWORD) }, side.testTag("party_password"), singleLine = true,
                        label = { Text("Mot de passe (si la session en a un)") },
                        visualTransformation = PasswordVisualTransformation(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password))
                }
                item {
                    Button({ vm.join(code, name, password) }, Modifier.padding(horizontal = 20.dp, vertical = 12.dp).testTag("party_join"),
                        enabled = code.length == PARTY_CODE_LENGTH && !state.joining) {
                        Text(if (state.joining) "Connexion…" else "Rejoindre")
                    }
                }
                if (state.joining) item { SleepingServerNote() }
                item { TextButton({ form = EntryForm.HOME }, Modifier.padding(horizontal = 12.dp).testTag("party_back")) { Text("Retour") } }
            }
        }
    }
}

/** A pasted text may be the code alone or a whole message that contains it. */
private fun codeFrom(pasted: String): String {
    val text = pasted.trim()
    if (text.length <= PARTY_CODE_LENGTH + 2) return PartyRules.normalizeCode(text)
    return Regex("\\b[A-HJKMNP-Z2-9]{$PARTY_CODE_LENGTH}\\b").find(text)?.value.orEmpty()
}

/** One dot per place: yours is filled, the others are free. */
@Composable
private fun Seats() {
    val accent = LocalUniverse.current.accent
    Row(Modifier.padding(horizontal = 20.dp, vertical = 6.dp).testTag("party_seats"), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        repeat(PARTY_MAX_MEMBERS) { seat ->
            Box(Modifier.size(14.dp).clip(CircleShape).background(if (seat == 0) accent else accent.copy(alpha = .15f)).border(1.dp, accent, CircleShape))
        }
    }
}

@Composable
private fun RelayStatusLine(status: RelayStatus, onRetry: () -> Unit) {
    val label = when (status) {
        RelayStatus.IDLE, RelayStatus.CONNECTING -> "Connexion au serveur…"
        RelayStatus.READY -> "Serveur prêt"
        RelayStatus.UNREACHABLE -> "Serveur injoignable · Réessayer"
    }
    TextButton(onRetry, Modifier.padding(horizontal = 8.dp).testTag("party_relay_status"), enabled = status == RelayStatus.UNREACHABLE) { Text(label) }
}

@Composable
private fun NowSharing(track: Track) {
    GagCard(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp).testTag("party_now_sharing")) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Artwork(track.artwork, track.title, Modifier.size(56.dp))
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(track.title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(track.artist, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text("Vos invités entendront ce titre", style = MaterialTheme.typography.labelSmall, color = LocalUniverse.current.accent)
            }
        }
    }
}

@Composable
private fun SleepingServerNote() {
    Text("Un serveur gratuit endormi peut mettre environ une minute à répondre.", Modifier.padding(horizontal = 20.dp, vertical = 4.dp), style = MaterialTheme.typography.bodySmall)
}

/** The host waits here until the first guest arrives; then the player opens by itself. */
@Composable
private fun LobbyScreen(vm: PartyViewModel, session: PartySession, modifier: Modifier) {
    val relayUrl by vm.relayUrl.collectAsStateWithLifecycle()
    LazyColumn(modifier.fillMaxSize().testTag("party_lobby"), contentPadding = PaddingValues(bottom = 24.dp)) {
        item { PageTitle("Votre session", "En attente d’invités") }
        if (relayUrl == null) item { Notice("Aucun serveur n’est réglé : personne ne peut rejoindre cette session.", Modifier.testTag("party_offline_notice")) }
        item { SessionCard(session) }
        item {
            Text("Dès que quelqu’un rejoint, le lecteur s’ouvre. En attendant, choisissez votre musique dans la bibliothèque.",
                Modifier.padding(horizontal = 20.dp, vertical = 8.dp), style = MaterialTheme.typography.bodyMedium)
        }
        items(session.members, key = { it.id }) { member ->
            Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 10.dp).testTag("party_member_${member.id}"), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.Person, null, Modifier.size(22.dp), tint = LocalUniverse.current.accent)
                Spacer(Modifier.width(16.dp))
                Text(member.name, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
                if (member.isHost) Text("Hôte", style = MaterialTheme.typography.labelMedium, color = LocalUniverse.current.accent)
            }
        }
        item {
            OutlinedButton({ vm.leave() }, Modifier.padding(horizontal = 20.dp, vertical = 16.dp).testTag("party_leave")) {
                Icon(Icons.Outlined.Close, null, Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("Terminer la session")
            }
        }
    }
}

/**
 * The player of a session: members on top, cover and lyrics in the middle, commands at the bottom.
 * The host drives its own player; a guest sees the same screen without the commands, shifted by the same
 * delay as the sound so that the picture never runs ahead of the music.
 */
@Composable
private fun SessionScreen(vm: PartyViewModel, session: PartySession, host: HostPlayer, modifier: Modifier) {
    val isHost = session.role == PartyRole.HOST
    val guest by vm.guestNow.collectAsStateWithLifecycle()
    var clock by remember { mutableLongStateOf(SystemClock.elapsedRealtime()) }
    LaunchedEffect(isHost, guest.playing) {
        while (!isHost && guest.playing) {
            clock = SystemClock.elapsedRealtime()
            delay(250)
        }
    }
    val title = if (isHost) host.track?.title.orEmpty() else guest.track?.title.orEmpty()
    val artist = if (isHost) host.track?.artist.orEmpty() else guest.track?.artist.orEmpty()
    val duration = if (isHost) host.playback.duration else guest.durationMs
    val position = if (isHost) host.playback.position else guest.positionAt(clock)
    val playing = if (isHost) host.playback.playing else guest.playing
    val lyricsText = if (isHost) host.lyrics.original else guest.track?.lyrics.orEmpty()
    val timing = if (isHost) host.lyrics.originalTiming else guest.track?.timing.orEmpty()
    val lines = remember(lyricsText, timing) { LyricTiming.decode(lyricsText, timing) }
    val window = lyricWindow(lines, LrcParser.activeIndex(lines, position))
    var confirmLeave by remember { mutableStateOf(false) }
    var chatOpen by rememberSaveable { mutableStateOf(false) }
    val chat by vm.chat.collectAsStateWithLifecycle()
    // Messages that arrived while the chat was closed, counted from what was on screen when it was last closed.
    var seen by rememberSaveable { mutableIntStateOf(0) }
    LaunchedEffect(chatOpen, chat.size) { if (chatOpen) seen = chat.size }
    val unread = if (chatOpen) 0 else (chat.size - seen).coerceAtLeast(0)
    if (chatOpen) BackHandler { chatOpen = false }
    Column(modifier.fillMaxSize().testTag("party_session")) {
        MembersBar(session, unread, chatOpen, { chatOpen = !chatOpen }) { confirmLeave = true }
        if (chatOpen) {
            ChatPanel(chat, session.selfId, vm::sendChat, Modifier.weight(1f).fillMaxWidth())
        } else BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
            val coverSize = maxOf(0.dp, minOf(maxWidth * .72f, maxHeight * .42f))
            Column(Modifier.fillMaxSize().padding(horizontal = 16.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                if (isHost) {
                    Artwork(host.track?.artwork, title, Modifier.size(coverSize).testTag("party_cover"))
                } else {
                    GuestCover(guest.track?.cover, title, Modifier.size(coverSize).testTag("party_cover"))
                }
                Spacer(Modifier.height(12.dp))
                if (title.isEmpty()) {
                    Text(if (isHost) "Aucun morceau en cours" else "En attente de la musique de l’hôte", style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
                    if (isHost) Text("Lancez un morceau depuis votre bibliothèque : il sera transmis aux invités.", style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center)
                } else {
                    Text(title, Modifier.testTag("party_title"), style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
                    Text(artist, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center, color = LocalUniverse.current.text.copy(alpha = .75f))
                }
                Spacer(Modifier.height(8.dp))
                LyricsWindowView(window, false, Modifier.fillMaxWidth().testTag("party_lyrics"))
            }
        }
        if (isHost) HostControls(host) else GuestProgress(position, duration, playing)
        SoundReportLine(isHost)
    }
    if (confirmLeave) AlertDialog(
        onDismissRequest = { confirmLeave = false },
        title = { Text(if (isHost) "Terminer la session ?" else "Quitter la session ?") },
        text = { Text(if (isHost) "La musique s’arrêtera pour tous les invités." else "Vous n’entendrez plus la musique de l’hôte.") },
        confirmButton = { TextButton({ confirmLeave = false; vm.leave() }, Modifier.testTag("party_leave_confirm")) { Text(if (isHost) "Terminer" else "Quitter") } },
        dismissButton = { TextButton({ confirmLeave = false }) { Text("Annuler") } },
    )
}

@Composable
private fun MembersBar(session: PartySession, unread: Int, chatOpen: Boolean, onChat: () -> Unit, onLeave: () -> Unit) {
    val t = LocalUniverse.current
    Row(Modifier.fillMaxWidth().padding(start = 12.dp, end = 4.dp, top = 8.dp, bottom = 4.dp).testTag("party_members"), verticalAlignment = Alignment.CenterVertically) {
        Row(Modifier.weight(1f).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            session.members.forEach { member ->
                Row(Modifier.clip(RoundedCornerShape(50)).background(t.accent.copy(alpha = if (member.isHost) .22f else .12f))
                    .padding(horizontal = 12.dp, vertical = 6.dp).testTag("party_member_${member.id}"), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Outlined.Person, null, Modifier.size(16.dp), tint = t.accent)
                    Spacer(Modifier.width(6.dp))
                    Text(if (member.isHost) "${member.name} · hôte" else member.name, style = MaterialTheme.typography.labelLarge, maxLines = 1)
                }
            }
        }
        TextButton(onChat, Modifier.testTag("party_chat_toggle")) {
            Text(
                when {
                    chatOpen -> "Lecteur"
                    unread > 0 -> "Messages ($unread)"
                    else -> "Messages"
                },
            )
        }
        IconButton(onLeave, Modifier.testTag("party_leave")) {
            Icon(Icons.Outlined.Close, if (session.role == PartyRole.HOST) "Terminer la session" else "Quitter la session")
        }
    }
}

@Composable
private fun ChatPanel(lines: List<PartyChatLine>, selfId: String, onSend: (String) -> Boolean, modifier: Modifier) {
    val t = LocalUniverse.current
    val listState = rememberLazyListState()
    var draft by rememberSaveable { mutableStateOf("") }
    // Show the newest message whenever one arrives.
    LaunchedEffect(lines.size) { if (lines.isNotEmpty()) listState.animateScrollToItem(lines.lastIndex) }
    Column(modifier.padding(horizontal = 12.dp).testTag("party_chat")) {
        if (lines.isEmpty()) {
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                Text("Aucun message pour l’instant. Écrivez le premier !", Modifier.testTag("party_chat_empty"), style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center)
            }
        } else {
            LazyColumn(Modifier.weight(1f).fillMaxWidth(), state = listState, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                items(lines, key = { it.number }) { line ->
                    val mine = line.fromId == selfId
                    Column(Modifier.fillMaxWidth().testTag("party_chat_line"), horizontalAlignment = if (mine) Alignment.End else Alignment.Start) {
                        Column(Modifier.widthIn(max = 300.dp).clip(RoundedCornerShape(14.dp))
                            .background(t.accent.copy(alpha = if (mine) .22f else .1f)).padding(horizontal = 12.dp, vertical = 8.dp)) {
                            if (!mine) Text(line.name, style = MaterialTheme.typography.labelSmall, color = t.accent, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(line.text, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
            }
        }
        Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                draft, { draft = it.take(PARTY_MAX_CHAT) }, Modifier.weight(1f).testTag("party_chat_input"),
                placeholder = { Text("Votre message") }, maxLines = 3,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
            )
            Spacer(Modifier.width(8.dp))
            Button({ if (onSend(draft)) draft = "" }, Modifier.testTag("party_chat_send"), enabled = draft.isNotBlank()) { Text("Envoyer") }
        }
    }
}

@Composable
private fun GuestCover(bytes: ByteArray?, title: String, modifier: Modifier) {
    val image = remember(bytes) { bytes?.let { BitmapFactory.decodeByteArray(it, 0, it.size) }?.asImageBitmap() }
    Box(modifier.clip(universeShape(LocalUniverse.current))) {
        Artwork(null, title, Modifier.fillMaxSize())
        if (image != null) Image(image, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
    }
}

/** Where the sound stands, refreshed every second: a silent session can then be traced to its step. */
@Composable
private fun SoundReportLine(isHost: Boolean) {
    var text by remember { mutableStateOf("") }
    LaunchedEffect(isHost) {
        while (true) {
            text = SoundReport.describe(isHost)
            delay(1_000)
        }
    }
    Text(
        text, Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 6.dp).testTag("party_sound_report"),
        style = MaterialTheme.typography.labelSmall, textAlign = TextAlign.Center,
    )
}

@Composable
private fun HostControls(host: HostPlayer) {
    val playback = host.playback
    var seek by remember(playback.currentId) { mutableStateOf<Float?>(null) }
    val duration = playback.duration.coerceAtLeast(1)
    val value = seek ?: playback.position.toFloat().coerceIn(0f, duration.toFloat())
    Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 8.dp).testTag("party_controls")) {
        Slider(value, { seek = it }, Modifier.testTag("party_seek"), enabled = playback.duration > 0,
            valueRange = 0f..duration.toFloat(), onValueChangeFinished = { seek?.let { host.onSeek(it.toLong()) }; seek = null })
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(clockLabel(value.toLong()), style = MaterialTheme.typography.labelSmall)
            Text(clockLabel(playback.duration), style = MaterialTheme.typography.labelSmall)
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
            IconButton(host.onPrevious, Modifier.size(52.dp).testTag("party_previous")) { Icon(Icons.Outlined.SkipPrevious, "Précédent", Modifier.size(32.dp)) }
            FilledIconButton(host.onToggle, Modifier.size(64.dp).testTag("party_toggle")) {
                Icon(if (playback.playing) Icons.Outlined.Pause else Icons.Outlined.PlayArrow, if (playback.playing) "Pause" else "Lecture", Modifier.size(36.dp))
            }
            IconButton(host.onNext, Modifier.size(52.dp).testTag("party_next")) { Icon(Icons.Outlined.SkipNext, "Suivant", Modifier.size(32.dp)) }
        }
    }
}

@Composable
private fun GuestProgress(position: Long, duration: Long, playing: Boolean) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 16.dp).testTag("party_progress")) {
        LinearProgressIndicator(progress = if (duration > 0) (position.toFloat() / duration).coerceIn(0f, 1f) else 0f, modifier = Modifier.fillMaxWidth())
        Spacer(Modifier.height(4.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(clockLabel(position), style = MaterialTheme.typography.labelSmall)
            Text(if (playing) "En lecture" else "En pause", style = MaterialTheme.typography.labelSmall)
            Text(clockLabel(duration), style = MaterialTheme.typography.labelSmall)
        }
    }
}

private fun clockLabel(ms: Long): String {
    val seconds = (ms / 1000).coerceAtLeast(0)
    return "%d:%02d".format(seconds / 60, seconds % 60)
}

@Composable
private fun SectionTitle(text: String) {
    Text(text, Modifier.padding(start = 20.dp, end = 20.dp, top = 18.dp, bottom = 6.dp), style = MaterialTheme.typography.titleMedium)
}

@Composable
private fun SessionCard(session: PartySession) {
    val clipboard = LocalClipboardManager.current
    GagCard(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp)) {
        Column(Modifier.padding(18.dp)) {
            Text("Code de la session", style = MaterialTheme.typography.labelLarge)
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(session.code, Modifier.weight(1f).testTag("party_session_code"), style = MaterialTheme.typography.headlineLarge, letterSpacing = 6.sp)
                IconButton({ clipboard.setText(AnnotatedString(session.code)) }, Modifier.testTag("party_copy")) {
                    Icon(Icons.Outlined.ContentCopy, "Copier le code")
                }
            }
            Spacer(Modifier.height(6.dp))
            Text("${session.members.size} sur $PARTY_MAX_MEMBERS personnes", style = MaterialTheme.typography.bodySmall)
            Spacer(Modifier.height(8.dp))
            Text("Donnez ce code à vos proches (et le mot de passe, s’il y en a un) : ils rejoignent et entendent ce que vous écoutez.", style = MaterialTheme.typography.bodyMedium)
        }
    }
}

private fun messageText(message: PartyMessage): String = when (message) {
    PartyMessage.INVALID_CODE -> "Ce code n’est pas valide : il compte $PARTY_CODE_LENGTH caractères, lettres et chiffres."
    PartyMessage.NOT_FOUND -> "Aucune session ne correspond à ce code. Vérifiez-le avec l’hôte."
    PartyMessage.WRONG_PASSWORD -> "Mot de passe incorrect. Demandez-le à l’hôte."
    PartyMessage.UNREACHABLE -> "Impossible de joindre le serveur pour l’instant."
    PartyMessage.SESSION_FULL -> "Cette session est complète ($PARTY_MAX_MEMBERS personnes au maximum)."
    PartyMessage.INVALID_SERVER -> "Cette adresse n’est pas valide. Exemple : mon-relais.onrender.com"
    PartyMessage.ENDED -> "L’hôte a terminé la session."
    PartyMessage.CONNECTION_LOST -> "La connexion au serveur a été perdue."
}
