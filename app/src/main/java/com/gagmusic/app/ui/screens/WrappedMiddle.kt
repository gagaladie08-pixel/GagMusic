package com.gagmusic.app.ui.screens

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.gagmusic.app.data.LocalPlaylist
import com.gagmusic.app.data.Track
import com.gagmusic.app.data.WrappedListen
import com.gagmusic.app.data.WrappedStory
import com.gagmusic.app.data.WrappedProfile
import com.gagmusic.app.data.WrappedYear
import kotlinx.coroutines.delay
import java.time.format.DateTimeFormatter
import java.util.Locale

private val Villain = listOf(Color(0xFF12040A), Color(0xFF5B0A1A))
private val Disco = listOf(Color(0xFF1B0633), Color(0xFF8A0F5E))
private val Earth = listOf(Color(0xFF241203), Color(0xFF7A3E0B))
private val DAY = DateTimeFormatter.ofPattern("d MMMM yyyy", Locale.FRENCH)

/** Lots 3 to 5: the twists, the rankings and the review of the year. */
internal fun middlePages(y: WrappedYear, story: WrappedStory, profile: WrappedProfile, playlists: List<LocalPlaylist>, createPlaylist: (String, List<Track>) -> Unit): List<Page> {
    val songs = y.songs()
    val twists = y.twists()
    val falls = y.falls()
    val artists = y.artists().take(5)
    val albums = y.albums().take(5)
    // Outside the top five, so the guessing game gives nothing away.
    val mystery = songs.drop(5).take(20).shuffled(kotlin.random.Random(y.year)).take(5).map { it.item }
    val best = songs.take(10).map { it.item }
    return listOf(
        Page(Villain) { play, _ -> Reveal(twists.map { Slide("Le plot twist", it.song, it.artist, "De la ${it.from}ᵉ à la ${it.to}ᵉ place") }, play) },
        Page(Villain) { play, _ -> Falls(y, play) },
        Page(Villain) { play, _ -> TimeMachine(y, play) },
        Page(Disco) { play, _ ->
            Reveal(artists.mapIndexed { i, a -> Slide("Artiste numéro ${i + 1}", y.songOf(a.item), a.item, "${a.count} écoutes") }.reversed(), play)
        },
        Page(Disco) { play, _ -> Mystery(mystery, play) },
        Page(Disco) { play, _ ->
            Reveal(albums.mapIndexed { i, a ->
                val inside = y.songs(y.heard.filter { it.track.albumId == a.item.albumId }).take(3).joinToString { it.item.title }
                Slide("Album numéro ${i + 1}", a.item, a.item.album, "${a.count} écoutes", inside)
            }.reversed(), play)
        },
        Page(Disco) { _, _ -> Countdown(y) },
        Page(Disco) { play, _ ->
            Reveal(songs.take(10).mapIndexed { i, s -> Slide("Titre numéro ${i + 1}", s.item, detail = "${s.count} écoutes") }.reversed(), play, 10_000)
        },
        Page(Disco) { play, _ ->
            Reveal(songs.take(3).mapIndexed { i, s ->
                val mine = y.heard.filter { it.track.id == s.item.id }
                val month = mine.groupBy { y.date(it.at).monthValue }.maxBy { it.value.size }
                val record = mine.groupBy { y.date(it.at).toLocalDate() }.maxOf { it.value.size }
                Slide("L’histoire du numéro ${i + 1}", s.item, sub = "Découvert le ${y.date(mine.first().at).format(DAY)}",
                    detail = "Meilleur mois : ${monthName(month.key)} · record : $record en un jour")
            }.reversed(), play)
        },
        Page(Disco, best.take(3)) { _, _ -> Podium(y) },
        Page(Earth, best) { _, _ -> Data(y, playlists) },
        Page(Earth, best) { _, _ -> Journal(y, story, profile) },
        Page(Earth) { play, _ -> Forgotten(y, play, createPlaylist) },
    )
}

