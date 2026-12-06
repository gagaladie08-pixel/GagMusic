package com.gagmusic.app.playback

import androidx.media3.common.Player

/** Everything Media3 must be told to reflect one GagMusic [RepeatMode]. */
data class RepeatPlayerState(val mediaRepeatMode: Int, val shuffle: Boolean)

/**
 * Pure translation between GagMusic's five repeat states and Media3's flags.
 *
 * Kept out of the ViewModel so the mapping (and the "repeat the current track twice per
 * tap in TIMES mode" trick) can be tested without a player instance.
 */
object RepeatCycle {
    fun toPlayer(mode: RepeatMode): RepeatPlayerState = when (mode) {
        RepeatMode.OFF -> RepeatPlayerState(Player.REPEAT_MODE_OFF, false)
        RepeatMode.ALL -> RepeatPlayerState(Player.REPEAT_MODE_ALL, false)
        RepeatMode.SHUFFLE -> RepeatPlayerState(Player.REPEAT_MODE_ALL, true)
        RepeatMode.ONE -> RepeatPlayerState(Player.REPEAT_MODE_ONE, false)
        // Media3 has no "repeat N times". The service counts the plays and keeps the
        // player on the current item for one full play; the mode itself repeats nothing.
        RepeatMode.TIMES -> RepeatPlayerState(Player.REPEAT_MODE_OFF, false)
    }

    /** True when a track that just ended must start again instead of moving on. */
    fun shouldReplay(mode: RepeatMode): Boolean = mode == RepeatMode.TIMES || mode == RepeatMode.ONE

    fun isActive(mode: RepeatMode): Boolean = mode != RepeatMode.OFF
}
