package com.gagmusic.app.ui.screens

import kotlinx.coroutines.delay
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.graphics.toColorInt
import com.gagmusic.app.ui.components.*
import com.gagmusic.app.ui.theme.*

private const val UNDO_DELAY_MS = 5_000L

@Composable
fun AppearanceScreen(settings: ThemeSettings, preferences: ThemePreferences, onBack: () -> Unit, onCustom: () -> Unit) {
    val active = settings.universe
    val others = themeCatalog.filter { it.id != active.id }.chunked(2)
    var previous by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(previous, settings.selected) {
        if (previous != null) {
            delay(UNDO_DELAY_MS)
            previous = null
        }
    }
    fun choose(id: String) {
        if (id == settings.selected) return
        previous = settings.selected
        preferences.select(id)
    }
    Box(Modifier.fillMaxSize()) {
    LazyColumn(Modifier.fillMaxSize().testTag("theme_list"), contentPadding = PaddingValues(bottom = 96.dp)) {
        item { SettingsHeader("Votre univers", "", onBack) }
        item(key = "active") { ActiveUniverse(active) }
        item { OutlinedButton(onCustom, Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp).heightIn(min = 54.dp).testTag("custom_theme")) { Icon(Icons.Outlined.Tune, null); Spacer(Modifier.width(8.dp)); Text("Créer mon univers personnalisé") } }
        items(others, key = { row -> row.first().id }) { row ->
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                row.forEach { spec -> UniverseTile(spec, Modifier.weight(1f)) { choose(spec.id) } }
                if (row.size == 1) Spacer(Modifier.weight(1f))
            }
        }
        settings.custom?.let { custom -> item(key = "custom") { CustomUniverse(custom, { choose(custom.id) }, onCustom) } }
        item { MotionSetting(settings.effects, preferences::effects) }
    }
        previous?.let { id ->
            Snackbar(
                modifier = Modifier.align(Alignment.BottomCenter).padding(16.dp),
                action = { TextButton({ preferences.select(id); previous = null }, Modifier.testTag("theme_undo")) { Text("Annuler") } },
            ) { Text("Thème changé") }
        }
    }
}

@Composable
private fun ActiveUniverse(spec: ThemeSpec) {
    GagTheme(spec, effects = false) {
        GagCard(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp).testTag("theme_active"), selected = true) {
            Column(Modifier.padding(20.dp)) {
                Text("Thème actif", style = MaterialTheme.typography.labelLarge)
                Text(spec.name, style = MaterialTheme.typography.headlineMedium)
                PaletteDots(spec, 24.dp)
                MiniPlayer(spec, 52.dp)
            }
        }
    }
}

@Composable
private fun UniverseTile(spec: ThemeSpec, modifier: Modifier, onSelect: () -> Unit) {
    GagTheme(spec, effects = false) {
        GagCard(modifier.clickable(onClick = onSelect).testTag("theme_${spec.id}")) {
            Column(Modifier.padding(12.dp)) {
                Text(spec.name, style = MaterialTheme.typography.titleSmall, minLines = 2, maxLines = 2)
                PaletteDots(spec, 14.dp)
                MiniPlayer(spec, 30.dp)
            }
        }
    }
}

@Composable
private fun PaletteDots(spec: ThemeSpec, size: Dp) {
    Row(Modifier.padding(vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        spec.palette.take(3).plus(spec.palette.last()).forEach { color -> Box(Modifier.size(size).clip(CircleShape).background(Color(color.toColorInt()))) }
    }
}

/** A tiny, inert picture of the player in the colours and fonts of a theme. */
@Composable
private fun MiniPlayer(spec: ThemeSpec, cover: Dp) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(cover).clip(MaterialTheme.shapes.small).background(Brush.linearGradient(spec.palette.take(2).map { Color(it.toColorInt()) })))
        Spacer(Modifier.width(8.dp))
        CurvePreview(spec, Modifier.weight(1f).height(cover))
        Icon(Icons.Outlined.PlayArrow, null, Modifier.size(20.dp), tint = spec.accent)
    }
}

@Composable
private fun CustomUniverse(spec: ThemeSpec, onSelect: () -> Unit, onEdit: () -> Unit) {
    GagTheme(spec) {
        GagCard(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp).clickable(onClick = onSelect).testTag("theme_custom")) {
            Column(Modifier.padding(20.dp)) {
                Text("Mon univers", style = MaterialTheme.typography.titleLarge)
                PaletteDots(spec, 18.dp)
                MiniPlayer(spec, 40.dp)
                TextButton(onEdit) { Text("Modifier mes six catégories") }
            }
        }
    }
}

@Composable
private fun MotionSetting(enabled: Boolean, onChange: (Boolean) -> Unit) {
    GagCard(Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Décors en mouvement", style = MaterialTheme.typography.titleMedium)
                Text("Désactivez pour un rendu plus sobre.", style = MaterialTheme.typography.bodySmall)
            }
            Switch(enabled, onChange)
        }
    }
}