@Composable
private fun Falls(y: WrappedYear, play: (Track) -> Unit) {
    val falls = remember(y) { y.falls() }
    if (falls.isEmpty()) return Line("Aucune chute : tes favoris ont tenu bon.")
    var index by remember { mutableIntStateOf(0) }
    LaunchedEffect(index) { play(falls[index].song); delay(15_000); if (index < falls.lastIndex) index++ }
    val fall = falls[index]
    val top = fall.months.max().coerceAtLeast(1)
    Column(Modifier.clickable { index = (index + 1) % falls.size }, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Line("La chute", 24, Gold)
        Cover(fall.song, Modifier.size(180.dp))
        Line(fall.song.title)
        Line("${fall.before} écoutes, puis ${fall.after}", 16)
        Row(Modifier.height(90.dp), horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.Bottom) {
            fall.months.forEach { Box(Modifier.width(16.dp).height((86 * it / top + 4).dp).background(Gold)) }
        }
        Line("De janvier à décembre", 12)
    }
}

@Composable
private fun TimeMachine(y: WrappedYear, play: (Track) -> Unit) {
    var day by remember { mutableStateOf<java.time.LocalDate?>(null) }
    val chosen = day
    if (chosen == null) Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Line("Choisis un jour", 24, Gold)
        LazyColumn { items(y.days()) { d -> TextButton({ day = d }) { Text(d.format(DAY), color = Color.White) } } }
    } else Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
            Reveal(remember(chosen) { y.topOfDay(chosen).map { Slide(chosen.format(DAY), it) } }, play, 6_000)
        }
        TextButton({ day = null }) { Text("Choisir un autre jour", color = Color.White) }
    }
}

@Composable
private fun Mystery(tracks: List<Track>, play: (Track) -> Unit) {
    if (tracks.isEmpty()) return Line("Il faut plus de titres écoutés pour ce jeu.")
    var index by remember { mutableIntStateOf(0) }
    var shown by remember { mutableStateOf(false) }
    val veil = remember { Animatable(1f) }
    LaunchedEffect(index) {
        shown = false; veil.snapTo(1f); play(tracks[index])
        veil.animateTo(.35f, tween(12_000)); delay(3_000); shown = true
    }
    val track = tracks[index]
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Line("Juke-box mystère ${index + 1}/${tracks.size}", 22, Gold)
        Box(Modifier.size(240.dp)) {
            Cover(track, Modifier.fillMaxSize())
            if (!shown) Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = veil.value)))
        }
        Line(if (shown) "${track.title}, ${track.artist}" else "Quel est ce titre ?", 18)
        OutlinedButton({ if (!shown) shown = true else if (index < tracks.lastIndex) { shown = false; index++ } }) {
            Text(if (shown) "Pochette suivante" else "Révéler", color = Color.White)
        }
    }
}

@Composable
private fun Countdown(y: WrappedYear) {
    val top = y.songs().firstOrNull() ?: return Line("Pas encore de numéro 1.")
    val first = y.heard.first { it.track.id == top.item.id }
    val hints = listOf(
        "Tu l’as écouté ${top.count} fois.",
        "Vous vous êtes rencontrés le ${y.date(first.at).format(DAY)}.",
        "L’artiste commence par « ${top.item.artist.take(1)} ».",
    )
    var shown by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) { while (shown < hints.size) { delay(3_000); shown++ } }
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(18.dp)) {
        Line("Ton numéro 1 arrive…", 26, Gold)
        hints.take(shown).forEach { Line(it, 18) }
    }
}

/** The three favourite songs racing on their running total, month after month. */
@Composable
private fun Podium(y: WrappedYear) {
    val top = y.songs().take(3)
    if (top.isEmpty()) return Line("Pas encore de podium.")
    var month by remember { mutableIntStateOf(1) }
    LaunchedEffect(Unit) { while (month < 12) { delay(1_200); month++ } }
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Line("Le podium disputé · ${monthName(month)}", 22, Gold)
        top.forEach { song ->
            val total = y.heard.count { it.track.id == song.item.id && y.date(it.at).monthValue <= month }
            val width by animateFloatAsState(total.toFloat() / top.first().count, label = "podium")
            Column(Modifier.fillMaxWidth()) {
                Text("${song.item.title} · $total", color = Color.White)
                Box(Modifier.fillMaxWidth(width.coerceIn(.02f, 1f)).height(18.dp).background(Gold))
            }
        }
    }
}

