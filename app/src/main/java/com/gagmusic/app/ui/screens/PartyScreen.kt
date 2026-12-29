package com.gagmusic.app.ui.screens

import com.gagmusic.app.data.PartySummary
import com.gagmusic.app.data.PARTY_REACTIONS
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.alpha
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.Animatable
import android.os.SystemClock
import java.io.File
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CoroutineScope
import com.gagmusic.app.ui.components.PlayerTransport
import com.gagmusic.app.enrichment.AutoLyricState
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalClipboardManager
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
import com.gagmusic.app.data.PARTY_CODE_LENGTH
import com.gagmusic.app.data.PARTY_MAX_MEMBERS
import com.gagmusic.app.data.PARTY_MAX_PASSWORD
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
import com.gagmusic.app.ui.components.Notice
import com.gagmusic.app.ui.components.PageTitle
import com.gagmusic.app.ui.rememberKeptListState
import com.gagmusic.app.ui.theme.LocalUniverse
import kotlinx.coroutines.delay

/**
 * What the host's own player offers to the party screen. Guests never use it; they see what the relay
 * sends them.
 */
class HostPlayer(
    val playback: PlaybackUi,
    val track: Track?,
    val lyrics: SavedLyrics,
    val onToggle: () -> Unit,
    val onPrevious: () -> Unit,
    val onNext: () -> Unit,
    val onSeek: (Long) -> Unit,
    val automatic: AutoLyricState = AutoLyricState(),
    val onRepeat: () -> Unit = {},
    val onRepeatTimes: (Int) -> Unit = {},
    val queueSheet: @Composable (SnackbarHostState, CoroutineScope, () -> Unit) -> Unit = { _, _, _ -> },
)

@Composable
fun PartyScreen(vm: PartyViewModel, host: HostPlayer, modifier: Modifier = Modifier, onMinimize: () -> Unit = {}) {
    val state by vm.state.collectAsStateWithLifecycle()
    val session = state.session
    when {
        session == null -> EntryScreen(vm, state, host, modifier)
        !state.live -> LobbyScreen(vm, session, state.reconnecting, modifier)
        else -> SessionScreen(vm, state, session, host, modifier, onMinimize)
    }
}

private const val HOST_AWAY = "L’hôte est déconnecté, patientez…"

/** What a guest may read on a black screen once the host has ended the session: one is drawn each time. */
private val ENDINGS = listOf(
    "La session est terminée" to "Merci d’avoir écouté ensemble.",
    "Fin de la party 🎶" to "À la prochaine !",
    "La musique s’arrête ici" to "L’hôte a terminé la session.",
    "C’était un bon moment" to "Reviens quand tu veux sur GagMusic.",
    "Rideau !" to "Merci d’avoir partagé ce moment.",
    "Le dernier morceau est passé" to "On remet ça bientôt ?",
)

