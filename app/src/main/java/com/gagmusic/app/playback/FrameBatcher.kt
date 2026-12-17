package com.gagmusic.app.playback

/**
 * Groups the small AAC frames (about 23 ms each) into packets of roughly 100 ms before they are sent:
 * ten times fewer network messages, and the cost of the extra delay is invisible next to the guests' buffer.
 */
class FrameBatcher(private val maxDelayMs: Long = 100, private val maxBytes: Int = 16 * 1024) {
    private val pending = java.io.ByteArrayOutputStream()
    private var firstAtMs = 0L

    /** Adds a frame; returns the packet to send when it is time, otherwise null. */
    fun add(frame: ByteArray, nowMs: Long): ByteArray? {
        if (pending.size() == 0) firstAtMs = nowMs
        pending.write(frame)
        return if (pending.size() >= maxBytes || nowMs - firstAtMs >= maxDelayMs) flush() else null
    }

    /** Whatever is waiting, or null when nothing is. */
    fun flush(): ByteArray? {
        if (pending.size() == 0) return null
        val packet = pending.toByteArray()
        pending.reset()
        return packet
    }
}
