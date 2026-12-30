package com.gagmusic.app.ambient

import androidx.compose.runtime.LaunchedEffect
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import java.time.LocalTime
import kotlinx.coroutines.delay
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

    /**
     * The power button closes the screen for good. A screen left behind would be reused by the
     * next opening, and a reused activity does not light the panel again.
     */
    private val screenOff = object : android.content.BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            sendBroadcast(Intent(ACTION_VISIBILITY).setPackage(packageName)
                .putExtra(EXTRA_VISIBLE, false).putExtra(EXTRA_SCREEN_OFF, true))
            finishAndRemoveTask()
        }
    }

    override fun onDestroy() {
        runCatching { unregisterReceiver(screenOff) }
        super.onDestroy()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val app = application as GagApplication

        // Over the lock screen, and lit while the user is looking at it.
        //
        // Recent Android versions expect the activity methods; the flags remain for API 26.
        if (Build.VERSION.SDK_INT >= 27) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        }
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
        WindowCompat.getInsetsController(window, window.decorView).apply {
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            hide(WindowInsetsCompat.Type.systemBars())
        }

        androidx.core.content.ContextCompat.registerReceiver(
            this, screenOff, android.content.IntentFilter(Intent.ACTION_SCREEN_OFF),
            androidx.core.content.ContextCompat.RECEIVER_NOT_EXPORTED,
        )

        setContent {
            val now by AmbientSession.now.collectAsStateWithLifecycle()
            val themes by app.themes.state.collectAsStateWithLifecycle()
            LaunchedEffect(Unit) {
                while (true) {
                    applyBrightness()
                    delay(BRIGHTNESS_REFRESH_MS)
                }
            }
            GagTheme(themes.universe, effects = themes.effects) {
                AmbientScreen(now = now, effects = themes.effects, onClose = { finishAndRemoveTask() })
            }
        }
    }

    private fun applyBrightness() {
        window.attributes = window.attributes.apply { screenBrightness = ambientBrightness(LocalTime.now().hour) }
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
        applyBrightness()
    }

    companion object {
        private const val BRIGHTNESS_REFRESH_MS = 60_000L

        /** Tells the playback service whether the night screen is on, without a binder. */
        const val ACTION_VISIBILITY = "com.gagmusic.app.ambient.VISIBILITY"
        const val EXTRA_VISIBLE = "visible"
        /** Set when the screen was switched off on top of the night screen. */
        const val EXTRA_SCREEN_OFF = "screen_off"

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
