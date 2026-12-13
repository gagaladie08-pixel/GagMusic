package com.gagmusic.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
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
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.gagmusic.app.PartyViewModel
import com.gagmusic.app.data.PARTY_CODE_LENGTH
import com.gagmusic.app.data.PARTY_MAX_MEMBERS
import com.gagmusic.app.data.PartyMessage
import com.gagmusic.app.data.PartyRole
import com.gagmusic.app.data.PartyRules
import com.gagmusic.app.data.PartySession
import com.gagmusic.app.playback.AudioTap
import com.gagmusic.app.playback.TapStats
import com.gagmusic.app.ui.components.GagCard
import com.gagmusic.app.ui.components.Notice
import com.gagmusic.app.ui.components.PageTitle
import com.gagmusic.app.ui.rememberKeptListState
import com.gagmusic.app.ui.theme.LocalUniverse
import kotlinx.coroutines.delay

@Composable
fun PartyScreen(vm: PartyViewModel, modifier: Modifier = Modifier) {
    val state by vm.state.collectAsStateWithLifecycle()
    val relayUrl by vm.relayUrl.collectAsStateWithLifecycle()
    val session = state.session
    var name by rememberSaveable { mutableStateOf(vm.savedName) }
    var code by rememberSaveable { mutableStateOf("") }
    var server by rememberSaveable { mutableStateOf(vm.relayUrl.value?.removePrefix("wss://") ?: "") }
    LazyColumn(modifier.fillMaxSize().testTag("party_screen"), state = rememberKeptListState("party"), contentPadding = PaddingValues(bottom = 24.dp)) {
        item { PageTitle("Listening Party", "Le même morceau, en même temps · $PARTY_MAX_MEMBERS personnes au maximum") }
        // Without a relay address nothing can leave this phone: say it instead of letting a code look useful.
        if (relayUrl == null) item { Notice("Aucun serveur n’est réglé : une session reste sur cet appareil et personne ne peut la rejoindre. Entrez l’adresse du serveur en bas de la page.", Modifier.testTag("party_offline_notice")) }
        state.message?.let { message -> item { Notice(messageText(message), Modifier.testTag("party_message")) } }
        if (session == null) {
            item {
                OutlinedTextField(name, { name = it.take(24) }, Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp).testTag("party_name"),
                    singleLine = true, label = { Text("Votre nom (facultatif)") })
            }
            item { SectionTitle("Créer une session") }
            item {
                Text("Vous êtes l’hôte : ce que vous écoutez est transmis aux participants tant que la session est ouverte. Eux n’ont besoin d’aucun fichier.",
                    Modifier.padding(horizontal = 20.dp), style = MaterialTheme.typography.bodyMedium)
            }
            item {
                Button({ vm.create(name) }, Modifier.padding(horizontal = 20.dp, vertical = 12.dp).testTag("party_create"), enabled = !state.joining) {
                    Icon(Icons.Outlined.Groups, null, Modifier.size(20.dp))
                    Spacer(Modifier.width(10.dp))
                    Text(if (state.joining) "Connexion…" else "Créer une session")
                }
            }
            item { SectionTitle("Rejoindre une session") }
            item {
                OutlinedTextField(code, { code = PartyRules.normalizeCode(it) }, Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp).testTag("party_code"),
                    singleLine = true, label = { Text("Code de la session") },
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters))
            }
            item {
                OutlinedButton({ vm.join(code, name) }, Modifier.padding(horizontal = 20.dp, vertical = 4.dp).testTag("party_join"),
                    enabled = code.length == PARTY_CODE_LENGTH && !state.joining) {
                    Text(if (state.joining) "Connexion…" else "Rejoindre")
                }
            }
            if (state.joining) item { Text("Un serveur gratuit endormi peut mettre environ une minute à répondre.", Modifier.padding(horizontal = 20.dp, vertical = 8.dp), style = MaterialTheme.typography.bodySmall) }
            item { SectionTitle("Serveur") }
            item {
                OutlinedTextField(server, { server = it.trim() }, Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp).testTag("party_server"),
                    singleLine = true, label = { Text("Adresse du serveur") }, placeholder = { Text("mon-relais.onrender.com") },
                    supportingText = { Text(if (relayUrl == null) "Aucune adresse enregistrée" else "Enregistrée : $relayUrl") })
            }
            item {
                OutlinedButton({ vm.saveRelayUrl(server) }, Modifier.padding(horizontal = 20.dp, vertical = 4.dp).testTag("party_server_save")) {
                    Text("Enregistrer l’adresse")
                }
            }
        } else {
            item { SessionCard(session) }
            items(session.members, key = { it.id }) { member ->
                Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 10.dp).testTag("party_member_${member.id}"), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Outlined.Person, null, Modifier.size(22.dp), tint = LocalUniverse.current.accent)
                    Spacer(Modifier.width(16.dp))
                    Text(member.name, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
                    if (member.isHost) Text("Hôte", style = MaterialTheme.typography.labelMedium, color = LocalUniverse.current.accent)
                }
            }
            item {
                OutlinedButton({ vm.leave(); code = "" }, Modifier.padding(horizontal = 20.dp, vertical = 16.dp).testTag("party_leave")) {
                    Icon(Icons.Outlined.Close, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(if (session.role == PartyRole.HOST) "Terminer la session" else "Quitter la session")
                }
            }
        }
        item { CaptureCard() }
    }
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
            Text(if (session.role == PartyRole.HOST) "Votre session" else "Session de ${session.host?.name ?: "l’hôte"}", style = MaterialTheme.typography.labelLarge)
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
            Text(
                if (session.role == PartyRole.HOST) "Donnez ce code à vos proches : ils rejoignent et entendent ce que vous écoutez."
                else "Le son vient de l’hôte : vous n’avez besoin d’aucun fichier. Il arrive avec environ 4 secondes de décalage, pour que tout le monde l’entende au même moment.",
                style = MaterialTheme.typography.bodyMedium,
            )
        }
    }
}

