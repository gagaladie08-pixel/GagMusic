package com.gagmusic.app.ui.onboarding

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.gagmusic.app.MainViewModel
import com.gagmusic.app.ui.theme.themeCatalog

private const val SWIPE_THRESHOLD = 60f
private const val MAX_TILT = 18f

/** Même ordre que themeCatalog. */
private val StageNames = listOf("Hologramme", "Stroboscope", "Plot Twist", "Haute Couture", "Bubblegum",
    "Rideau Rouge", "Venin Rose", "Apesanteur", "Golden Hour", "Chrome", "Phénix", "Prisme", "Manifeste",
    "Racines", "Double Jeu")

private val Lanes = linkedMapOf(
    "Électrique" to listOf("cyber", "disco", "rainbow"), "Venin" to listOf("villain", "venom", "angel"),
    "Prestige" to listOf("queen", "velvet", "chaos"), "Rêve" to listOf("cloud", "y2k", "solara"),
    "Révolution" to listOf("survivor", "revolution", "african"))

private fun stageName(id: String) = StageNames.getOrElse(themeCatalog.indexOfFirst { it.id == id }) { "Mon univers" }

@Composable
internal fun Library(vm: MainViewModel, askAudio: () -> Unit, demo: Boolean, startDemo: () -> Unit, next: () -> Unit) {
    val library by vm.repository.library.collectAsStateWithLifecycle()
    val count by animateIntAsState(if (demo) DEMO_COUNT else library.tracks.size, tween(2500), label = "count")
    Box(Modifier.fillMaxSize(), Alignment.Center) {
        library.tracks.mapNotNull { it.displayCover }.distinct().take(12).forEachIndexed { index, cover ->
            val angle = index * 2.4
            val radius = 40 + index * 12
            AsyncImage(cover, null, Modifier.offset((kotlin.math.cos(angle) * radius).dp, (kotlin.math.sin(angle) * radius - 80).dp)
                .size(64.dp).clip(CircleShape), contentScale = ContentScale.Crop)
        }
    }
    if (demo) DemoGalaxy()
    val message = if (library.loading) "Ta galaxie s’allume…" else "Ta musique reste sur ton téléphone."
    SceneColumn(if (library.permission || demo) "$count titres" else "L’allumage", message) {
        if (!library.permission) Button(askAudio) { Text("Ouvrir ma musique") }
        if (!library.permission && !demo) TextButton(startDemo) { Text("Voir la démonstration") }
        TextButton(next) { Text("Monter sur le catwalk") }
    }
}

@Composable
internal fun Catwalk(vm: MainViewModel, next: () -> Unit) {
    var lane by rememberSaveable { mutableStateOf<String?>(null) }
    val selected = lane
    Flash(selected)
    if (selected == null) {
        SceneColumn("Le catwalk", "Choisis ton allée.") {
            Lanes.keys.forEach { name ->
                Button({ lane = name; vm.themes.select(Lanes.getValue(name).first()) }, Modifier.fillMaxWidth()) { Text(name) }
            }
        }
    } else ThemeSwiper(vm, Lanes.getValue(selected), next)
}

@Composable
private fun ThemeSwiper(vm: MainViewModel, firstIds: List<String>, next: () -> Unit) {
    val order = remember(firstIds) { firstIds + themeCatalog.map { it.id }.filterNot { it in firstIds } }
    val state by vm.themes.state.collectAsStateWithLifecycle()
    val position = order.indexOf(state.selected).coerceAtLeast(0)
    val move by rememberUpdatedState { step: Int ->
        val current = order.indexOf(vm.themes.state.value.selected).coerceAtLeast(0)
        vm.themes.select(order[(current + step + order.size) % order.size])
    }
    Box(Modifier.fillMaxSize().pointerInput(Unit) {
        var drag = 0f
        detectHorizontalDragGestures(onDragStart = { drag = 0f }, onDragEnd = {
            if (kotlin.math.abs(drag) > SWIPE_THRESHOLD) move(if (drag < 0) 1 else -1)
        }) { _, amount -> drag += amount }
    }) {
        SceneColumn(stageName(order[position]), "${state.universe.name} · ${position + 1} sur ${order.size}") {
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextButton({ move(-1) }) { Text("Précédent") }
                Button(next) { Text("C’est le mien") }
                TextButton({ move(1) }) { Text("Suivant") }
            }
        }
    }
}

