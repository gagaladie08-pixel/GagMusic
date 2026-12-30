package com.gagmusic.app.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CutCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.gagmusic.app.R
import com.gagmusic.app.playback.PlayerPrefs
import com.gagmusic.app.playback.SoundSettings
import com.gagmusic.app.ui.theme.LocalUniverse

private val Cut = CutCornerShape(topStart = 14.dp, bottomEnd = 14.dp)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EqualizerScreen(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val prefs = remember { PlayerPrefs(context) }
    val universe = LocalUniverse.current
    var sound by remember { mutableStateOf(SoundSettings.decode(prefs.sound)) }
    var effects by remember { mutableStateOf(false) }
    fun set(next: SoundSettings) { sound = next; prefs.sound = next.encode() }
    BackHandler(onBack = onDismiss)
    Surface(Modifier.fillMaxSize(), color = universe.background, contentColor = universe.text) {
        Column(Modifier.fillMaxSize().safeDrawingPadding().testTag("equalizer_screen")) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onDismiss) { Icon(Icons.Outlined.ArrowBack, "Retour") }
                listOf("Égaliseur" to false, "Effets sonores" to true).forEach { (label, value) ->
                    TextButton({ effects = value }, Modifier.weight(1f)) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(label, style = MaterialTheme.typography.titleMedium, color = if (effects == value) universe.text else universe.text.copy(alpha = .45f))
                            Box(Modifier.padding(top = 4.dp).size(48.dp, 3.dp).background(if (effects == value) universe.accent else universe.background))
                        }
                    }
                }
            }
            if (effects) Effects() else Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Row(Modifier.fillMaxWidth().clip(Cut).background(universe.accent.copy(alpha = .1f)).padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Appliquer les paramètres", Modifier.weight(1f))
                    Switch(sound.on, { set(sound.copy(on = it)) })
                }
                SoundSettings.PRESETS.keys.chunked(4).forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        row.forEach { name ->
                            val chosen = sound.preset == name
                            Surface(onClick = { set(sound.choose(name)) }, modifier = Modifier.weight(1f).height(44.dp).semantics { selected = chosen },
                                shape = Cut, color = if (chosen) universe.accent else universe.accent.copy(alpha = .1f),
                                contentColor = if (chosen) universe.background else universe.text) {
                                Box(contentAlignment = Alignment.Center) { Text(name, style = MaterialTheme.typography.labelSmall, maxLines = 1) }
                            }
                        }
                    }
                }
                Row(Modifier.fillMaxWidth().clip(Cut).background(universe.accent.copy(alpha = .07f)).padding(vertical = 10.dp)) {
                    sound.bands.forEachIndexed { i, gain ->
                        val hz = SoundSettings.FREQUENCIES[i]
                        val label = if (hz < 1000) "$hz" else "${hz / 1000}k"
                        Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                            VerticalSlider((gain + SoundSettings.MAX) / (2 * SoundSettings.MAX), "$label Hz") { set(sound.slide(i, it * 2 * SoundSettings.MAX - SoundSettings.MAX)) }
                            Text(label, style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
                Title("Améliorer") { set(sound.copy(bass = 0f, treble = 0f)) }
                Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    Boost("Basses", sound.bass, Modifier.weight(1f)) { set(sound.copy(on = true, bass = it)) }
                    Boost("Aigus", sound.treble, Modifier.weight(1f)) { set(sound.copy(on = true, treble = it)) }
                }
                Title("Réverbération") { set(sound.copy(delay = 0f, size = 0f, wet = 0f, damping = 0f)) }
                Row { Knob("Délai initial", sound.delay, Modifier.weight(1f)) { set(sound.copy(on = true, delay = it)) }
                    Knob("Taille de la salle", sound.size, Modifier.weight(1f)) { set(sound.copy(on = true, size = it)) } }
                Row { Knob("Mouillé", sound.wet, Modifier.weight(1f)) { set(sound.copy(on = true, wet = it)) }
                    Knob("Amortissement", sound.damping, Modifier.weight(1f)) { set(sound.copy(on = true, damping = it)) } }
                Row { Knob("Sec", 0f, Modifier.weight(1f), null); Knob("Largeur", 0f, Modifier.weight(1f), null) }
                Text("La réverbération s’entend quand « Mouillé » est au-dessus de 0.", style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

@Composable
private fun Title(label: String, onReset: () -> Unit) = Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
    Text(label, Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
    TextButton(onReset) { Text("Remise à zéro") }
}

private fun Modifier.level(value: Float, label: String, onChange: (Float) -> Unit) = semantics {
    contentDescription = label
    progressBarRangeInfo = ProgressBarRangeInfo(value, 0f..1f)
    setProgress { onChange(it.coerceIn(0f, 1f)); true }
}

@Composable
private fun VerticalSlider(value: Float, label: String, onChange: (Float) -> Unit) {
    val universe = LocalUniverse.current
    val change by rememberUpdatedState(onChange)
    Canvas(Modifier.fillMaxWidth().height(190.dp).level(value, label, onChange)
        .pointerInput(Unit) { detectTapGestures { change((1f - it.y / size.height).coerceIn(0f, 1f)) } }
        .pointerInput(Unit) { detectDragGestures { event, _ -> event.consume(); change((1f - event.position.y / size.height).coerceIn(0f, 1f)) } }) {
        val x = size.width / 2
        val y = 10.dp.toPx() + (size.height - 20.dp.toPx()) * (1f - value)
        val bottom = size.height - 10.dp.toPx()
        drawLine(universe.text.copy(alpha = .15f), Offset(x, 10.dp.toPx()), Offset(x, bottom), 4.dp.toPx(), StrokeCap.Round)
        drawLine(universe.accent, Offset(x, y), Offset(x, bottom), 4.dp.toPx(), StrokeCap.Round)
        val half = 8.dp.toPx()
        drawRect(universe.text, Offset(x - half, y - half), Size(half * 2, half * 2))
    }
}

@Composable
private fun Boost(label: String, value: Float, modifier: Modifier, onChange: (Float) -> Unit) {
    val universe = LocalUniverse.current
    val change by rememberUpdatedState(onChange)
    Column(modifier) {
        Text(label)
        Canvas(Modifier.fillMaxWidth().height(36.dp).level(value, label, onChange)
            .pointerInput(Unit) { detectTapGestures { change((it.x / size.width).coerceIn(0f, 1f)) } }
            .pointerInput(Unit) { detectDragGestures { event, _ -> event.consume(); change((event.position.x / size.width).coerceIn(0f, 1f)) } }) {
            val step = size.width / 16
            repeat(16) { i -> drawRect(if (i < value * 16 - .01f) universe.accent else universe.text.copy(alpha = .15f), Offset(i * step, 0f), Size(step * .6f, size.height)) }
        }
    }
}

/** Turned by sliding the finger up or down. A null [onChange] shows it greyed, not available yet. */
@Composable
private fun Knob(label: String, value: Float, modifier: Modifier, onChange: ((Float) -> Unit)?) {
    val universe = LocalUniverse.current
    val current by rememberUpdatedState(value)
    val change by rememberUpdatedState(onChange)
    val color = if (onChange != null) universe.accent else universe.text.copy(alpha = .25f)
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        var touch = Modifier.size(104.dp)
        if (onChange != null) touch = touch.level(value, label, onChange).pointerInput(Unit) {
            detectDragGestures { event, drag -> event.consume(); change?.invoke((current - drag.y / 200.dp.toPx()).coerceIn(0f, 1f)) }
        }
        Box(touch, contentAlignment = Alignment.Center) {
            Canvas(Modifier.fillMaxSize().padding(6.dp)) {
                val stroke = Stroke(6.dp.toPx(), cap = StrokeCap.Round)
                drawArc(universe.text.copy(alpha = .15f), 135f, 270f, false, style = stroke)
                drawArc(color, 135f, 270f * value, false, style = stroke)
                drawCircle(universe.text.copy(alpha = .08f), size.minDimension * .36f)
            }
            Text(if (onChange != null) "${(value * 100).toInt()} %" else "Bientôt", color = color)
        }
        Text(label, style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center)
    }
}

/** Listed so they can be seen, greyed until each one really changes the sound. */
private val EffectList = listOf(
    "Effet Spatial" to R.drawable.fx_00, "HIFI" to R.drawable.fx_01, "Studio d’enregistrement" to R.drawable.fx_02,
    "Concert en direct" to R.drawable.fx_03, "Voix HD" to R.drawable.fx_04, "Rock électronique" to R.drawable.fx_05,
    "Caisson de basse" to R.drawable.fx_06, "Basse" to R.drawable.fx_07, "Pop" to R.drawable.fx_08, "Rock" to R.drawable.fx_09,
    "Jazz" to R.drawable.fx_10, "Aigus" to R.drawable.fx_11, "Campagne" to R.drawable.fx_12, "Doux" to R.drawable.fx_13,
    "Blues" to R.drawable.fx_14, "Danse" to R.drawable.fx_15,
)

@Composable
private fun Effects() {
    val universe = LocalUniverse.current
    val grey = universe.text.copy(alpha = .45f)
    Column(Modifier.verticalScroll(rememberScrollState()).padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        EffectList.chunked(3).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { (name, art) ->
                    Column(Modifier.weight(1f).height(156.dp).clip(Cut).background(universe.text.copy(alpha = .06f)).padding(8.dp)
                        .semantics(mergeDescendants = true) { disabled() }, horizontalAlignment = Alignment.CenterHorizontally) {
                        Image(painterResource(art), null, Modifier.size(64.dp), colorFilter = ColorFilter.tint(grey))
                        Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                            Text(name, style = MaterialTheme.typography.labelMedium, color = grey, textAlign = TextAlign.Center, maxLines = 2)
                        }
                        Text("Bientôt", style = MaterialTheme.typography.labelSmall, color = grey)
                    }
                }
                repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}
