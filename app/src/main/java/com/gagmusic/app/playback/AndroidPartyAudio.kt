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
        SoundReport.reset()
        val batcher = FrameBatcher() // only the encoder thread touches it
        encoder = AacEncoder(256_000) { frame ->
            SoundReport.frameEncoded()
            batcher.add(frame, nowMs())?.let { packet -> SoundReport.packetSent(); send(packet) }
        }.also { it.start() }
    }

    override fun startPlaying(toLocalMs: (Long) -> Long?) {
        stop()
        SoundReport.reset()
        player = GuestPlayer(toLocalMs, nowMs).also { it.start() }
    }

    override fun play(packet: AudioPacket) {
        SoundReport.packetReceived()
        player?.feed(packet)
    }

    override fun setMuted(muted: Boolean) {
        player?.muted = muted
    }

    override fun setDucked(ducked: Boolean) {
        player?.ducked = ducked
    }

    override fun stop() {
        encoder?.stop()
        encoder = null
        player?.stop()
        player = null
    }
}
