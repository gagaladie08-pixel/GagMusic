package com.gagmusic.app.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.gagmusic.app.PartyViewModel
import com.gagmusic.app.data.PARTY_MAX_CHAT
import com.gagmusic.app.data.PARTY_MAX_VOICE_MS
import com.gagmusic.app.data.PartyChatLine
import com.gagmusic.app.data.PartySession
import com.gagmusic.app.data.Track
import com.gagmusic.app.ui.components.Artwork
import com.gagmusic.app.ui.components.PuzzleBackdrop
import com.gagmusic.app.ui.theme.LocalEffects
import com.gagmusic.app.ui.theme.LocalUniverse
import com.gagmusic.app.ui.theme.UniverseBackdrop
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.delay

private val REACTIONS = com.gagmusic.app.data.PARTY_REACTIONS

/** The session's messages over the song's living cover, the same one as behind the lyrics. */
@Composable
internal fun PartyChatScreen(vm: PartyViewModel, session: PartySession, track: Track?, playing: Boolean, onPlayer: () -> Unit) {
    val t = LocalUniverse.current
    val lines by vm.chat.collectAsStateWithLifecycle()
    val playingVoice by vm.playingVoice.collectAsStateWithLifecycle()
    val autoPlay by vm.voiceAutoPlay.collectAsStateWithLifecycle()
    // The empty pointerInput keeps touches away from the library underneath.
    Box(Modifier.fillMaxSize().background(t.background).pointerInput(Unit) {}.testTag("party_chat")) {
        if (track != null) {
            PuzzleBackdrop(track.artwork, playing, medley = true)
            Box(Modifier.fillMaxSize().background(t.background.copy(alpha = .65f)))
        }
        if (lines.isEmpty()) UniverseBackdrop(overlay = true)
        Column(Modifier.fillMaxSize().safeDrawingPadding().padding(horizontal = 12.dp)) {
            MiniBand(track, session.members.size, onPlayer)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                TextButton({ vm.setVoiceAutoPlay(!autoPlay) }, Modifier.testTag("party_voice_auto")) {
                    Icon(if (autoPlay) Icons.Outlined.VolumeUp else Icons.Outlined.VolumeOff, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(if (autoPlay) "Lecture auto des vocaux" else "Lecture auto coupée", style = MaterialTheme.typography.labelMedium)
                }
            }
            if (lines.isEmpty()) EmptyChat(Modifier.weight(1f))
            else {
                val list = rememberLazyListState()
                // Show the newest message whenever one arrives.
                LaunchedEffect(lines.size) { list.animateScrollToItem(lines.lastIndex) }
                LazyColumn(Modifier.weight(1f).fillMaxWidth(), state = list, verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.Bottom)) {
                    items(lines, key = { it.number }) { line ->
                        if (line.notice) Text(line.text, Modifier.fillMaxWidth().padding(vertical = 4.dp).testTag("party_notice_${line.number}"),
                            style = MaterialTheme.typography.labelMedium, color = LocalUniverse.current.accent, textAlign = TextAlign.Center)
                        else Bubble(line, line.fromId == session.selfId, playingVoice == line.number) { vm.toggleVoice(line) }
                    }
                }
            }
            Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
                REACTIONS.forEach { emoji ->
                    Box(
                        Modifier.clip(RoundedCornerShape(50)).background(t.background.copy(alpha = .8f))
                            .border(1.dp, t.accent.copy(alpha = .35f), RoundedCornerShape(50))
                            .clickable { vm.sendChat(emoji) }.padding(horizontal = 18.dp, vertical = 8.dp).testTag("party_react_$emoji"),
                    ) { Text(emoji, fontSize = 20.sp) }
                }
            }
            InputBar(vm, session.voice)
        }
    }
}

