package com.gagmusic.app.ambient

import android.content.Context
import android.content.Intent
import android.graphics.drawable.ColorDrawable
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.getValue
import androidx.core.view.WindowCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.gagmusic.app.GagApplication
import com.gagmusic.app.ui.theme.GagTheme
import com.gagmusic.app.ui.theme.ThemeSpec

/**
 * The always-on screen: lyrics over the lock screen, with the panel kept awake.
 *
 * Nothing here starts playback and nothing here owns it. The screen reads [AmbientSession],
 * which the media service keeps current, so the words are always those of the sound that is
 * actually playing.
 *
 * Android does not let an application wake itself when the screen turns off, so this screen is
 * always opened by a deliberate gesture: the quick-settings tile, or the button added to the
 * media notification. Once open, it survives locking and unlocking until the user ends it.
 */
class AmbientActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val app = application as GagApplication

        // Over the lock screen, and lit while the user is looking at it.
        //
        // These are window flags rather than setShowWhenLocked/setTurnScreenOn because the
        // activity methods only exist from API 27 and this application installs down to 26.
        // The flags mean exactly the same thing and have done so since the beginning.
        window.addFlags(
            WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
                WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON or
                WindowManager.LayoutParams.FLAG_DISMISS_KEYGUARD or
                WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON,
        )
        // No screenshot in the recent-apps list: the screen holds personal text.
        window.setFlags(WindowManager.LayoutParams.FLAG_SECURE, WindowManager.LayoutParams.FLAG_SECURE)
        window.setBackgroundDrawable(ColorDrawable(android.graphics.Color.BLACK))
        WindowCompat.setDecorFitsSystemWindows(window, false)
        if (Build.VERSION.SDK_INT >= 28) {
            window.attributes = window.attributes.apply { screenBrightness = MIN_BRIGHTNESS }
        }

        setContent {
            val settings by app.ambientSettings.state.collectAsStateWithLifecycle()
            val now by AmbientSession.now.collectAsStateWithLifecycle()
            val universe by app.themes.state.collectAsStateWithLifecycle()
            // The night palette is built from the chosen universe, then pulled almost to black:
            // the screen must look like the app, not like a separate product.
            val spec = universe.universe.night()
            GagTheme(spec, effects = false) {
                AmbientScreen(
                    now = now,
                    preferences = settings,
                    accent = spec.accent,
                    onClose = { finishAndRemoveTask() },
                )
            }
        }
    }

    override fun onStart() {
        super.onStart()
        // The service must know the screen is already there, or it would reopen it and steal
        // the gesture the user just made.
        sendBroadcast(android.content.Intent(ACTION_VISIBILITY).setPackage(packageName).putExtra(EXTRA_VISIBLE, true))
    }

    override fun onStop() {
        sendBroadcast(android.content.Intent(ACTION_VISIBILITY).setPackage(packageName).putExtra(EXTRA_VISIBLE, false))
        super.onStop()
    }

    override fun onResume() {
        super.onResume()
        // A night screen has no business throwing light at a face at 2 a.m.
        if (Build.VERSION.SDK_INT >= 28) window.attributes = window.attributes.apply { screenBrightness = MIN_BRIGHTNESS }
    }

    companion object {
        private const val MIN_BRIGHTNESS = 0.02f

        /** Tells the playback service whether the night screen is on, without a binder. */
        const val ACTION_VISIBILITY = "com.gagmusic.app.ambient.VISIBILITY"
        const val EXTRA_VISIBLE = "visible"

        fun intent(context: Context): Intent = Intent(context, AmbientActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

        /**
         * The same screen, as a PendingIntent, so a background caller can start it under the
         * permission its own notification gives. Request code 1 keeps it distinct from the
         * player's own PendingIntent.
         */
        fun pendingIntent(context: Context): android.app.PendingIntent = android.app.PendingIntent.getActivity(
            context, 1, intent(context),
            android.app.PendingIntent.FLAG_UPDATE_CURRENT or android.app.PendingIntent.FLAG_IMMUTABLE,
        )

        /**
         * Opens the screen, or wraps the internal exception Android throws when a background
         * activity start is refused, so the caller can tell the user the truth instead of
         * crashing.
         */
        fun open(context: Context): Boolean = runCatching {
            context.startActivity(intent(context))
            true
        }.getOrDefault(false)
    }
}

/**
 * The same identity as the app, at night: near-black, one accent, no ornaments.
 *
 * Built rather than stored so a change of universe is followed without a second palette to
 * maintain, and so no theme can ever paint this screen in bright white.
 */
internal fun ThemeSpec.night(): ThemeSpec {
    val nightBackground = "#000000"
    val nightSurface = "#070708"
    // Text is off-white, not white: on an OLED panel a pure #FFFFFF line at full size is what
    // leaves a ghost behind after an hour. #E8E8E8 is still comfortable in the dark.
    return copy(
        id = "ambient",
        name = name,
        // Palette order is P/S/G/F/Surf/T/T2/A: only the background, the surface and the two
        // text tones are replaced, so the night screen keeps the identity of the chosen universe.
        palette = palette.mapIndexed { index, value ->
            when (index) {
                3 -> nightBackground
                4 -> nightSurface
                5 -> "#E8E8E8"
                6 -> "#8A8A8A"
                else -> value
            }
        },
        radius = 0,
        effect = "none",
        transitionMs = null,
    )
}
