package com.gagmusic.app.ambient

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Everything the night screen remembers between two uses.
 *
 * Stored in its own file: these are viewing preferences, not listening preferences, and a user
 * who clears one should not lose the other.
 */
data class AmbientPreferences(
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
        autoOpen = store.getBoolean("auto_open", false),
    )

    private fun write(value: AmbientPreferences) {
        store.edit()
            .putBoolean("auto_open", value.autoOpen)
            .apply()
        _state.value = value
    }

    fun autoOpen(enabled: Boolean) = write(_state.value.copy(autoOpen = enabled))
}