/** Inclinaison latérale en degrés, 0 si le téléphone n'a pas de capteur. */
@Composable
private fun rememberTilt(): Float {
    val context = LocalContext.current
    var tilt by remember { mutableFloatStateOf(0f) }
    DisposableEffect(Unit) {
        val manager = context.getSystemService(Context.SENSOR_SERVICE) as SensorManager
        val listener = object : SensorEventListener {
            override fun onSensorChanged(event: SensorEvent) { tilt = (-event.values[0] * 3f).coerceIn(-MAX_TILT, MAX_TILT) }
            override fun onAccuracyChanged(sensor: Sensor, accuracy: Int) = Unit
        }
        manager.getDefaultSensor(Sensor.TYPE_GRAVITY)?.let { manager.registerListener(listener, it, SensorManager.SENSOR_DELAY_UI) }
        onDispose { manager.unregisterListener(listener) }
    }
    return tilt
}

@Composable
internal fun Photocard(vm: MainViewModel, next: () -> Unit) {
    val library by vm.repository.library.collectAsStateWithLifecycle()
    val theme by vm.themes.state.collectAsStateWithLifecycle()
    var flipped by rememberSaveable { mutableStateOf(false) }
    val flip by animateFloatAsState(if (flipped) 180f else 0f, tween(600), label = "flip")
    val tilt = rememberTilt()
    val topArtist = remember(library.tracks) {
        library.tracks.groupingBy { it.artist }.eachCount().maxByOrNull { it.value }?.key ?: "Démonstration"
    }
    val colors = MaterialTheme.colorScheme
    val holo = Brush.linearGradient(listOf(colors.primary, colors.secondary, colors.tertiary, colors.primary),
        start = androidx.compose.ui.geometry.Offset(tilt * 30, 0f), end = androidx.compose.ui.geometry.Offset(700 + tilt * 30, 900f))
    Box(Modifier.fillMaxSize().padding(top = 48.dp), Alignment.TopCenter) {
        Card({ flipped = !flipped }, Modifier.size(240.dp, 340.dp).graphicsLayer { rotationY = flip + tilt; cameraDistance = 14 * density }) {
            val back = flip > 90f
            Column(Modifier.fillMaxSize().background(holo).graphicsLayer { if (back) rotationY = 180f }.padding(20.dp),
                Arrangement.Bottom) {
                Text(if (back) "GagMusic" else stageName(theme.selected), style = MaterialTheme.typography.headlineMedium, color = Color.White)
                Text(if (back) "${library.tracks.size} titres · $topArtist" else theme.universe.name, color = Color.White)
            }
        }
    }
    SceneColumn("Ta photocard", "Incline ton téléphone. Touche la carte pour la retourner.") {
        Button(next) { Text("Glisser dans le vinyle") }
    }
}

@Composable
internal fun Vinyl(vm: MainViewModel, onDone: () -> Unit) {
    val library by vm.repository.library.collectAsStateWithLifecycle()
    val track = remember(library.tracks) { library.tracks.randomOrNull() }
    val angle by rememberInfiniteTransition(label = "vinyl").animateFloat(
        0f, 360f, infiniteRepeatable(tween(5000, easing = LinearEasing)), label = "angle")
    var playing by rememberSaveable { mutableStateOf(false) }
    val size by animateDpAsState(if (playing) 180.dp else 260.dp, tween(900), label = "size")
    val lift by animateDpAsState(if (playing) (-110).dp else 0.dp, tween(900), label = "lift")
    fun start() {
        if (playing) return
        playing = true
        track?.let { vm.play(library.tracks, it) }
    }
    Box(Modifier.fillMaxSize(), Alignment.Center) {
        Box(Modifier.offset(y = lift).size(size).rotate(angle).clip(CircleShape).background(Color(0xFF111111))
            .border(6.dp, MaterialTheme.colorScheme.primary, CircleShape).clickable { start() }, Alignment.Center) {
            AsyncImage(track?.displayCover, "Lancer la chanson", Modifier.size(120.dp).clip(CircleShape)
                .background(MaterialTheme.colorScheme.primary), contentScale = ContentScale.Crop)
        }
    }
    SceneColumn(if (playing) track?.title ?: "Démonstration" else "La scène est à toi",
        if (playing) track?.artist ?: "Aucun titre chargé" else "Pose ton doigt sur le vinyle.") {
        if (playing) {
            LinearProgressIndicator(Modifier.fillMaxWidth())
            Button(onDone, Modifier.padding(top = 16.dp)) { Text("Entrer dans GagMusic") }
        }
    }
}