@Composable
private fun Data(y: WrappedYear, playlists: List<LocalPlaylist>) {
    var tab by remember { mutableIntStateOf(0) }
    var month by remember { mutableIntStateOf(0) }
    val list: List<WrappedListen> = remember(month) { if (month == 0) y.heard else y.month(month) }
    val rows = remember(tab, month) {
        when (tab) {
            0 -> y.songs(list).map { "${it.item.title}, ${it.item.artist}" to it.count }
            1 -> y.artists(list).map { it.item to it.count }
            2 -> y.albums(list).map { it.item.album to it.count }
            else -> y.playlists(playlists, list).map { it.item.name to it.count }
        }.take(20)
    }
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Line("Ta Data en détail", 24, Gold)
        LazyRow { items(listOf("Titres", "Artistes", "Albums", "Playlists").withIndex().toList()) { (i, name) -> FilterChip(tab == i, { tab = i }, { Text(name, color = if (tab == i) Night else Color.White) }, colors = FilterChipDefaults.filterChipColors(selectedContainerColor = Gold)) } }
        LazyRow { items((0..12).toList()) { m -> TextButton({ month = m }) { Text(if (m == 0) "Année" else monthName(m), color = if (month == m) Gold else Color.White) } } }
        LazyColumn(Modifier.fillMaxSize()) {
            items(rows.withIndex().toList()) { (i, row) -> Text("${i + 1}. ${row.first} · ${row.second}", Modifier.padding(vertical = 6.dp), color = Color.White) }
        }
    }
}

@Composable
private fun Journal(y: WrappedYear, story: WrappedStory, profile: WrappedProfile) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val lines = listOfNotNull(
        "Édition spéciale : ${profile.status.label}",
        y.artists().firstOrNull()?.let { "${it.item} règne sur ${y.year}" },
        y.songs().firstOrNull()?.let { "Titre de l’année : ${it.item.title}" },
        "${story.minutes} minutes de musique environ",
        y.twists().lastOrNull()?.let { "Plot twist : ${it.artist} bondit à la ${it.to}ᵉ place" },
        profile.obsessions.firstOrNull()?.let { "Obsession : ${it.track.title}, ${it.count} fois en un jour" },
    )
    Column(Modifier.fillMaxWidth().background(Color(0xFFF3EBDD)).padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Line("LE JOURNAL ${y.year}", 28, Night)
        HorizontalDivider(color = Night)
        lines.forEach { Line(it, 17, Night) }
        Button({
            val send = android.content.Intent(android.content.Intent.ACTION_SEND).setType("text/plain")
                .putExtra(android.content.Intent.EXTRA_TEXT, "Mon année ${y.year} avec GagMusic\n" + lines.joinToString("\n"))
            context.startActivity(android.content.Intent.createChooser(send, "Partager"))
        }) { Text("Partager") }
    }
}

@Composable
private fun Forgotten(y: WrappedYear, play: (Track) -> Unit, createPlaylist: (String, List<Track>) -> Unit) {
    val tracks = remember { y.forgotten() }
    if (tracks.isEmpty()) return Line("Aucun oublié : tu as tout écouté cette année.")
    var saved by remember { mutableStateOf(false) }
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.weight(1f), contentAlignment = Alignment.Center) { Reveal(tracks.map { Slide("Les oubliés", it) }, play) }
        Button({ createPlaylist("Oubliés ${y.year}", tracks); saved = true }, enabled = !saved) { Text(if (saved) "Playlist créée" else "En faire une playlist") }
    }
}
