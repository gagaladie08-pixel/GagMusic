package com.gagmusic.app.playback

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.media.MediaCodec
import android.media.MediaFormat
import com.gagmusic.app.data.AudioPacket
import java.nio.ByteBuffer
import java.util.ArrayDeque
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

/**
 * Plays the host's sound on a guest's phone, in step with the other guests.
 *
 * Every frame is played [delayMs] after the moment the relay received it, on the relay's clock. A guest
 * who joins later maps its first frame the same way, so all guests land on the same instant, within the
 * accuracy of their clock measurement (typically a few tens of milliseconds, plus each phone's own audio
 * output delay, which cannot be measured from here).
 *
 * The delay is also the safety net: network hiccups shorter than that are never heard.
 */
class GuestPlayer(
    private val toLocalMs: (Long) -> Long?,
    private val nowMs: () -> Long,
    private val delayMs: Long = com.gagmusic.app.data.PARTY_DELAY_MS,
) {
    private val packets = LinkedBlockingQueue<AudioPacket>(MAX_QUEUED_PACKETS)
    @Volatile private var running = false
    private var worker: Thread? = null
    @Volatile var muted = false
    @Volatile var ducked = false

    fun start() {
        if (running) return
        running = true
        worker = Thread(this::playLoop, "gag-guest-player").also { it.start() }
    }

    fun stop() {
        running = false
        worker?.interrupt()
        worker = null
        packets.clear()
    }

    fun feed(packet: AudioPacket) {
        if (!running) return
        if (!packets.offer(packet)) { packets.poll(); packets.offer(packet) } // too far behind: forget the oldest
    }

    private fun playLoop() {
        var decoder: MediaCodec? = null
        var track: AudioTrack? = null
        var format: TapFormat? = null
        var startAtMs: Long? = null
        var startedAtMs = 0L
        var playing = false
        var timeUs = 0L
        var skippedMs = 0L
        var lastCheckMs = 0L
        val pcm = ArrayDeque<ByteArray>()
        val info = MediaCodec.BufferInfo()
        try {
            while (running) {
                val wait = if (!playing && startAtMs != null) (startAtMs - nowMs()).coerceIn(1, 100) else 100L
                val packet = packets.poll(wait, TimeUnit.MILLISECONDS)
                if (packet != null) {
                    for (frame in AdtsHeader.split(packet.frames)) {
                        val header = AdtsHeader.parse(frame) ?: continue
                        val frameFormat = TapFormat(header.sampleRate, header.channelCount)
                        if (frameFormat != format) {
                            decoder?.let { releaseCodec(it) }
                            track?.let { releaseTrack(it) }
                            SoundReport.format(frameFormat.sampleRate, frameFormat.channelCount)
                            format = frameFormat
                            pcm.clear()
                            playing = false
                            timeUs = 0
                            skippedMs = 0
                            startAtMs = null
                            // A codec or audio failure on this format must not kill the party's sound:
                            // the frames of this format are skipped until the music changes format.
                            val newDecoder = runCatching { createDecoder(frameFormat) }.onFailure { SoundReport.fail("décodeur AAC", it) }.getOrNull()
                            val newTrack = runCatching { createTrack(frameFormat) }.onFailure { SoundReport.fail("lecteur audio", it) }.getOrNull()
                            if (newDecoder == null || newTrack == null) {
                                newDecoder?.let { releaseCodec(it) }
                                newTrack?.let { releaseTrack(it) }
                                decoder = null
                                track = null
                            } else {
                                decoder = newDecoder
                                track = newTrack
                            }
                        }
                        val codec = decoder ?: continue
                        // The decoder was configured with the AudioSpecificConfig (csd-0), so it expects
                        // the raw AAC frame: the ADTS header is stripped here, as ExoPlayer does.
                        val raw = AdtsHeader.payload(frame) ?: continue
                        if (startAtMs == null) {
                            // The date this first frame must be heard at, on this phone's clock.
                            startAtMs = (toLocalMs(packet.serverTimeMs) ?: nowMs()) + delayMs
                        }
                        decode(codec, raw, timeUs, info, pcm)
                        timeUs += SAMPLES_PER_FRAME * 1_000_000L / frameFormat.sampleRate
                    }
                }
                val audio = track ?: continue
                val start = startAtMs ?: continue
                audio.setVolume(if (muted) 0f else if (ducked) .08f else 1f)
                if (!playing && nowMs() >= start) {
                    audio.play()
                    playing = true
                    startedAtMs = nowMs()
                    lastCheckMs = startedAtMs
                }
                if (playing) {
                    if (nowMs() - lastCheckMs >= CHECK_EVERY_MS) {
                        lastCheckMs = nowMs()
                        skippedMs += catchUp(audio, format ?: continue, nowMs() - startedAtMs, skippedMs, pcm)
                    }
                    while (running && pcm.isNotEmpty()) {
                        val chunk = pcm.poll() ?: break
                        val written = audio.write(chunk, 0, chunk.size) // blocks until the player has room
                        if (written < 0) { SoundReport.failText("lecteur audio : erreur d'écriture $written"); break }
                        SoundReport.bytesPlayed(written)
                    }
                }
            }
        } catch (_: InterruptedException) {
            // stop() asked the worker to leave.
        } catch (e: Exception) {
            // A failure must end the party's sound quietly (on a worker thread it would close the app), but it is noted for the screen.
            SoundReport.fail("lecture", e)
        } finally {
            decoder?.let { releaseCodec(it) }
            track?.let { releaseTrack(it) }
        }
    }

    /**
     * If the phone has fallen behind the schedule (a stall, a busy moment), skip the sound it could not
     * play so that it rejoins the others instead of staying late. Returns the milliseconds skipped.
     */
    private fun catchUp(track: AudioTrack, format: TapFormat, elapsedMs: Long, skippedMs: Long, pcm: ArrayDeque<ByteArray>): Long {
        val playedMs = track.playbackHeadPosition * 1000L / format.sampleRate
        val lateMs = elapsedMs - (playedMs + skippedMs)
        if (lateMs < LATE_AFTER_MS) return 0
        val bytesPerMs = format.sampleRate * format.channelCount * 2 / 1000
        var toSkip = (lateMs * bytesPerMs).toInt()
        var skippedBytes = 0
        // Only whole chunks are dropped, and only if enough is waiting: never skip into silence.
        while (pcm.isNotEmpty() && pcm.peek().size <= toSkip) {
            val size = pcm.poll().size
            toSkip -= size
            skippedBytes += size
        }
        return skippedBytes / bytesPerMs.toLong()
    }

    private fun decode(codec: MediaCodec, frame: ByteArray, timeUs: Long, info: MediaCodec.BufferInfo, out: ArrayDeque<ByteArray>) {
        var tries = 0
        while (true) {
            val index = codec.dequeueInputBuffer(10_000)
            if (index >= 0) {
                val buffer = codec.getInputBuffer(index) ?: return
                buffer.clear()
                buffer.put(frame)
                codec.queueInputBuffer(index, 0, frame.size, timeUs, 0)
                break
            }
            drain(codec, info, out)
            if (++tries > 20) return // the decoder does not take input: this frame is lost
        }
        drain(codec, info, out)
    }

    private fun drain(codec: MediaCodec, info: MediaCodec.BufferInfo, out: ArrayDeque<ByteArray>) {
        while (true) {
            val index = codec.dequeueOutputBuffer(info, 0)
            if (index < 0) return
            try {
                if (info.size > 0) {
                    val buffer = codec.getOutputBuffer(index) ?: continue
                    buffer.position(info.offset)
                    buffer.limit(info.offset + info.size)
                    val bytes = ByteArray(info.size)
                    buffer.get(bytes)
                    out.add(bytes)
                    SoundReport.frameDecoded()
                }
            } finally {
                codec.releaseOutputBuffer(index, false)
            }
        }
    }

    private fun createDecoder(format: TapFormat): MediaCodec {
        // Android's AAC decoder cannot start from KEY_IS_ADTS alone: without its AudioSpecificConfig
        // (csd-0) it either fails or outputs silence. ExoPlayer configures it exactly like this and then
        // feeds raw AAC frames, without the ADTS header.
        val csd = AdtsHeader.audioSpecificConfig(format.sampleRate, format.channelCount)
        val media = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, format.sampleRate, format.channelCount).apply {
            setByteBuffer("csd-0", ByteBuffer.wrap(csd))
        }
        val codec = MediaCodec.createDecoderByType(MediaFormat.MIMETYPE_AUDIO_AAC)
        try {
            codec.configure(media, null, null, 0)
            codec.start()
        } catch (failure: Throwable) {
            releaseCodec(codec)
            throw failure
        }
        return codec
    }

    private fun createTrack(format: TapFormat): AudioTrack {
        val mask = if (format.channelCount == 1) AudioFormat.CHANNEL_OUT_MONO else AudioFormat.CHANNEL_OUT_STEREO
        val minimum = AudioTrack.getMinBufferSize(format.sampleRate, mask, AudioFormat.ENCODING_PCM_16BIT)
        val oneSecond = format.sampleRate * format.channelCount * 2
        return AudioTrack.Builder()
            .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
            .setAudioFormat(AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT).setSampleRate(format.sampleRate).setChannelMask(mask).build())
            .setBufferSizeInBytes(maxOf(minimum, oneSecond))
            .setTransferMode(AudioTrack.MODE_STREAM)
            .build()
    }

    private fun releaseCodec(codec: MediaCodec) {
        runCatching { codec.stop() }
        runCatching { codec.release() }
    }

    private fun releaseTrack(track: AudioTrack) {
        runCatching { track.stop() }
        runCatching { track.release() }
    }

    private companion object {
        const val SAMPLES_PER_FRAME = 1024L
        /** About a minute of 100 ms packets: more than that means the phone is hopelessly behind. */
        const val MAX_QUEUED_PACKETS = 600
        const val CHECK_EVERY_MS = 2_000L
        const val LATE_AFTER_MS = 400L
    }
}
