package com.gagmusic.app.ui.screens

import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.gagmusic.app.PartyViewModel
import com.gagmusic.app.data.*
import com.gagmusic.app.ui.components.Artwork
import com.gagmusic.app.ui.components.GagCard
import com.gagmusic.app.ui.components.Notice
import com.gagmusic.app.ui.components.PageTitle
import com.gagmusic.app.ui.rememberKeptListState
import com.gagmusic.app.ui.theme.LocalUniverse
import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

private enum class EntryForm { HOME, CREATE, JOIN }

private val side = Modifier.fillMaxWidth().padding(vertical = 6.dp)
private val wide = Modifier.fillMaxWidth().padding(top = 14.dp).height(56.dp)
private val card = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp)

@Composable
internal fun EntryScreen(vm: PartyViewModel, state: PartyState, host: HostPlayer, modifier: Modifier) {
    val relayUrl by vm.relayUrl.collectAsStateWithLifecycle()
    val preview by vm.preview.collectAsStateWithLifecycle()
    val invite by PartyInvite.code.collectAsStateWithLifecycle()
    val clipboard = LocalClipboardManager.current
    val focused = LocalWindowInfo.current.isWindowFocused
    var form by rememberSaveable { mutableStateOf(EntryForm.HOME) }
    var name by rememberSaveable { mutableStateOf(vm.savedName) }
    var password by rememberSaveable { mutableStateOf("") }
    var code by rememberSaveable { mutableStateOf("") }
    var seen by rememberSaveable { mutableStateOf("") }

    fun open(next: EntryForm) { vm.dismissMessage(); form = next }
    fun fill(value: String) { code = value; open(EntryForm.JOIN) }

    BackHandler(enabled = form != EntryForm.HOME) { open(EntryForm.HOME) }
    // An invitation link wins; otherwise a copied invitation is used once. Nothing joins by itself.
    // A tapped link joins at once when a name is already known.
    LaunchedEffect(invite) {
        invite?.let { fill(it); seen = it; PartyInvite.code.value = null; if (name.isNotBlank()) vm.join(it, name, "") }
    }
    // Wakes a sleeping server as soon as the tab opens.
    var ready by remember { mutableStateOf(false) }
    LaunchedEffect(relayUrl) {
        val address = relayUrl?.replaceFirst("wss://", "https://") ?: return@LaunchedEffect
        while (!ready) {
            ready = withContext(Dispatchers.IO) {
                runCatching {
                    val link = URL(address).openConnection() as HttpURLConnection
                    link.connectTimeout = 90_000
                    link.readTimeout = 90_000
                    try { link.responseCode == 200 } finally { link.disconnect() }
                }.getOrDefault(false)
            }
            if (!ready) delay(3_000)
        }
    }
    LaunchedEffect(focused) {
        if (!focused) return@LaunchedEffect
        val found = clipboard.getText()?.text?.let { PartyInvite.codeIn(it) } ?: return@LaunchedEffect
        if (found != seen) { seen = found; fill(found) }
    }
    LaunchedEffect(form, code) { vm.peek(if (form == EntryForm.JOIN) code else "") }

    val codeError = state.message.takeIf { it == PartyMessage.NOT_FOUND || it == PartyMessage.INVALID_CODE || it == PartyMessage.SESSION_FULL }
    val passwordError = state.message.takeIf { it == PartyMessage.WRONG_PASSWORD }

    LazyColumn(modifier.fillMaxSize().testTag("party_screen"), state = rememberKeptListState("party"), contentPadding = PaddingValues(bottom = 24.dp)) {
        item { PageTitle("Listening Party", "Le même morceau, en même temps · $PARTY_MAX_MEMBERS personnes au maximum") }
        if (relayUrl != null) item {
            Text(if (ready) "● Serveur prêt" else "○ Réveil du serveur…", Modifier.padding(horizontal = 20.dp).testTag("party_server_state"),
                color = LocalUniverse.current.accent, style = MaterialTheme.typography.labelMedium)
        }
        if (relayUrl == null) item { Notice("Aucun serveur n’est réglé : personne ne peut rejoindre.", Modifier.testTag("party_offline_notice")) }
        if (codeError == null && passwordError == null) state.message?.let { item { Notice(messageText(it), Modifier.testTag("party_message")) } }
        if (form != EntryForm.HOME) item {
            TextButton({ open(EntryForm.HOME) }, Modifier.padding(horizontal = 12.dp).testTag("party_back")) {
                Icon(Icons.Outlined.ArrowBack, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)); Text("Retour")
            }
        }
        item {
            when (form) {
                EntryForm.HOME -> Column(card.padding(top = 24.dp)) {
                    host.track?.let { CurrentTrack(it) }
                    Button({ open(EntryForm.CREATE) }, wide.testTag("party_home_create")) { Text("Créer une session") }
                    OutlinedButton({ open(EntryForm.JOIN) }, wide.testTag("party_home_join")) { Text("Rejoindre une session") }
                }
                EntryForm.CREATE -> GagCard(card) {
                    Column(Modifier.padding(18.dp)) {
                        SectionSmall("Créer une session")
                        Row(Modifier.padding(vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            repeat(PARTY_MAX_MEMBERS) { i ->
                                Icon(if (i == 0) Icons.Outlined.Person else Icons.Outlined.PersonAdd, null,
                                    tint = LocalUniverse.current.accent.copy(alpha = if (i == 0) 1f else .35f))
                            }
                        }
                        host.track?.let { CurrentTrack(it) }
                        NameField(name) { name = it }
                        PasswordField(password, "Mot de passe (facultatif)", null) { password = it }
                        Button({ vm.create(name, password) }, wide.testTag("party_create"), enabled = !state.joining) {
                            Text(if (state.joining) "Connexion…" else "Créer la session")
                        }
                        QualityChoice(vm)
                    }
                }
                EntryForm.JOIN -> GagCard(card) {
                    Column(Modifier.padding(18.dp)) {
                        SectionSmall("Rejoindre une session")
                        CodeCells(code) { code = it; vm.dismissMessage() }
                        codeError?.let { ErrorLine(messageText(it)) }
                        TextButton({
                            val pasted = clipboard.getText()?.text.orEmpty()
                            code = PartyInvite.codeIn(pasted) ?: PartyRules.normalizeCode(pasted)
                            vm.dismissMessage()
                        }, Modifier.align(Alignment.End).testTag("party_paste")) { Text("Coller le code") }
                        preview?.let { Preview(it) }
                        NameField(name) { name = it }
                        PasswordField(password, "Mot de passe (si la session en a un)", passwordError?.let { messageText(it) }) { password = it; vm.dismissMessage() }
                        Button({ vm.join(code, name, password) }, wide.testTag("party_join"), enabled = code.length == PARTY_CODE_LENGTH && !state.joining) {
                            Text(if (state.joining) "Connexion…" else "Rejoindre")
                        }
                    }
                }
            }
        }
        if (state.joining) item {
            Text("Un serveur gratuit endormi peut mettre environ une minute à répondre.", Modifier.padding(horizontal = 20.dp), style = MaterialTheme.typography.bodySmall)
        }
    }
}

