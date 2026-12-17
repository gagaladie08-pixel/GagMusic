package com.gagmusic.app.ambient

/**
 * The rule that decides whether the night screen may open by itself.
 *
 * Android's own documentation is the source of this shape: a full-screen-intent notification
 * launches over the lock screen — and even from a screen that is off — but only when the user
 * has granted "full screen intents" to the app. Everything else about the feature is a
 * consequence of that single permission, so it is checked here, once, and never guessed.
 *
 * Pure on purpose: the whole feature turns on whether this answers true at the right moment,
 * and that must be testable without a phone, a screen or a notification.
 */
data class AmbientAutoState(
    /** The user's own switch. Nothing opens without it. */
    val enabled: Boolean,
    /** [android.app.NotificationManager.canUseFullScreenIntent] on Android 14 and above. */
    val canUseFullScreenIntent: Boolean,
    /** A track is actually playing: a screen lighting up for silence would be a bug. */
    val playing: Boolean,
    /** The current track has timed lyrics. Untimed text is not what was asked for. */
    val timedLyrics: Boolean,
    /** The screen is already on: opening it twice would steal a second gesture. */
    val alreadyOpen: Boolean,
)

/**
 * True only when every condition holds.
 *
 * A missing permission never opens a screen that would be empty: the system would downgrade
 * the notification to a heads-up banner, the user would see nothing, and the phone would look
 * broken.
 */
fun shouldOpenOnScreenOff(state: AmbientAutoState): Boolean =
    state.enabled && state.canUseFullScreenIntent && state.playing && state.timedLyrics && !state.alreadyOpen
