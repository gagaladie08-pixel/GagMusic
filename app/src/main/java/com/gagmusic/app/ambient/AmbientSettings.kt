package com.gagmusic.app.ambient

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

/** The two renderings the user asked for, both kept, chosen in the settings. */
enum class AmbientLayout(val label: String, val description: String) {
    LINE("Ligne", "La phrase chantée au centre, la suivante en dessous. La lecture avance d’un vers à l’autre."),
    COLUMN("Colonne", "Les vers montent lentement, le vers chanté au milieu. Plus contemplatif, un peu plus gourmand."),
}

/** Text scale: the Camon 40 screen is tall, but a bedside phone is read from further away. */
enum class AmbientSize(val label: String, val scale: Float) {
    SOBRE("Sobre", .82f),
    STANDARD("Standard", 1f),
    AMPLE("Ample", 1.18f),
}

/**
 * Everything the night screen remembers between two uses.
 *
 * Stored in its own file: these are viewing preferences, not listening preferences, and a user
 * who clears one should not lose the other.
 */
data class AmbientPreferences(
    val layout: AmbientLayout = AmbientLayout.LINE,
    val size: AmbientSize = AmbientSize.STANDARD,
    val translation: Boolean = true,
    val artwork: Boolean = true,
    val clock: Boolean = true,
    val antiBurnIn: Boolean = true,
    /**
     * Open by itself when the screen turns off while a synchronised song is playing.
     *
     * Off by default on purpose: this is the only thing in the app that lights a panel without
     * being asked at that moment, and a setting that surprises is worse than one that is missed.
     */
    val autoOpen: Boolean = false,
)

/**
 * The screen Android uses to grant "full screen intents" to one application.
 *
 * Kept outside the settings page so the exact action and its fallback are stated once, and so a
 * future test can check it without building a Compose tree.
 */
fun fullScreenIntentSettings(context: Context): android.content.Intent? =
    if (android.os.Build.VERSION.SDK_INT < 34) null
    else android.content.Intent(android.provider.Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT).apply {
        data = android.net.Uri.fromParts("package", context.packageName, null)
    }

/**
 * Opens that screen, and falls back to the app's notification settings when a manufacturer
 * hides the special access page. Returns false when nothing could be opened, so the caller can
 * say so instead of leaving the user on a button that does nothing.
 */
fun openFullScreenIntentSettings(context: Context): Boolean {
    val direct = fullScreenIntentSettings(context)
    val fallback = android.content.Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
        putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, context.packageName)
    }
    return runCatching {
        direct?.let { context.startActivity(it.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)) } != null
    }.getOrElse {
        runCatching { context.startActivity(fallback.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess
    }
}

class AmbientSettings(context: Context) {
    private val store = context.getSharedPreferences("gagmusic_ambient", Context.MODE_PRIVATE)
    private val _state = MutableStateFlow(read())
    val state = _state.asStateFlow()

    private fun read() = AmbientPreferences(
        layout = runCatching { AmbientLayout.valueOf(store.getString("layout", AmbientLayout.LINE.name)!!) }.getOrDefault(AmbientLayout.LINE),
        size = runCatching { AmbientSize.valueOf(store.getString("size", AmbientSize.STANDARD.name)!!) }.getOrDefault(AmbientSize.STANDARD),
        translation = store.getBoolean("translation", true),
        artwork = store.getBoolean("artwork", true),
        clock = store.getBoolean("clock", true),
        antiBurnIn = store.getBoolean("anti_burn_in", true),
        autoOpen = store.getBoolean("auto_open", false),
    )

    private fun write(value: AmbientPreferences) {
        store.edit()
            .putString("layout", value.layout.name)
            .putString("size", value.size.name)
            .putBoolean("translation", value.translation)
            .putBoolean("artwork", value.artwork)
            .putBoolean("clock", value.clock)
            .putBoolean("anti_burn_in", value.antiBurnIn)
            .putBoolean("auto_open", value.autoOpen)
            .apply()
        _state.value = value
    }

    fun layout(value: AmbientLayout) = write(_state.value.copy(layout = value))
    fun size(value: AmbientSize) = write(_state.value.copy(size = value))
    fun translation(enabled: Boolean) = write(_state.value.copy(translation = enabled))
    fun artwork(enabled: Boolean) = write(_state.value.copy(artwork = enabled))
    fun clock(enabled: Boolean) = write(_state.value.copy(clock = enabled))
    fun antiBurnIn(enabled: Boolean) = write(_state.value.copy(antiBurnIn = enabled))
    fun autoOpen(enabled: Boolean) = write(_state.value.copy(autoOpen = enabled))
}
