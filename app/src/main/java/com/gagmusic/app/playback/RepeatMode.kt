package com.gagmusic.app.playback

/**
 * Repeat modes for GagMusic, in the order the transport button cycles through them.
 *
 * Media3 only knows three modes (`REPEAT_MODE_OFF/ONE/ALL`) and a separate shuffle flag.
 * GagMusic needs four visible states plus "repeat the current track N times", so the
 * cycle lives here as a pure value type that can be tested without a player.
 *
 * Reference: Namida's `PlayerRepeatMode` (`none / one / all / allShuffle / forNtimes`),
 * re-implemented for Media3 rather than copied.
 */
enum class RepeatMode(val label: String) {
    OFF("Répétition désactivée"),
    ALL("Répéter la file"),
    SHUFFLE("Aléatoire"),
    ONE("Répéter le titre"),
    TIMES("Répéter N fois"),
    ;

    /** Next state when the transport button is tapped. */
    fun next(): RepeatMode = entries[(ordinal + 1) % entries.size]

    /** True when GagMusic's shuffle flag must be on for this mode. */
    val shuffles: Boolean get() = this == SHUFFLE
}

/** Number of plays allowed in [RepeatMode.TIMES]; persisted with the setting. */
val repeatTimesChoices: List<Int> = listOf(2, 3, 5, 10)

fun repeatTimesLabel(times: Int): String = "Répéter ${times} fois"

/**
 * How many complete plays of the current track have happened in [RepeatMode.TIMES].
 * Kept separate from the player so the countdown is a pure function of position
 * transitions and can be unit-tested.
 */
class RepeatTimesCounter(private val times: Int) {
    private var played = 0

    val remaining: Int get() = (times - played).coerceAtLeast(0)
    val finished: Boolean get() = remaining == 0

    /** How many replays have been granted so far: `3 of 7 plays` is shown as `3/7`. */
    val replays: Int get() = played
    /** Total plays in the budget, replays included. */
    val plays: Int get() = times
    /** The play currently audible, 1-based. The whole budget already spent keeps the last one. */
    val currentPlay: Int get() = (played + 1).coerceAtMost(times)

    /**
     * Called when a track reaches its end while the service is in [RepeatMode.TIMES].
     * Returns true when the track must start again, false when playback should move on.
     */
    fun onTrackEnded(): Boolean {
        if (finished) return false
        played++
        return !finished
    }

    fun reset() { played = 0 }
}
