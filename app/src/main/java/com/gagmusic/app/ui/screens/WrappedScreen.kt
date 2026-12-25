package com.gagmusic.app.ui.screens

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import coil.compose.AsyncImage
import com.gagmusic.app.data.Track
import com.gagmusic.app.data.WrappedCount
import com.gagmusic.app.data.WrappedListen
import com.gagmusic.app.data.WrappedProfile
import com.gagmusic.app.data.WrappedStory
import kotlinx.coroutines.delay
import java.time.Instant
import java.time.Month
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale

private val Night = Color(0xFF0B0A1F)
private val Velvet = Color(0xFF5A0F24)
private val Gold = Color(0xFFE9C46A)
private val CyberNight = Color(0xFF04121F)
private val Cyber = Color(0xFF0B4F6C)
private const val LAST = 9
private val WHEN = DateTimeFormatter.ofPattern("d MMMM 'à' HH'h'mm", Locale.FRENCH)
private fun stamp(at: Long) = Instant.ofEpochMilli(at).atZone(ZoneId.systemDefault()).format(WHEN)

/**
 * Lots 1 and 2 of the Gag Wrapped. Its extracts play on a player of their own, outside the playback service,
 * so they are never recorded as listens.
 */
@Composable
fun WrappedScreen(story: WrappedStory, profile: WrappedProfile, onClose: () -> Unit) {
    Dialog(onClose, DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        val context = LocalContext.current
        val player = remember {
            ExoPlayer.Builder(context).build().apply {
                setAudioAttributes(AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MUSIC).build(), true)
                setHandleAudioBecomingNoisy(true)
                repeatMode = Player.REPEAT_MODE_ONE
            }
        }
        DisposableEffect(player) { onDispose { player.release() } }
        fun extract(track: Track) {
            // Start a third of the way in: openings are often quiet.
            player.setMediaItem(MediaItem.fromUri(track.id), track.durationMs / 3)
            player.prepare(); player.play()
        }

        var chapter by remember { mutableIntStateOf(0) }
        // Chapters without a song of their own chain ten-second extracts from the start of the year.
        val soundtrack = remember(story) { story.doors.toSortedMap().values.map { it.track }.distinctBy { it.id } }
        LaunchedEffect(chapter) {
            player.stop()
            when (chapter) {
                1 -> story.intro?.let { extract(it.track) }
                3, 4, 5, 7 -> {
                    var i = 0
                    while (soundtrack.isNotEmpty()) { extract(soundtrack[i++ % soundtrack.size]); delay(10_000) }
                }
            }
        }

        Column(Modifier.fillMaxSize().background(Brush.verticalGradient(if (chapter < 5) listOf(Night, Velvet) else listOf(CyberNight, Cyber))).systemBarsPadding().padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("GAG WRAPPED ${story.year}", color = Gold)
                TextButton(onClose) { Text("Fermer", color = Color.White) }
            }
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                if (story.listens == 0) Line("Pas encore d’écoutes en ${story.year}.")
                else when (chapter) {
                    0 -> Trailer(story, ::extract) { chapter = 1 }
                    1 -> story.intro?.let { Song("Tout a commencé le ${stamp(it.at)}", it) }
                    2 -> Doors(story, ::extract) { player.stop() }
                    3 -> Minutes(story)
                    4 -> Milestones(story, ::extract)
                    5 -> Status(profile)
                    6 -> Reveal(profile.day.map { Triple(it.first, it.second, "${it.second.count} écoutes") }, ::extract)
                    7 -> Marathon(profile)
                    8 -> Reveal(ranked(profile.loops) { "${it.count} fois d’affilée" }, ::extract)
                    else -> Reveal(ranked(profile.obsessions) { "${it.count} fois le ${stamp(it.at).substringBefore(" à")}" }, ::extract)
                }
            }
            if (story.listens > 0) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                TextButton({ chapter-- }, enabled = chapter > 0) { Text("Retour", color = Color.White) }
                Button({ if (chapter < LAST) chapter++ else onClose() }) { Text(if (chapter == 0) "Passer" else if (chapter < LAST) "Suivant" else "Terminer") }
            }
        }
    }
}

@Composable
private fun Line(text: String, size: Int = 22, color: Color = Color.White) =
    Text(text, color = color, fontSize = size.sp, lineHeight = (size + 6).sp, textAlign = TextAlign.Center)

@Composable
private fun Cover(track: Track, modifier: Modifier = Modifier) =
    AsyncImage(track.artwork, track.title, modifier.clip(RoundedCornerShape(12.dp)).background(Velvet))

@Composable
private fun Song(headline: String, listen: WrappedListen) = Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp)) {
    Line(headline, 20, Gold)
    Cover(listen.track, Modifier.size(240.dp))
    Line(listen.track.title, 26)
    Line(listen.track.artist, 18)
}

