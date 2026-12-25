package com.gagmusic.app.ui.screens

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.MediaRecorder
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import com.gagmusic.app.data.Track
import com.gagmusic.app.data.WrappedYear
import java.io.File
import java.time.temporal.ChronoUnit

private val Cloud = listOf(Color(0xFF172554), Color(0xFF9D3C72))

private val CHALLENGES = listOf(
    "Découvrir plus d’artistes", "Écouter plus de minutes", "Battre ta série de jours", "Réécouter 20 titres oubliés",
    "Écouter 5 albums en entier", "Découvrir 100 nouveaux titres", "Varier au-delà de ton artiste n° 1",
    "Écouter chaque artiste de ta bibliothèque", "Un nouvel artiste chaque mois", "Moins d’écoutes entre minuit et 5 h",
)

/** What the listener leaves for next year. It stays in the private storage of the app. */
private fun capsule(context: Context, year: Int) = context.getSharedPreferences("wrapped_$year", Context.MODE_PRIVATE)
private fun media(context: Context, year: Int, name: String) = File(context.filesDir, "wrapped/$year/$name").apply { parentFile?.mkdirs() }

/** Lot 6, preceded by last year's capsule when there is one. */
internal fun endPages(y: WrappedYear, createPlaylist: (String, List<Track>) -> Unit): List<Page> {
    val best = y.songs().take(20).map { it.item }
    return listOf(
        Page(Cloud) { _, _ -> LastCapsule(y) },
        Page(Cloud, best.take(1)) { _, _ -> Challenges(y.year) },
        Page(Cloud, best.take(1)) { _, _ -> Capsule(y) },
        Page(Cloud) { _, stop -> Message(y.year, stop) },
        Page(Cloud, best.take(1)) { _, _ -> Credits(y, best, createPlaylist) },
    )
}

/** A choice of at most five entries, saved at once under [key]. */
@Composable
private fun Choice(year: Int, key: String, options: List<String>) {
    val context = LocalContext.current
    var chosen by remember { mutableStateOf(capsule(context, year).getStringSet(key, emptySet()).orEmpty().toSet()) }
    options.forEach { option ->
        FilterChip(option in chosen, {
            chosen = if (option in chosen) chosen - option else if (chosen.size < 5) chosen + option else chosen
            capsule(context, year).edit().putStringSet(key, chosen).apply()
        }, { Text(option, color = if (option in chosen) Night else Color.White) },
            colors = FilterChipDefaults.filterChipColors(selectedContainerColor = Gold))
    }
}

@Composable
private fun Challenges(year: Int) = Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), horizontalAlignment = Alignment.CenterHorizontally) {
    Line("Toi contre toi", 26, Gold)
    Line("Choisis jusqu’à 5 défis pour ${year + 1}", 16)
    Choice(year, "challenges", CHALLENGES)
}

@Composable
private fun Capsule(y: WrappedYear) = Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), horizontalAlignment = Alignment.CenterHorizontally) {
    Line("La capsule temporelle", 26, Gold)
    Line("Jusqu’à 5 titres", 18); Choice(y.year, "songs", remember { y.songs().take(15).map { it.item.title }.distinct() })
    Line("Jusqu’à 5 artistes", 18); Choice(y.year, "artists", remember { y.artists().take(15).map { it.item } })
    Line("Jusqu’à 5 albums", 18); Choice(y.year, "albums", remember { y.albums().take(15).map { it.item.album }.distinct() })
}

/** Text, voice or video. Only the video has a limit: five minutes. */
@Composable
private fun Message(year: Int, stopMusic: () -> Unit) {
    val context = LocalContext.current
    var text by remember { mutableStateOf(capsule(context, year).getString("text", "").orEmpty()) }
    var status by remember { mutableStateOf("") }
    var recorder by remember { mutableStateOf<MediaRecorder?>(null) }
    val audio = media(context, year, "message.m4a")
    val video = media(context, year, "message.mp4")
    val shot = File(context.cacheDir, "share/wrapped-$year.mp4")

    fun stopRecording() {
        val running = recorder ?: return
        recorder = null
        status = if (runCatching { running.stop() }.isSuccess) "Message audio enregistré." else { audio.delete(); "Enregistrement trop court." }
        running.release()
    }
    DisposableEffect(Unit) { onDispose { stopRecording() } }
    fun record() {
        @Suppress("DEPRECATION")
        val next = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) MediaRecorder(context) else MediaRecorder()
        runCatching {
            next.setAudioSource(MediaRecorder.AudioSource.MIC)
            next.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            next.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            next.setOutputFile(audio.absolutePath)
            next.prepare(); next.start()
        }.onSuccess { recorder = next; status = "Enregistrement en cours…" }
            .onFailure { next.release(); status = "Le micro n’est pas disponible." }
    }
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        status = if (result.resultCode == Activity.RESULT_OK && shot.length() > 0) {
            shot.copyTo(video, overwrite = true); shot.delete(); "Message vidéo enregistré."
        } else "Aucune vidéo enregistrée."
    }
    fun film() {
        shot.parentFile?.mkdirs()
        val uri: Uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", shot)
        val intent = Intent(MediaStore.ACTION_VIDEO_CAPTURE).putExtra(MediaStore.EXTRA_OUTPUT, uri)
            .putExtra(MediaStore.EXTRA_DURATION_LIMIT, 300).addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
        intent.clipData = android.content.ClipData.newRawUri("", uri)
        runCatching { camera.launch(intent) }.onFailure { status = "Aucune application caméra." }
    }
    val askMic = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { if (it) record() else status = "Accès au micro refusé." }
    val askCamera = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { if (it) film() else status = "Accès à la caméra refusé." }
    fun granted(permission: String) = ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED

    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Line("Un message à toi-même", 26, Gold)
        OutlinedTextField(text, { text = it; capsule(context, year).edit().putString("text", it).apply() }, Modifier.fillMaxWidth(),
            label = { Text("Ton texte") }, minLines = 3,
            colors = OutlinedTextFieldDefaults.colors(focusedTextColor = Color.White, unfocusedTextColor = Color.White))
        Button({
            stopMusic()
            if (recorder != null) stopRecording() else if (granted(Manifest.permission.RECORD_AUDIO)) record() else askMic.launch(Manifest.permission.RECORD_AUDIO)
        }) { Text(if (recorder != null) "Arrêter l’audio" else "Enregistrer un audio") }
        Button({ stopMusic(); if (granted(Manifest.permission.CAMERA)) film() else askCamera.launch(Manifest.permission.CAMERA) }, enabled = recorder == null) { Text("Filmer une vidéo (5 min max)") }
        Line(status, 14)
    }
}

