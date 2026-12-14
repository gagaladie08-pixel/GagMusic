package com.gagmusic.app.playback

import java.util.ArrayDeque
import kotlin.math.roundToInt

/**
 * Turns the tapped sound into the plain 16-bit PCM the AAC encoder eats.
 *
 * ExoPlayer's chain normally delivers 16-bit already (its own converter runs before the tap), but
 * when it hands over float or high-resolution PCM the tap used to give up and the guests heard
 * nothing. The bytes written to the headphones are never touched: only this copy is converted.
 * Everything here is little-endian, like the buffers the audio pipeline produces.
 */
object PcmConvert {
    /** 32-bit float samples in [-1, 1] become signed 16-bit samples, clamped. */
    fun floatTo16Bit(pcm: ByteArray, size: Int): ByteArray {
        val samples = size / 4
        val out = ByteArray(samples * 2)
        for (i in 0 until samples) {
            val at = i * 4
            val bits = (pcm[at].toInt() and 0xFF) or ((pcm[at + 1].toInt() and 0xFF) shl 8) or
                ((pcm[at + 2].toInt() and 0xFF) shl 16) or (pcm[at + 3].toInt() shl 24)
            val sample = (Float.fromBits(bits).coerceIn(-1f, 1f) * 32767f).roundToInt()
            out[i * 2] = (sample and 0xFF).toByte()
            out[i * 2 + 1] = ((sample shr 8) and 0xFF).toByte()
        }
        return out
    }

    /** Packed 24-bit samples keep their two high bytes: an exact >>8 of the signed value. */
    fun int24To16Bit(pcm: ByteArray, size: Int): ByteArray {
        val samples = size / 3
        val out = ByteArray(samples * 2)
        for (i in 0 until samples) {
            out[i * 2] = pcm[i * 3 + 1]
            out[i * 2 + 1] = pcm[i * 3 + 2]
        }
        return out
    }

    /** 32-bit integer samples keep their two high bytes: an exact >>16 of the signed value. */
    fun int32To16Bit(pcm: ByteArray, size: Int): ByteArray {
        val samples = size / 4
        val out = ByteArray(samples * 2)
        for (i in 0 until samples) {
            out[i * 2] = pcm[i * 4 + 2]
            out[i * 2 + 1] = pcm[i * 4 + 3]
        }
        return out
    }
}

/**
 * Drops the oldest decoded sound when a guest phone has fallen too far behind the others.
 * Returns the milliseconds of sound dropped. The decision rests only on what is actually queued,
 * never on the track's playback head: hundreds of milliseconds can sit in the track's own buffer,
 * unplayed yet perfectly on time, and counting them as "late" used to delete sound that was fine.
 */
fun dropOldGuestBacklog(queue: ArrayDeque<ByteArray>, bytesPerSecond: Int, maxBacklogMs: Long = 2_000, keepMs: Long = 500): Long {
    if (bytesPerSecond <= 0) return 0
    var queued = queue.sumOf { it.size.toLong() }
    if (queued <= bytesPerSecond * maxBacklogMs / 1000) return 0
    val keepBytes = bytesPerSecond * keepMs / 1000
    var dropped = 0L
    while (queued > keepBytes) {
        val chunk = queue.poll() ?: break
        queued -= chunk.size
        dropped += chunk.size
    }
    return dropped * 1000 / bytesPerSecond
}