/** Ten covers, six seconds each, behind a curtain that opens. */
@Composable
private fun Trailer(story: WrappedStory, play: (Track) -> Unit, onEnd: () -> Unit) {
    var index by remember { mutableIntStateOf(0) }
    val curtain = remember { Animatable(1f) }
    LaunchedEffect(Unit) { curtain.animateTo(0f, tween(1500)) }
    LaunchedEffect(story) {
        story.trailer.forEachIndexed { i, track -> index = i; play(track); delay(6_000) }
        onEnd()
    }
    Box(contentAlignment = Alignment.Center) {
        story.trailer.getOrNull(index)?.let {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Cover(it, Modifier.size(260.dp)); Line("Voici ton ${story.year}", 28, Gold)
            }
        }
        Row(Modifier.fillMaxSize()) {
            if (curtain.value > 0f) {
                Box(Modifier.fillMaxHeight().fillMaxWidth(curtain.value / 2).background(Velvet))
                Spacer(Modifier.weight(1f))
                Box(Modifier.fillMaxHeight().width((180 * curtain.value).dp).background(Velvet))
            }
        }
    }
}

@Composable
private fun Doors(story: WrappedStory, play: (Track) -> Unit, stop: () -> Unit) {
    var open by remember { mutableStateOf<Int?>(null) }
    val month = open
    val listen = month?.let { story.doors[it] }
    if (month != null && listen != null) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Song("Premier morceau de ${monthName(month)}", listen)
            OutlinedButton({ stop(); open = null }) { Text("Fermer la porte", color = Color.White) }
        }
    } else LazyVerticalGrid(GridCells.Fixed(3), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        items((1..12).toList()) { m ->
            val first = story.doors[m]
            Box(
                Modifier.aspectRatio(.7f).clip(RoundedCornerShape(topStart = 40.dp, topEnd = 40.dp))
                    .background(if (first != null) Gold else Color.White.copy(alpha = .15f))
                    .clickable(enabled = first != null) { open = m; first?.let { play(it.track) } },
                contentAlignment = Alignment.Center,
            ) { Line(monthName(m), 14, if (first != null) Night else Color.White) }
        }
    }
}

private fun monthName(month: Int) = Month.of(month).getDisplayName(TextStyle.FULL, Locale.FRENCH)

@Composable
private fun Minutes(story: WrappedStory) {
    val count = remember { Animatable(0f) }
    LaunchedEffect(story) { count.animateTo(story.minutes.toFloat(), tween(3000)) }
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Line("Environ", 18)
        Line("%,d".format(Locale.FRENCH, count.value.toLong()), 56, Gold)
        Line("minutes de musique")
        Line("soit %.1f jours entiers".format(Locale.FRENCH, story.minutes / 1440.0), 18)
        Line("Estimation d’après la durée des ${story.listens} titres écoutés.", 13)
    }
}

@Composable
private fun Milestones(story: WrappedStory, play: (Track) -> Unit) {
    if (story.milestones.isEmpty()) return Line("Ton premier palier est à 100 écoutes. Tu en es à ${story.listens}.")
    LazyColumn(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        items(story.milestones) { (rank, listen) ->
            Row(Modifier.fillMaxWidth().clickable { play(listen.track) }, verticalAlignment = Alignment.CenterVertically) {
                Cover(listen.track, Modifier.size(64.dp)); Spacer(Modifier.width(14.dp))
                Column {
                    Text("${rank}ᵉ écoute", color = Gold)
                    Text(listen.track.title, color = Color.White)
                    Text(stamp(listen.at), color = Color.White.copy(alpha = .7f))
                }
            }
        }
    }
}

/** Fifth place first. */
private fun ranked(counts: List<WrappedCount>, detail: (WrappedCount) -> String) =
    counts.mapIndexed { i, c -> Triple("Numéro ${i + 1}", c, detail(c)) }.reversed()

/** Shows the entries one at a time, fifteen seconds each with their extract; a touch moves on. */
@Composable
private fun Reveal(entries: List<Triple<String, WrappedCount, String>>, play: (Track) -> Unit) {
    if (entries.isEmpty()) return Line("Pas encore assez d’écoutes pour ce chapitre.")
    var index by remember(entries) { mutableIntStateOf(0) }
    LaunchedEffect(entries, index) {
        play(entries[index].second.track)
        delay(15_000)
        if (index < entries.lastIndex) index++
    }
    val (title, entry, detail) = entries[index]
    Column(
        Modifier.clickable { if (index < entries.lastIndex) index++ else index = 0 },
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Line(title, 24, Gold)
        Cover(entry.track, Modifier.size(240.dp))
        Line(entry.track.title, 26)
        Line(entry.track.artist, 18)
        Line(detail, 18, Gold)
    }
}

@Composable
private fun Status(profile: WrappedProfile) {
    val scan = remember { Animatable(0f) }
    LaunchedEffect(Unit) { scan.animateTo(1f, tween(3000)) }
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp)) {
        if (scan.value < 1f) {
            Line("Analyse de ton année…", 20)
            LinearProgressIndicator(progress = { scan.value })
        } else {
            Line("Tu es", 20)
            Line(profile.status.label, 40, Gold)
            Line(profile.status.why, 18)
        }
    }
}

@Composable
private fun Marathon(profile: WrappedProfile) {
    val first = profile.marathon.firstOrNull() ?: return Line("Pas encore de marathon cette année.")
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Line("Ton marathon", 24, Gold)
        Line("${profile.marathonMinutes} min", 56)
        Line("${profile.marathon.size} titres sans pause de plus de 10 minutes", 18)
        Line("Départ, ${stamp(first.at)} : ${first.track.title}", 16)
        Line("Arrivée : ${profile.marathon.last().track.title}", 16)
    }
}