@Composable
private fun LastCapsule(y: WrappedYear) {
    val context = LocalContext.current
    val before = y.year - 1
    val saved = capsule(context, before)
    if (saved.all.isEmpty() && !media(context, before, "message.m4a").exists() && !media(context, before, "message.mp4").exists())
        return Line("Place à ${y.year + 1}.\nTa capsule se prépare juste après.")
    fun open(name: String, type: String) {
        val copy = File(context.cacheDir, "share/$name").apply { parentFile?.mkdirs() }
        media(context, before, name).copyTo(copy, overwrite = true)
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", copy)
        runCatching { context.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(uri, type).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)) }
    }
    Column(Modifier.verticalScroll(rememberScrollState()), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Line("Ta capsule de $before", 26, Gold)
        val played = y.songs().map { it.item.title }.toSet()
        saved.getStringSet("songs", emptySet()).orEmpty().forEach { Line("$it : " + if (it in played) "toujours là" else "plus écouté", 16) }
        saved.getString("text", "")?.takeIf { it.isNotBlank() }?.let { Line(it, 18) }
        if (media(context, before, "message.m4a").exists()) Button({ open("message.m4a", "audio/mp4") }) { Text("Écouter ton message") }
        if (media(context, before, "message.mp4").exists()) Button({ open("message.mp4", "video/mp4") }) { Text("Voir ta vidéo") }
    }
}

@Composable
private fun Credits(y: WrappedYear, best: List<Track>, createPlaylist: (String, List<Track>) -> Unit) {
    val roles = remember {
        val artists = y.artists()
        val night = y.heard.filter { y.date(it.at).hour.let { h -> h >= 22 || h < 5 } }
        val comeback = y.heard.groupBy { it.track.artist }.mapValues { (_, listens) ->
            listens.zipWithNext { a, b -> ChronoUnit.DAYS.between(y.date(a.at), y.date(b.at)) }.maxOrNull() ?: 0L
        }.filter { it.value >= 60 }.maxByOrNull { it.value }?.key
        buildList {
            artists.firstOrNull()?.let { add("Premier rôle" to it.item) }
            y.twists().lastOrNull()?.let { add("Révélation de l’année" to it.artist) }
            y.artists(night).firstOrNull()?.let { add("Compagnon de nuit" to it.item) }
            comeback?.let { add("Retour inattendu" to it) }
            artists.filter { it.count == 1 }.forEach { add("Figurant" to it.item) }
        }
    }
    val roll = remember { Animatable(0f) }
    val scroll = rememberScrollState()
    LaunchedEffect(scroll.maxValue) { roll.animateTo(1f, tween(20_000, easing = LinearEasing)) }
    LaunchedEffect(roll.value) { scroll.scrollTo((scroll.maxValue * roll.value).toInt()) }
    var saved by remember { mutableStateOf(false) }
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(scroll), horizontalAlignment = Alignment.CenterHorizontally) {
            Spacer(Modifier.height(240.dp))
            roles.forEach { (role, name) -> Line(role, 14, Gold); Line(name, 22); Spacer(Modifier.height(16.dp)) }
            Line("À l’année prochaine", 30, Gold)
            Spacer(Modifier.height(80.dp))
        }
        Button({ createPlaylist("Wrapped ${y.year}", best); saved = true }, enabled = !saved && best.isNotEmpty()) {
            Text(if (saved) "Playlist créée" else "Créer ma playlist Wrapped")
        }
    }
}