@Composable
fun PartyEndedScreen(summary: PartySummary?, onClose: () -> Unit) {
    // Kept through a rotation, drawn again for the next session.
    val (title, text) = ENDINGS[rememberSaveable { ENDINGS.indices.random() }]
    BackHandler(onBack = onClose)
    // The empty pointerInput keeps touches away from what is underneath.
    Column(Modifier.fillMaxSize().background(Color.Black).pointerInput(Unit) {}.safeDrawingPadding().padding(32.dp).testTag("party_ended"),
        verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(title, color = Color.White, style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
        Text(text, Modifier.padding(top = 12.dp), color = Color.White.copy(alpha = .7f), style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center)
        summary?.let {
            Text(it.sentence(), Modifier.padding(top = 24.dp).testTag("party_ended_summary"), color = Color.White, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
        }
        TextButton(onClose, Modifier.padding(top = 32.dp).testTag("party_ended_close")) { Text("Fermer", color = Color.White) }
    }
}

@Composable
private fun LobbyScreen(vm: PartyViewModel, session: PartySession, reconnecting: Boolean, modifier: Modifier) {
    val relayUrl by vm.relayUrl.collectAsStateWithLifecycle()
    LazyColumn(modifier.fillMaxSize().testTag("party_lobby"), contentPadding = PaddingValues(bottom = 24.dp)) {
        item { PageTitle("Votre session", "En attente d’invités") }
        if (relayUrl == null) item { Notice("Aucun serveur n’est réglé : personne ne peut rejoindre cette session.", Modifier.testTag("party_offline_notice")) }
        if (reconnecting) item { Notice("Connexion coupée · reconnexion…", Modifier.testTag("party_reconnecting")) }
        item { SessionCard(session, relayUrl) }
        item {
            Text("Dès que quelqu’un rejoint, le lecteur s’ouvre. En attendant, choisissez votre musique dans la bibliothèque.",
                Modifier.padding(horizontal = 20.dp, vertical = 8.dp), style = MaterialTheme.typography.bodyMedium)
        }
        items(session.members, key = { it.id }) { member ->
            Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 10.dp).testTag("party_member_${member.id}"), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.Person, null, Modifier.size(22.dp), tint = LocalUniverse.current.accent)
                Spacer(Modifier.width(16.dp))
                Text(if (member.away) "${member.name} · déconnecté" else member.name, Modifier.weight(1f).alpha(if (member.away) .45f else 1f), style = MaterialTheme.typography.titleSmall)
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
 * A live session on the real player's stage: members on top, then the same cover, lyrics, animations and
 * immersive mode as the player. The host drives its own player; a guest sees the host's song, shifted by
 * the same delay as the sound, and may pause it for itself only.
 */
@Composable
private fun SessionScreen(vm: PartyViewModel, state: PartyState, session: PartySession, host: HostPlayer, modifier: Modifier, onMinimize: () -> Unit) {
    val isHost = session.role == PartyRole.HOST
    val guest by vm.guestNow.collectAsStateWithLifecycle()
    val paused by vm.guestPaused.collectAsStateWithLifecycle()
    var clock by remember { mutableLongStateOf(SystemClock.elapsedRealtime()) }
    LaunchedEffect(isHost, guest.playing) {
        while (!isHost && guest.playing) {
            clock = SystemClock.elapsedRealtime()
            delay(250)
        }
    }
    // While the guest is paused, its picture stays where it stopped.
    val frozenAt = remember(paused, guest.track?.id) { guest.positionAt(SystemClock.elapsedRealtime()) }

    val context = LocalContext.current
    val cover = guest.track?.cover
    val coverUri by produceState("", cover) {
        value = if (isHost || cover == null) "" else withContext(Dispatchers.IO) {
            runCatching { File(context.cacheDir, "party-cover-${cover.contentHashCode()}.jpg").apply { writeBytes(cover) }.toURI().toString() }.getOrDefault("")
        }
    }
    val guestTrack = guest.track?.let {
        Track(id = it.id, title = it.title, artist = it.artist, album = "", albumId = 0, albumArtist = "", durationMs = it.durationMs,
            dateAdded = 0, year = 0, number = 0, fileName = "", size = 0, mimeType = "", displayCover = coverUri)
    }
    val track = if (isHost) host.track else guestTrack
    val playback = if (isHost) host.playback else PlaybackUi(
        connected = true, currentId = track?.id, playing = guest.playing && !paused,
        position = if (paused) frozenAt else guest.positionAt(clock), duration = guest.durationMs,
    )
    val lyrics = if (isHost) host.lyrics else SavedLyrics(original = guest.track?.lyrics.orEmpty(), originalTiming = guest.track?.timing.orEmpty())

    var confirmLeave by remember { mutableStateOf(false) }
    var chatOpen by rememberSaveable { mutableStateOf(false) }
    var queueOpen by remember { mutableStateOf(false) }
    var repeatDialog by remember { mutableStateOf(false) }
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val chat by vm.chat.collectAsStateWithLifecycle()
    // Messages that arrived while the chat was closed, counted from what was on screen when it was last closed.
    var seen by rememberSaveable { mutableIntStateOf(0) }
    LaunchedEffect(chatOpen, chat.size) { if (chatOpen) seen = chat.size }
    val unread = if (chatOpen) 0 else (chat.size - seen).coerceAtLeast(0)
    val bar: @Composable () -> Unit = { MembersBar(session, unread, onMinimize, { chatOpen = true }) { confirmLeave = true } }

    Box(modifier.fillMaxSize().testTag("party_session")) {
        if (chatOpen) {
            BackHandler { chatOpen = false }
            PartyChatScreen(vm, session, track, playback.playing) { chatOpen = false }
        } else if (track == null) {
            BackHandler { onMinimize() }
            // The empty pointerInput keeps touches away from the library underneath.
            Column(Modifier.fillMaxSize().background(LocalUniverse.current.background).pointerInput(Unit) {}.safeDrawingPadding()) {
                bar()
                Box(Modifier.weight(1f).fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                    Text(if (isHost) "Aucun morceau en cours. Réduisez la session avec la flèche et lancez un morceau."
                    else if (state.hostAway) HOST_AWAY else "En attente de la musique de l’hôte", style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
                }
            }
        } else PlayerStage(
            track, playback, lyrics, if (isHost) host.automatic else AutoLyricState(),
            blocked = queueOpen || repeatDialog || confirmLeave, snackbar = snackbar, onBack = onMinimize,
            header = { compact, _ ->
                Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                    bar()
                    if (!compact) Text("EN DIRECT · ${session.members.size}/$PARTY_MAX_MEMBERS", style = MaterialTheme.typography.labelMedium, color = LocalUniverse.current.accent)
                    Text(track.title, Modifier.testTag("party_title"), style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(track.artist, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            },
            footer = { compact ->
                Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                    PlayerTransport(
                        playback, compact,
                        onSeek = host.onSeek, onToggle = if (isHost) host.onToggle else vm::toggleGuestPause,
                        onPrevious = host.onPrevious, onNext = host.onNext, onRepeat = host.onRepeat,
                        onQueue = { queueOpen = true }, onRepeatTimes = { repeatDialog = true },
                        commands = isHost, showsPause = if (isHost) playback.playing else !paused,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                        PARTY_REACTIONS.forEach { emoji ->
                            Text(emoji, Modifier.clip(CircleShape).clickable { vm.sendReaction(emoji) }.padding(8.dp).testTag("party_player_react_$emoji"), fontSize = 22.sp)
                        }
                    }
                    SoundStatus(isHost, when {
                        state.reconnecting -> "Connexion coupée · reconnexion…"
                        state.hostAway -> HOST_AWAY
                        isHost -> "Vos invités vous entendent"
                        paused -> "En pause pour vous seul"
                        else -> "En direct avec ${session.members.firstOrNull { it.isHost }?.name.orEmpty()}"
                    })
                }
            },
            onSeek = if (isHost) host.onSeek else { _ -> },
            onPrevious = if (isHost) host.onPrevious else null,
            onNext = if (isHost) host.onNext else null,
        )
        if (!chatOpen) RisingReactions(vm)
    }
    if (queueOpen) host.queueSheet(snackbar, scope) { queueOpen = false }
    if (repeatDialog) RepeatTimesDialog(host.playback.repeatTimes, onDismiss = { repeatDialog = false }) { times ->
        host.onRepeatTimes(times); repeatDialog = false
    }
    if (confirmLeave) AlertDialog(
        onDismissRequest = { confirmLeave = false },
        title = { Text(if (isHost) "Terminer la session ?" else "Quitter la session ?") },
        text = { Text(if (isHost) "La musique s’arrêtera pour tous les invités." else "Vous n’entendrez plus la musique de l’hôte.") },
        confirmButton = { TextButton({ confirmLeave = false; vm.leave() }, Modifier.testTag("party_leave_confirm")) { Text(if (isHost) "Terminer" else "Quitter") } },
        dismissButton = { TextButton({ confirmLeave = false }) { Text("Annuler") } },
    )
}

/** Reactions float up over the cover and fade. Nothing here takes touches. */
@Composable
private fun RisingReactions(vm: PartyViewModel) {
    val reactions by vm.reactions.collectAsStateWithLifecycle()
    Box(Modifier.fillMaxSize()) {
        reactions.forEach { reaction ->
            key(reaction.number) {
                val rise = remember { Animatable(0f) }
                LaunchedEffect(Unit) { rise.animateTo(1f, tween(2_800)) }
                Column(Modifier.align(Alignment.BottomEnd)
                    .padding(end = (20 + reaction.number % 5 * 44).dp, bottom = (200 + rise.value * 260).dp)
                    .alpha(1f - rise.value), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(reaction.emoji, fontSize = 34.sp)
                    Text(reaction.name, style = MaterialTheme.typography.labelSmall, maxLines = 1)
                }
            }
        }
    }
}

@Composable
private fun MembersBar(session: PartySession, unread: Int, onMinimize: () -> Unit, onChat: () -> Unit, onLeave: () -> Unit) {
    val t = LocalUniverse.current
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp).testTag("party_members"), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onMinimize, Modifier.testTag("party_minimize")) { Icon(Icons.Outlined.KeyboardArrowDown, "Réduire la session") }
        Row(Modifier.weight(1f).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            session.members.forEach { member ->
                Row(Modifier.clip(RoundedCornerShape(50)).background(t.accent.copy(alpha = if (member.isHost) .22f else .12f))
                    .padding(horizontal = 12.dp, vertical = 6.dp).alpha(if (member.away) .4f else 1f).testTag("party_member_${member.id}"), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Outlined.Person, null, Modifier.size(16.dp), tint = t.accent)
                    Spacer(Modifier.width(6.dp))
                    Text(listOfNotNull(member.name, "hôte".takeIf { member.isHost }, "déconnecté".takeIf { member.away }).joinToString(" · "), style = MaterialTheme.typography.labelLarge, maxLines = 1)
                }
            }
        }
        TextButton(onChat, Modifier.testTag("party_chat_toggle")) {
            Text(
                when {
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

/** One plain sentence; a long press shows where the sound stands, so a silent session can still be traced. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SoundStatus(isHost: Boolean, sentence: String) {
    var details by remember { mutableStateOf(false) }
    var report by remember { mutableStateOf("") }
    LaunchedEffect(isHost, details) {
        while (details) {
            report = SoundReport.describe(isHost)
            delay(1_000)
        }
    }
    Text(
        if (details) report else sentence,
        Modifier.fillMaxWidth().combinedClickable(onClick = { details = false }, onLongClick = { details = true })
            .padding(vertical = 6.dp).testTag("party_sound_report"),
        style = MaterialTheme.typography.labelSmall, textAlign = TextAlign.Center,
    )
}

@Composable
internal fun SectionTitle(text: String) {
    Text(text, Modifier.padding(start = 20.dp, end = 20.dp, top = 18.dp, bottom = 6.dp), style = MaterialTheme.typography.titleMedium)
}

internal fun messageText(message: PartyMessage): String = when (message) {
    PartyMessage.INVALID_CODE -> "Ce code n’est pas valide : il compte $PARTY_CODE_LENGTH caractères, lettres et chiffres."
    PartyMessage.NOT_FOUND -> "Aucune session ne correspond à ce code. Vérifiez-le avec l’hôte."
    PartyMessage.WRONG_PASSWORD -> "Mot de passe incorrect. Demandez-le à l’hôte."
    PartyMessage.UNREACHABLE -> "Impossible de joindre le serveur pour l’instant."
    PartyMessage.SESSION_FULL -> "Cette session est complète ($PARTY_MAX_MEMBERS personnes au maximum)."
    PartyMessage.INVALID_SERVER -> "Cette adresse n’est pas valide. Exemple : mon-relais.onrender.com"
    PartyMessage.ENDED -> "L’hôte a terminé la session."
    PartyMessage.CONNECTION_LOST -> "La connexion au serveur a été perdue."
}