/** How much mobile data the party uses: the host's choice also decides what each guest downloads. */
@Composable
private fun QualityChoice(vm: PartyViewModel) {
    val chosen by vm.bitrate.collectAsStateWithLifecycle()
    Column(Modifier.padding(top = 14.dp)) {
        Text("Qualité du son", style = MaterialTheme.typography.labelLarge)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PARTY_BITRATES.forEach { rate ->
                FilterChip(chosen == rate, { vm.setBitrate(rate) },
                    label = { Text(if (rate == PARTY_DEFAULT_BITRATE) "${rate / 1000} kbit/s · économe" else "${rate / 1000} kbit/s") },
                    modifier = Modifier.testTag("party_quality_${rate / 1000}"))
            }
        }
        Text("Environ ${chosen / 1000 * 450 / 1000} Mo par heure et par invité.", style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
private fun CurrentTrack(track: Track) {
    val accent = LocalUniverse.current.accent
    Row(side.border(1.dp, accent, RoundedCornerShape(16.dp)).background(accent.copy(alpha = .12f), RoundedCornerShape(16.dp)).padding(12.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Artwork(track.artwork, track.title, Modifier.size(72.dp))
        Column(Modifier.padding(start = 12.dp).weight(1f)) {
            Text("La session commencera avec", color = accent, style = MaterialTheme.typography.labelSmall)
            Text(track.title, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleMedium)
            Text(track.artist, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
private fun SectionSmall(text: String) = Text(text, style = MaterialTheme.typography.titleLarge)

@Composable
private fun ErrorLine(text: String) =
    Text(text, Modifier.padding(top = 4.dp).testTag("party_message"), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)

@Composable
private fun CodeCells(code: String, onChange: (String) -> Unit) {
    BasicTextField(code, { onChange(PartyRules.normalizeCode(it)) }, side.testTag("party_code"), singleLine = true,
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters, keyboardType = KeyboardType.Ascii),
        decorationBox = {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                repeat(PARTY_CODE_LENGTH) { i ->
                    Box(Modifier.weight(1f).height(56.dp).border(if (i == code.length) 2.dp else 1.dp, LocalUniverse.current.accent, RoundedCornerShape(12.dp)),
                        contentAlignment = Alignment.Center) {
                        Text(code.getOrNull(i)?.toString().orEmpty(), style = MaterialTheme.typography.headlineSmall)
                    }
                }
            }
        })
}

@Composable
private fun Preview(preview: PartyPreview) {
    Column(side.testTag("party_preview")) {
        if (preview.protected) Text("Session protégée par un mot de passe", style = MaterialTheme.typography.bodyMedium)
        else {
            Text("Session de ${preview.host} · ${preview.members}/$PARTY_MAX_MEMBERS" + if (preview.members >= PARTY_MAX_MEMBERS) " (complète)" else "",
                style = MaterialTheme.typography.titleSmall)
            if (preview.title.isNotEmpty()) Text("En cours : ${preview.title} · ${preview.artist}", style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
private fun NameField(name: String, onChange: (String) -> Unit) =
    OutlinedTextField(name, { onChange(it.take(24)) }, side.testTag("party_name"), singleLine = true,
        label = { Text("Nom d’utilisateur") }, leadingIcon = { Icon(Icons.Outlined.Person, null) })

@Composable
private fun PasswordField(password: String, label: String, error: String?, onChange: (String) -> Unit) {
    var shown by remember { mutableStateOf(false) }
    OutlinedTextField(password, { onChange(it.take(PARTY_MAX_PASSWORD)) }, side.testTag("party_password"), singleLine = true,
        label = { Text(label) }, isError = error != null,
        supportingText = error?.let { { Text(it, Modifier.testTag("party_message")) } },
        leadingIcon = { Icon(Icons.Outlined.Lock, null) },
        trailingIcon = { IconButton({ shown = !shown }) { Icon(if (shown) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility, "Afficher le mot de passe") } },
        visualTransformation = if (shown) VisualTransformation.None else PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password))
}

@Composable
internal fun SessionCard(session: PartySession, relayUrl: String?) {
    val clipboard = LocalClipboardManager.current
    val context = LocalContext.current
    val link = relayUrl?.let { it.replaceFirst("wss://", "https://") + "/j/" + session.code }
    val message = "Rejoins mon écoute sur GagMusic. Code : ${session.code}" + link?.let { "\n$it" }.orEmpty()
    GagCard(card) {
        Column(Modifier.padding(18.dp)) {
            Text("Code de la session", style = MaterialTheme.typography.labelLarge)
            Text(session.code, Modifier.padding(vertical = 8.dp).testTag("party_session_code"), style = MaterialTheme.typography.displaySmall, letterSpacing = 8.sp)
            Text("${session.members.size} sur $PARTY_MAX_MEMBERS personnes", style = MaterialTheme.typography.bodySmall)
            Button({
                val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, message)
                context.startActivity(Intent.createChooser(send, "Envoyer l’invitation"))
            }, wide.testTag("party_share")) { Text("Partager (WhatsApp, SMS…)") }
            OutlinedButton({ clipboard.setText(AnnotatedString(session.code)) }, wide.testTag("party_copy")) { Text("Copier le code") }
        }
    }
}
