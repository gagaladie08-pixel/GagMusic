package com.gagmusic.app.playback

import android.os.SystemClock
import com.gagmusic.app.data.AudioPacket
import com.gagmusic.app.data.PartyAudio

/** The real sound of a Listening Party: the host's player is encoded, a guest's phone plays what arrives. */
class AndroidPartyAudio(private val nowMs: () -> Long = SystemClock::elapsedRealtime) : PartyAudio {
    private var encoder: AacEncoder? = null
    private var player: GuestPlayer? = null

    override fun startSending(send: (ByteArray) -> Unit) {
        stop()
        val batcher = FrameBatcher() // only the encoder thread touches it
        encoder = AacEncoder(256_000) { frame -> batcher.add(frame, nowMs())?.let(send) }.also { it.start() }
    }

    override fun startPlaying(toLocalMs: (Long) -> Long?) {
        stop()
        player = GuestPlayer(toLocalMs, nowMs).also { it.start() }
    }

    override fun play(packet: AudioPacket) {
        player?.feed(packet)
    }

    override fun stop() {
        encoder?.stop()
        encoder = null
        player?.stop()
        player = null
    }
}