@Composable
fun CustomThemeScreen(settings: ThemeSettings, preferences: ThemePreferences, onBack: () -> Unit) {
    var draft by remember { mutableStateOf(settings.custom ?: settings.universe.copy(id = "custom", name = "Mon univers")) }
    var hex by remember { mutableStateOf(draft.palette.map { it.removePrefix("#") }) }
    val roles = listOf("Principale", "Secondaire", "Halo", "Fond", "Surface", "Texte", "Texte secondaire", "Accent")
    val allValid = hex.all { Regex("[A-Fa-f0-9]{6}").matches(it) }
    LazyColumn(Modifier.fillMaxSize().testTag("custom_editor"), contentPadding = PaddingValues(bottom = 24.dp)) {
        item { PageTitle("Mon univers", "Six catégories, une identité à vous") { IconButton(onBack) { Icon(Icons.Outlined.ArrowBack, "Retour") } } }
        item {
            GagTheme(draft, effects = false) {
                GagCard(Modifier.padding(horizontal = 20.dp)) {
                    Column(Modifier.padding(20.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) { GagIcon(Icons.Outlined.Headphones, tint = draft.accent); Spacer(Modifier.width(12.dp)); Text("GagMusic", style = MaterialTheme.typography.headlineSmall) }
                        Text("L’habillage change. Votre musique reste.", Modifier.padding(top = 10.dp), style = MaterialTheme.typography.bodyMedium)
                        CurvePreview(draft, Modifier.fillMaxWidth().height(64.dp))
                        Text("Aperçu décoratif · aucune donnée d’écoute", style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
        }
        item { SectionHeader("01 / Couleurs", "Huit rôles, codes hexadécimaux exacts") }
        items(4) { row ->
            Row(Modifier.padding(horizontal = 20.dp, vertical = 5.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                for (column in 0..1) {
                    val index = row * 2 + column
                    OutlinedTextField(hex[index], { input ->
                        val value = input.removePrefix("#").uppercase().filter { it in "0123456789ABCDEF" }.take(6)
                        hex = hex.toMutableList().apply { this[index] = value }
                        if (value.length == 6) draft = draft.copy(palette = draft.palette.toMutableList().apply { this[index] = "#$value" })
                    }, modifier = Modifier.weight(1f), label = { Text(roles[index], style = MaterialTheme.typography.labelSmall) }, prefix = { Text("#") }, singleLine = true, isError = hex[index].length != 6)
                }
            }
        }
        item { SectionHeader("02 / Polices", "25 familles incluses, aucun téléchargement") }
        item { ChoiceMenu("Titres", draft.titleFont, fontLabels) { draft = draft.copy(titleFont = it) } }
        item { ChoiceMenu("Texte", draft.bodyFont, fontLabels) { draft = draft.copy(bodyFont = it) } }
        item { SectionHeader("03 / Icônes", "Le dessin change, pas la fonction") }
        item { ChoiceMenu("Style", draft.icons.name, IconStyle.entries.associate { it.name to it.name.lowercase().replaceFirstChar(Char::uppercase) }) { draft = draft.copy(icons = IconStyle.valueOf(it)) } }
        item { SectionHeader("04 / Formes", "Les portraits restent ronds, les pochettes carrées") }
        item {
            Column(Modifier.padding(horizontal = 20.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) { Text("Angles coupés", Modifier.weight(1f)); Switch(draft.radius == null, { draft = draft.copy(radius = if (it) null else 6) }) }
                if (draft.radius != null) {
                    Text("Arrondi des cartes : ${draft.radius} dp")
                    Slider(draft.radius!!.toFloat(), { draft = draft.copy(radius = it.toInt()) }, valueRange = 0f..32f, steps = 31)
                } else Text("Coupe relative d’aperçu : 12 % · premier réglage technique", style = MaterialTheme.typography.bodySmall)
            }
        }
        item { SectionHeader("05 / Animations", "Décor et transition") }
        item { ChoiceMenu("Ambiance", draft.effect, themeCatalog.associate { it.effect to it.name } + ("none" to "Sans décor animé")) { draft = draft.copy(effect = it) } }
        item {
            Column(Modifier.padding(horizontal = 20.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) { Text("Durée de transition fixe", Modifier.weight(1f)); Switch(draft.transitionMs != null, { draft = draft.copy(transitionMs = if (it) 280 else null) }) }
                if (draft.transitionMs != null) {
                    Text("Transition : ${draft.transitionMs} ms")
                    Slider(draft.transitionMs!!.toFloat(), { draft = draft.copy(transitionMs = it.toInt()) }, valueRange = 100f..700f)
                } else Text("Transition à ressort, sans durée fixe.", style = MaterialTheme.typography.bodySmall)
            }
        }
        item { SectionHeader("06 / Styles de courbes", "Trait, remplissage et halo, jamais les valeurs") }
        item { ChoiceMenu("Style", draft.curveStyle, themeCatalog.associate { it.id to it.name }) { draft = draft.copy(curveStyle = it) } }
        item {
            Column(Modifier.padding(horizontal = 20.dp)) {
                Text("Épaisseur : %.1f dp".format(draft.curveWidth)); Slider(draft.curveWidth, { draft = draft.copy(curveWidth = it) }, valueRange = 1f..6f)
                Text("Halo : ${draft.curveHalo.toInt()} dp"); Slider(draft.curveHalo, { draft = draft.copy(curveHalo = it) }, valueRange = 0f..20f)
            }
        }
        item { Notice("Le profil personnalisé est sauvegardé dans GagMusic sans modifier les 15 préréglages. Pas d’import de police, script ou pack externe dans cette version.") }
        item { Button({ preferences.saveCustom(draft); onBack() }, Modifier.fillMaxWidth().padding(20.dp).heightIn(min = 52.dp), enabled = allValid) { Text("Enregistrer et appliquer") } }
    }
}

@Composable
private fun ChoiceMenu(label: String, selected: String, options: Map<String, String>, onSelect: (String) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    Box(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 5.dp)) {
        OutlinedButton({ expanded = true }, Modifier.fillMaxWidth()) {
            Text("$label : ${options[selected] ?: selected}", Modifier.weight(1f)); Icon(Icons.Outlined.ExpandMore, null)
        }
        DropdownMenu(expanded, { expanded = false }, Modifier.heightIn(max = 320.dp)) {
            options.forEach { (key, name) -> DropdownMenuItem({ Text(name) }, { onSelect(key); expanded = false }) }
        }
    }
}
