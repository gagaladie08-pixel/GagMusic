package com.gagmusic.app.ui.theme

import android.content.Context
import androidx.compose.foundation.shape.CutCornerShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import com.novastats.app.ui.theme.LocalNovaFonts
import com.novastats.app.ui.theme.LocalNovaTheme
import com.novastats.app.ui.theme.NovaFontSet
import com.novastats.app.ui.theme.novaColorScheme
import com.novastats.app.ui.theme.novaShapes
import com.novastats.app.ui.theme.novaTypography
import org.json.JSONObject

val LocalUniverse = staticCompositionLocalOf { themeCatalog.first() }
val LocalEffects = staticCompositionLocalOf { true }

data class ThemeSettings(val selected: String = "cyber", val custom: ThemeSpec? = null, val effects: Boolean = true) {
    val universe: ThemeSpec get() = if (selected == "custom" && custom != null) custom else themeCatalog.firstOrNull { it.id == selected } ?: themeCatalog.first()
}

class ThemePreferences(context: Context) {
    private val preferences = context.getSharedPreferences("gagmusic_appearance", Context.MODE_PRIVATE)
    private val _state = MutableStateFlow(read())
    val state = _state.asStateFlow()
    private fun read(): ThemeSettings {
        val custom = runCatching {
            val json = JSONObject(preferences.getString("custom", "")!!)
            val colors = json.getJSONArray("palette").let { a -> List(8) { a.getString(it).also { color -> require(Regex("#[0-9a-fA-F]{6}").matches(color)) } } }
            themeCatalog.first().copy(
                id = "custom", name = "Mon univers", palette = colors,
                titleFont = json.getString("titleFont").also { require(it in fontResources) },
                bodyFont = json.getString("bodyFont").also { require(it in fontResources) },
                radius = json.optInt("radius", 6).coerceIn(0, 32).takeUnless { json.optBoolean("cut", false) },
                icons = IconStyle.valueOf(json.getString("icons")), effect = json.getString("effect"),
                transitionMs = if (json.isNull("duration")) null else json.optInt("duration", 280).coerceIn(100, 700),
                curveStyle = json.optString("curveStyle", "cyber"), curveWidth = json.optDouble("curveWidth", 2.0).toFloat().coerceIn(1f, 6f),
                curveHalo = json.optDouble("curveHalo", 8.0).toFloat().coerceIn(0f, 20f),
            )
        }.getOrNull()
        return ThemeSettings(preferences.getString("selected", "cyber") ?: "cyber", custom, preferences.getBoolean("effects", true))
    }
    fun select(id: String) { preferences.edit().putString("selected", id).apply(); _state.value = _state.value.copy(selected = id) }
    fun effects(enabled: Boolean) { preferences.edit().putBoolean("effects", enabled).apply(); _state.value = _state.value.copy(effects = enabled) }
    fun saveCustom(spec: ThemeSpec) {
        val value = spec.copy(id = "custom", name = "Mon univers")
        val json = JSONObject().apply {
            put("palette", JSONArray(value.palette)); put("titleFont", value.titleFont); put("bodyFont", value.bodyFont)
            put("radius", value.radius ?: 0); put("cut", value.radius == null); put("icons", value.icons.name)
            put("effect", value.effect); put("duration", value.transitionMs ?: JSONObject.NULL)
            put("curveStyle", value.curveStyle); put("curveWidth", value.curveWidth); put("curveHalo", value.curveHalo)
        }
        preferences.edit().putString("custom", json.toString()).putString("selected", "custom").apply()
        _state.value = _state.value.copy(selected = "custom", custom = value)
    }
}

fun universeShape(spec: ThemeSpec): androidx.compose.foundation.shape.CornerBasedShape = spec.radius?.let { RoundedCornerShape(it.dp) } ?: CutCornerShape(percent = 12)
fun onColor(color: Color): Color = if (color.luminance() > 0.179f) Color.Black else Color.White

@Composable
fun GagTheme(spec: ThemeSpec, effects: Boolean = true, content: @Composable () -> Unit) {
    val title = FontFamily(Font(fontResources.getValue(spec.titleFont)))
    val body = FontFamily(Font(fontResources.getValue(spec.bodyFont)))
    // The same universe, described the way Nova describes it, so any screen can use Nova's effects and components.
    val nova = androidx.compose.runtime.remember(spec) { ThemeLink.novaTheme(spec) }
    // Colours, type and shapes come from the very functions the Stats tab uses. GagMusic's screens highlight with
    // "accent" where Nova highlights with its primary colour, so here the accent is the primary.
    val shown = androidx.compose.runtime.remember(spec) { spec.copy(palette = spec.palette.toMutableList().also { it[7] = it[0] }) }
    val fonts = NovaFontSet(title, body)
    CompositionLocalProvider(
        LocalUniverse provides shown, LocalEffects provides effects, androidx.compose.material3.LocalContentColor provides spec.text,
        LocalNovaTheme provides nova, LocalNovaFonts provides fonts,
    ) {
        // Menus, sheets and tonal buttons take the theme surface instead of Material's default violet-grey.
        val scheme = novaColorScheme(nova).copy(
            primaryContainer = nova.surface, onPrimaryContainer = nova.text, secondaryContainer = nova.surface, onSecondaryContainer = nova.text,
            surfaceContainer = nova.surface, surfaceContainerLow = nova.surface, surfaceContainerHigh = nova.surface, surfaceContainerHighest = nova.surface,
        )
        MaterialTheme(colorScheme = scheme, typography = novaTypography(fonts, nova), shapes = novaShapes(nova), content = content)
    }
}