private fun messageText(message: PartyMessage): String = when (message) {
    PartyMessage.INVALID_CODE -> "Ce code n’est pas valide : il compte $PARTY_CODE_LENGTH caractères, lettres et chiffres."
    PartyMessage.NOT_FOUND -> "Aucune session ne correspond à ce code. Vérifiez-le avec l’hôte."
    PartyMessage.UNREACHABLE -> "Impossible de joindre le serveur pour l’instant."
    PartyMessage.SESSION_FULL -> "Cette session est complète ($PARTY_MAX_MEMBERS personnes au maximum)."
    PartyMessage.INVALID_SERVER -> "Cette adresse n’est pas valide. Exemple : mon-relais.onrender.com"
    PartyMessage.ENDED -> "L’hôte a terminé la session."
    PartyMessage.CONNECTION_LOST -> "La connexion au serveur a été perdue."
}

/**
 * Proof that the host's sound can be read from the player, before any network exists.
 * Play a track: the rate should sit near 172 Ko/s for CD-quality stereo and the bar should move.
 */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
@Composable
private fun CaptureCard() {
    var stats by remember { mutableStateOf(TapStats()) }
    LaunchedEffect(Unit) {
        while (true) {
            stats = AudioTap.poll()
            delay(500)
        }
    }
    val format = stats.format
    val line = when {
        !stats.supported -> "Ce morceau est en haute résolution : son format ne peut pas encore être capté."
        format == null -> "Lancez un morceau pour tester la capture."
        stats.bytesPerSecond == 0 -> "Lecteur en pause : rien n’est capté."
        else -> "${format.sampleRate} Hz · ${if (format.channelCount == 2) "stéréo" else "${format.channelCount} canaux"} · ${stats.bytesPerSecond / 1024} Ko/s capté"
    }
    GagCard(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp).testTag("party_capture")) {
        Column(Modifier.padding(18.dp)) {
            Text("Son capté sur ce téléphone", style = MaterialTheme.typography.labelLarge)
            Spacer(Modifier.height(6.dp))
            Text(line, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.testTag("party_capture_line"))
            Spacer(Modifier.height(10.dp))
            Box(Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)).background(LocalUniverse.current.primary.copy(alpha = .15f))) {
                Box(Modifier.fillMaxWidth(stats.peak).fillMaxHeight().background(LocalUniverse.current.accent))
            }
            Spacer(Modifier.height(8.dp))
            Text("Test seulement : rien n’est envoyé, le son est simplement lu depuis le lecteur.", style = MaterialTheme.typography.bodySmall)
        }
    }
}