@Composable
private fun MiniBand(track: Track?, members: Int, onPlayer: () -> Unit) {
    val t = LocalUniverse.current
    val shape = RoundedCornerShape(20.dp)
    Row(
        Modifier.fillMaxWidth().padding(top = 8.dp).clip(shape).background(t.background.copy(alpha = .85f))
            .border(1.dp, t.accent.copy(alpha = .35f), shape).clickable(onClickLabel = "Revenir au lecteur", onClick = onPlayer)
            .padding(8.dp).testTag("party_chat_band"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (track != null) {
            Artwork(track.artwork, track.title, Modifier.size(48.dp).clip(RoundedCornerShape(12.dp)))
            Spacer(Modifier.width(12.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(track?.title ?: "En attente de la musique", style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(8.dp).clip(CircleShape).background(Color(0xFFFF4646)))
                Spacer(Modifier.width(6.dp))
                Text("En direct · $members ${if (members > 1) "personnes" else "personne"}", style = MaterialTheme.typography.labelMedium, color = t.accent)
            }
        }
        Icon(Icons.Outlined.ChevronRight, null, tint = t.accent)
    }
}

@Composable
private fun EmptyChat(modifier: Modifier) {
    val scale = if (LocalEffects.current) {
        rememberInfiniteTransition(label = "discussion").animateFloat(1f, 1.05f, infiniteRepeatable(tween(1400), RepeatMode.Reverse), label = "souffle").value
    } else 1f
    Column(modifier.fillMaxWidth().testTag("party_chat_empty"), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        Text("Lancez la discussion", Modifier.scale(scale), style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
        Text("Écrivez, parlez ou touchez une réaction", style = MaterialTheme.typography.bodyMedium, color = LocalUniverse.current.accent, textAlign = TextAlign.Center)
    }
}

@Composable
private fun Bubble(line: PartyChatLine, mine: Boolean, heard: Boolean, onVoice: () -> Unit) {
    val t = LocalUniverse.current
    val fill = if (mine) t.accent.copy(alpha = .9f).compositeOver(t.background) else t.background.copy(alpha = .88f)
    val ink = if (!mine) MaterialTheme.colorScheme.onBackground else if (fill.luminance() > .35f) Color.Black else Color.White
    val time = remember(line.serverTimeMs) { SimpleDateFormat("HH:mm", Locale.FRANCE).format(Date(line.serverTimeMs)) }
    Row(Modifier.fillMaxWidth().testTag("party_chat_line"), horizontalArrangement = if (mine) Arrangement.End else Arrangement.Start, verticalAlignment = Alignment.Bottom) {
        if (!mine) {
            Box(Modifier.size(32.dp).clip(CircleShape).background(t.background).border(1.dp, t.accent, CircleShape), contentAlignment = Alignment.Center) {
                // By code point: a name may start with an emoji.
                val initial = if (line.name.isEmpty()) "?" else String(Character.toChars(line.name.codePointAt(0))).uppercase()
                Text(initial, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onBackground)
            }
            Spacer(Modifier.width(8.dp))
        }
        Column(Modifier.widthIn(max = 280.dp).clip(RoundedCornerShape(18.dp)).background(fill)
            .then(if (line.voice != null) Modifier.clickable(onClickLabel = if (heard) "Arrêter" else "Écouter", onClick = onVoice) else Modifier)
            .padding(horizontal = 14.dp, vertical = 8.dp).width(IntrinsicSize.Max)) {
            if (!mine) Text(line.name, style = MaterialTheme.typography.labelSmall, color = t.accent, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (line.voice != null) Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(if (heard) Icons.Outlined.Stop else Icons.Outlined.PlayArrow, null, tint = ink)
                Spacer(Modifier.width(8.dp))
                Text("Vocal · ${seconds(line.voiceMs)}", color = ink, style = MaterialTheme.typography.bodyMedium)
            } else Text(line.text, color = ink, style = MaterialTheme.typography.bodyMedium)
            Text(time, Modifier.align(Alignment.End), style = MaterialTheme.typography.labelSmall, color = ink.copy(alpha = .65f))
        }
    }
}

private fun seconds(ms: Long): String = (ms / 1000).coerceAtLeast(0).let { "%d:%02d".format(it / 60, it % 60) }

/** A rounded field; its button sends the text, or records a voice message while held when the field is empty. */
@Composable
private fun InputBar(vm: PartyViewModel, voiceSupported: Boolean) {
    val t = LocalUniverse.current
    val context = LocalContext.current
    var draft by rememberSaveable { mutableStateOf("") }
    var hint by remember { mutableStateOf("") }
    val recording by vm.recording.collectAsStateWithLifecycle()
    val askMicrophone = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        hint = if (granted) "Micro autorisé : maintenez le bouton pour parler" else "Sans le micro, impossible d’envoyer un vocal"
    }
    var elapsed by remember { mutableLongStateOf(0) }
    LaunchedEffect(recording) {
        elapsed = 0
        while (recording) { delay(1000); elapsed += 1000 }
    }
    LaunchedEffect(hint) { if (hint.isNotEmpty()) { delay(3500); hint = "" } }
    // Leaving the screen never leaves the microphone open.
    DisposableEffect(Unit) { onDispose { vm.finishVoice(send = false) } }
    val status = when {
        recording -> "● Enregistrement ${seconds(elapsed)} / ${seconds(PARTY_MAX_VOICE_MS)} · relâchez pour envoyer"
        else -> hint
    }
    if (status.isNotEmpty()) Text(status, Modifier.fillMaxWidth().padding(top = 6.dp).testTag("party_voice_status"), style = MaterialTheme.typography.labelMedium, color = t.accent, textAlign = TextAlign.Center)
    Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        OutlinedTextField(
            draft, { draft = it.take(PARTY_MAX_CHAT) }, Modifier.weight(1f).testTag("party_chat_input"),
            placeholder = { Text("Votre message") }, maxLines = 3, shape = RoundedCornerShape(28.dp),
            colors = OutlinedTextFieldDefaults.colors(focusedContainerColor = t.background.copy(alpha = .85f), unfocusedContainerColor = t.background.copy(alpha = .85f)),
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
        )
        Spacer(Modifier.width(8.dp))
        val onFill = if (t.accent.luminance() > .35f) Color.Black else Color.White
        val button = Modifier.size(52.dp).clip(CircleShape).background(t.accent)
        if (draft.isNotBlank()) {
            Box(button.clickable { if (vm.sendChat(draft)) draft = "" }.testTag("party_chat_send"), contentAlignment = Alignment.Center) {
                Icon(Icons.AutoMirrored.Outlined.Send, "Envoyer", tint = onFill)
            }
        } else {
            Box(
                Modifier.scale(if (recording) 1.25f else 1f).then(button).testTag("party_voice_record")
                    .semantics { contentDescription = "Maintenir pour enregistrer un vocal" }
                    .pointerInput(voiceSupported) {
                        awaitEachGesture {
                            awaitFirstDown()
                            when {
                                !voiceSupported -> hint = "Les vocaux attendent la mise à jour du serveur"
                                ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED ->
                                    askMicrophone.launch(Manifest.permission.RECORD_AUDIO)
                                else -> {
                                    hint = ""
                                    vm.startVoice()
                                    // A finger dragged off the button cancels the message.
                                    val released = waitForUpOrCancellation() != null
                                    vm.finishVoice(send = released)
                                }
                            }
                        }
                    },
                contentAlignment = Alignment.Center,
            ) { Icon(Icons.Outlined.Mic, null, tint = onFill) }
        }
    }
}
