package com.gagmusic.app.ui.onboarding

import android.content.Context
import android.content.SharedPreferences
import android.media.ToneGenerator
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.gagmusic.app.MainViewModel
import com.gagmusic.app.ui.theme.GagTheme
import kotlinx.coroutines.delay
import kotlin.random.Random

private const val PREFS = "gagmusic_onboarding"
private const val KEY_DONE = "done"
private const val TAPS_TO_FILL = 10
private const val LIGHTS_PER_TAP = 22
private val Gold = listOf(Color(0xFFFFF7A8), Color(0xFFFFD400), Color(0xFFA36B00), Color(0xFFFFE45C))

enum class Scene { BEAT, WAVE, CONCERT, LIBRARY, CATWALK, CARD, VINYL }

/** Fait réapparaître l'introduction, sans toucher aux données de l'application. */
fun replayOnboarding(context: Context) {
    context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(KEY_DONE, false).apply()
}

/** Affiche l'onboarding au premier lancement, puis l'application. */
@Composable
fun OnboardingGate(vm: MainViewModel, askAudio: () -> Unit, app: @Composable () -> Unit) {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences(PREFS, Context.MODE_PRIVATE) }
    var done by remember { mutableStateOf(prefs.getBoolean(KEY_DONE, false)) }
    DisposableEffect(prefs) {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { store, _ -> done = store.getBoolean(KEY_DONE, false) }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        onDispose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    if (done) app() else OnboardingFlow(vm, askAudio) {
        prefs.edit().putBoolean(KEY_DONE, true).apply()
        done = true
    }
}

@Composable
private fun OnboardingFlow(vm: MainViewModel, askAudio: () -> Unit, onDone: () -> Unit) {
    var scene by rememberSaveable { mutableStateOf(Scene.BEAT) }
    var demo by rememberSaveable { mutableStateOf(false) }
    val theme by vm.themes.state.collectAsStateWithLifecycle()
    GagTheme(theme.universe, theme.effects) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Box(Modifier.fillMaxSize().systemBarsPadding()) {
                when (scene) {
                    Scene.BEAT -> Beat { scene = Scene.WAVE }
                    Scene.WAVE -> Wave { scene = Scene.CONCERT }
                    Scene.CONCERT -> Concert { scene = Scene.LIBRARY }
                    Scene.LIBRARY -> Library(vm, askAudio, demo, { demo = true }) { scene = Scene.CATWALK }
                    Scene.CATWALK -> Catwalk(vm) { scene = Scene.CARD }
                    Scene.CARD -> Photocard(vm) { scene = Scene.VINYL }
                    Scene.VINYL -> Vinyl(vm, onDone)
                }
                if (theme.effects && scene >= Scene.LIBRARY) Particles()
                if (scene != Scene.BEAT) TextButton(onDone, Modifier.align(Alignment.TopEnd)) { Text("Passer") }
            }
        }
    }
}

@Composable
internal fun SceneColumn(title: String, subtitle: String, content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxSize().padding(24.dp), Arrangement.Bottom, Alignment.CenterHorizontally) {
        Text(title, style = MaterialTheme.typography.headlineMedium, textAlign = TextAlign.Center)
        Text(subtitle, Modifier.padding(vertical = 12.dp), textAlign = TextAlign.Center)
        content()
    }
}

@Composable
private fun Beat(next: () -> Unit) {
    val haptic = LocalHapticFeedback.current
    val sound = rememberSound()
    var touched by remember { mutableStateOf(false) }
    val scale by rememberInfiniteTransition(label = "beat").animateFloat(
        1f, 1.8f, infiniteRepeatable(tween(450), RepeatMode.Reverse), label = "scale")
    LaunchedEffect(touched) {
        if (!touched) return@LaunchedEffect
        repeat(3) { haptic.performHapticFeedback(HapticFeedbackType.LongPress); sound(ToneGenerator.TONE_PROP_BEEP); delay(900) }
        next()
    }
    Box(Modifier.fillMaxSize().background(Color.Black), Alignment.Center) {
        Box(Modifier.size(64.dp).semantics { contentDescription = "Toucher pour commencer" }
            .clickable { touched = true }, Alignment.Center) {
            Box(Modifier.size(22.dp).scale(scale).background(Color(0xFFFF2E93), androidx.compose.foundation.shape.CircleShape))
        }
    }
}

@Composable
private fun Wave(next: () -> Unit) {
    val progress = remember { Animatable(0f) }
    LaunchedEffect(Unit) { progress.animateTo(1f, tween(1600)) }
    val ring = MaterialTheme.colorScheme.primary
    Canvas(Modifier.fillMaxSize()) {
        repeat(3) { index ->
            val local = (progress.value - index * .15f).coerceIn(0f, 1f)
            drawCircle(ring.copy(alpha = 1f - local), local * size.height, style = androidx.compose.ui.graphics.drawscope.Stroke(8f))
        }
    }
    Column(Modifier.fillMaxSize().scale(2f - progress.value), Arrangement.Center, Alignment.CenterHorizontally) {
        val gold = Brush.verticalGradient(Gold)
        StoneTitle(gold)
        Text("Welcome back\nto the music\nindustry, bitch", textAlign = TextAlign.Center,
            style = TextStyle(brush = gold, fontSize = 36.sp, fontFamily = FontFamily.Cursive, fontWeight = FontWeight.Bold))
        Spacer(Modifier.height(40.dp))
        Button(next) { Text("Entrer") }
    }
}

@Composable
private fun Concert(next: () -> Unit) {
    val haptic = LocalHapticFeedback.current
    val sound = rememberSound()
    var taps by remember { mutableIntStateOf(0) }
    val lights = remember { List(TAPS_TO_FILL * LIGHTS_PER_TAP) { Offset(Random.nextFloat(), Random.nextFloat() * .7f) } }
    val color = MaterialTheme.colorScheme.primary
    LaunchedEffect(taps) { if (taps >= TAPS_TO_FILL) { delay(1600); next() } }
    Canvas(Modifier.fillMaxSize().pointerInput(Unit) {
        detectTapGestures { taps++; sound(ToneGenerator.TONE_PROP_ACK); haptic.performHapticFeedback(HapticFeedbackType.LongPress) }
    }) {
        lights.take(taps * LIGHTS_PER_TAP).forEach {
            val center = Offset(it.x * size.width, it.y * size.height)
            drawCircle(color.copy(alpha = .25f), 18f, center)
            drawCircle(color, 6f, center)
        }
    }
    val full = taps >= TAPS_TO_FILL
    SceneColumn(if (full) "Le stade est à toi" else "Le concert", "Tape en rythme pour allumer la salle.") {}
}
