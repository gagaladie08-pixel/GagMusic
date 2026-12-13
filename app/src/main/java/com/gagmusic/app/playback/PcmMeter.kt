package com.gagmusic.app.playback

/** Format of the sound that leaves the player: 16-bit PCM, interleaved. */
data class TapFormat(val sampleRate: Int, val channelCount: Int)

/** What the "Son capté" card shows. */
data class TapStats(
    val format: TapFormat? = null,
    /** False when the current track is in a format that cannot be tapped yet (high-resolution PCM). */
    val supported: Boolean = true,
    val bytesPerSecond: Int = 0,
    /** Loudest sample since the previous reading, from 0 (silence) to 1 (full scale). */
    val peak: Float = 0f,
    val totalBytes: Long = 0,
)

/** Receives the host's sound. It must consume the bytes before returning: the buffer is reused. */
interface PcmListener {
    fun onPcm(pcm: ByteArray, size: Int)

    /** The format changed (a new track, another sample rate), or became unsupported (null). */
    fun onFormat(format: TapFormat?) {}
}

/**
 * Counts and measures the sound going by. It carries no Android type so it can be tested on the JVM.
 * [feed] is called from the player thread, [poll] from the screen.
 */
class PcmMeter {
    private var total = 0L
    private var lastTotal = 0L
    private var lastPollMs = -1L
    private var peak = 0

    @Synchronized fun feed(pcm: ByteArray, size: Int) {
        total += size
        var i = 0
        while (i + 1 < size) {
            // Little-endian signed 16-bit sample; the high byte keeps the sign.
            val sample = (pcm[i + 1].toInt() shl 8) or (pcm[i].toInt() and 0xFF)
            val magnitude = if (sample < 0) -sample else sample
            if (magnitude > peak) peak = magnitude
            i += 2
        }
    }

    data class Reading(val bytesPerSecond: Int, val peak: Float, val totalBytes: Long)

    /** Rate and loudest sample since the previous poll. The first poll only sets the starting point. */
    @Synchronized fun poll(nowMs: Long): Reading {
        val elapsed = if (lastPollMs < 0) 0L else nowMs - lastPollMs
        val rate = if (elapsed > 0) ((total - lastTotal) * 1000L / elapsed).toInt() else 0
        val reading = Reading(rate, (peak / 32768f).coerceIn(0f, 1f), total)
        lastPollMs = nowMs
        lastTotal = total
        peak = 0
        return reading
    }
}
