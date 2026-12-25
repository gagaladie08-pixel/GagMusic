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
import androidx.compose.runtime.saveable.rememberSaveable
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

internal val Night = Color(0xFF0B0A1F)
internal val Velvet = Color(0xFF5A0F24)
internal val Gold = Color(0xFFE9C46A)
internal val CyberNight = Color(0xFF04121F)
internal val Cyber = Color(0xFF0B4F6C)
internal val WHEN = DateTimeFormatter.ofPattern("d MMMM 'à' HH'h'mm", Locale.FRENCH)
internal fun stamp(at: Long) = Instant.ofEpochMilli(at).atZone(ZoneId.systemDefault()).format(WHEN)

/** One chapter: the colours of its lot, the songs chained under it, and what it shows. */
internal class Page(
    val colors: List<Color>,
    val soundtrack: List<Track> = emptyList(),
    val content: @Composable (play: (Track) -> Unit, stop: () -> Unit) -> Unit,
)

/**
 * The Gag Wrapped. Its extracts play on a player of their own, outside the playback service,
 * so they are never recorded as listens.
 */
@Composable
internal fun WrappedPlayer(year: Int, pages: List<Page>, onClose: () -> Unit) {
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
        val play: (Track) -> Unit = { track ->
            // Start a third of the way in: openings are often quiet.
            player.setMediaItem(MediaItem.fromUri(track.id), track.durationMs / 3)
            player.prepare(); player.play()
        }
        var chapter by rememberSaveable { mutableIntStateOf(0) }
        val page = pages[chapter.coerceIn(0, pages.lastIndex)]
        LaunchedEffect(chapter) {
            player.stop()
            var i = 0
            while (page.soundtrack.isNotEmpty()) { play(page.soundtrack[i++ % page.soundtrack.size]); delay(10_000) }
        }
        Column(Modifier.fillMaxSize().background(Brush.verticalGradient(page.colors)).systemBarsPadding().padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("GAG WRAPPED $year · ${chapter + 1}/${pages.size}", color = Gold)
                TextButton(onClose) { Text("Fermer", color = Color.White) }
            }
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                key(chapter) { page.content(play) { player.stop() } }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                TextButton({ chapter-- }, enabled = chapter > 0) { Text("Retour", color = Color.White) }
                if (chapter == pages.lastIndex) TextButton({ chapter = 0 }) { Text("Revoir", color = Color.White) }
                Button({ if (chapter < pages.lastIndex) chapter++ else onClose() }) { Text(if (chapter < pages.lastIndex) "Suivant" else "Terminer") }
            }
        }
    }
}

internal fun emptyPage(year: Int) = Page(listOf(Night, Velvet)) { _, _ -> Line("Pas encore d’écoutes en $year.") }

/** Lots 1 and 2: the opening, then "Qui tu es". */
internal fun openingPages(story: WrappedStory, profile: WrappedProfile): List<Page> {
    val velvet = listOf(Night, Velvet); val cyber = listOf(CyberNight, Cyber)
    val months = story.doors.toSortedMap().values.map { it.track }.distinctBy { it.id }
    val repeated = (profile.obsessions + profile.loops).map { it.track }.distinctBy { it.id }
    return listOf(
        Page(velvet) { play, stop -> Trailer(story, play, stop) },
        Page(velvet) { play, _ -> story.intro?.let { LaunchedEffect(Unit) { play(it.track) }; Song("Tout a commencé le ${stamp(it.at)}", it) } },
        Page(velvet) { play, stop -> Doors(story, play, stop) },
        Page(velvet, months) { _, _ -> Minutes(story) },
        Page(velvet) { play, _ -> Milestones(story, play) },
        Page(cyber, repeated) { _, _ -> Status(profile) },
        Page(cyber) { play, _ -> Reveal(profile.day.map { Slide(it.first, it.second.track, detail = "${it.second.count} écoutes") }, play) },
        Page(cyber, repeated) { _, _ -> Marathon(profile) },
        Page(cyber) { play, _ -> Reveal(ranked(profile.loops) { "${it.count} fois d’affilée" }, play) },
        Page(cyber) { play, _ -> Reveal(ranked(profile.obsessions) { "${it.count} fois le ${stamp(it.at).substringBefore(" à")}" }, play) },
    )
}

@Composable
internal fun Line(text: String, size: Int = 22, color: Color = Color.White) =
    Text(text, color = color, fontSize = size.sp, lineHeight = (size + 6).sp, textAlign = TextAlign.Center)

@Composable
internal fun Cover(track: Track, modifier: Modifier = Modifier) =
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
private fun Trailer(story: WrappedStory, play: (Track) -> Unit, stop: () -> Unit) {
    var index by remember { mutableIntStateOf(0) }
    val curtain = remember { Animatable(1f) }
    LaunchedEffect(Unit) { curtain.animateTo(0f, tween(1500)) }
    LaunchedEffect(story) {
        story.trailer.forEachIndexed { i, track -> index = i; play(track); delay(6_000) }
        stop()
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

internal fun monthName(month: Int) = Month.of(month).getDisplayName(TextStyle.FULL, Locale.FRENCH)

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

internal data class Slide(val title: String, val track: Track, val main: String = track.title, val sub: String = track.artist, val detail: String = "")

/** Fifth place first. */
private fun ranked(counts: List<WrappedCount>, detail: (WrappedCount) -> String) =
    counts.mapIndexed { i, c -> Slide("Numéro ${i + 1}", c.track, detail = detail(c)) }.reversed()

/** Shows the slides one at a time, each with its extract; a touch moves on. */
@Composable
internal fun Reveal(slides: List<Slide>, play: (Track) -> Unit, millis: Long = 15_000) {
    if (slides.isEmpty()) return Line("Pas encore assez d’écoutes pour ce chapitre.")
    var index by remember { mutableIntStateOf(0) }
    LaunchedEffect(index) {
        play(slides[index].track)
        delay(millis)
        if (index < slides.lastIndex) index++
    }
    val slide = slides[index]
    Column(
        Modifier.clickable { index = if (index < slides.lastIndex) index + 1 else 0 },
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Line(slide.title, 24, Gold)
        Cover(slide.track, Modifier.size(240.dp))
        Line(slide.main, 26)
        Line(slide.sub, 18)
        if (slide.detail.isNotEmpty()) Line(slide.detail, 18, Gold)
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
