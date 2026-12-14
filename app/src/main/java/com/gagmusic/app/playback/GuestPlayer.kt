package com.gagmusic.app.playback

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.media.MediaCodec
import android.media.MediaFormat
import android.util.Log
import com.gagmusic.app.data.AudioPacket
import java.io.IOException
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
        var playing = false
        var timeUs = 0L
        var lastCheckMs = 0L
        val pcm = ArrayDeque<ByteArray>()
        val info = MediaCodec.BufferInfo()

        fun resetSound() {
            decoder?.let { releaseCodec(it) }
            track?.let { releaseTrack(it) }
            decoder = null
            track = null
            format = null
            pcm.clear()
            playing = false
            timeUs = 0
            startAtMs = null
        }

        try {
            while (running) {
                // A codec or track a phone refuses must not end the sound for the whole session:
                // log it, throw the sound chain away and rebuild it on the next packet.
                try {
                    val pendingStartMs = startAtMs
                    val wait = if (!playing && pendingStartMs != null) (pendingStartMs - nowMs()).coerceIn(1, 100) else 100L
                    val packet = packets.poll(wait, TimeUnit.MILLISECONDS)
                    if (packet != null) {
                        for (frame in AdtsHeader.split(packet.frames)) {
                            val header = AdtsHeader.parse(frame) ?: continue
                            val frameFormat = TapFormat(header.sampleRate, header.channelCount)
                            if (frameFormat != format) {
                                resetSound()
                                decoder = createDecoder(frameFormat)
                                track = createTrack(frameFormat)
                                format = frameFormat
                            }
                            val codec = decoder ?: continue
                            if (startAtMs == null) {
                                // The date this first frame must be heard at, on this phone's clock. A
                                // converted date wildly outside the expected window means the clock
                                // measurement is off: fall back to the arrival date plus the delay
                                // rather than wait minutes in silence for a moment that never comes.
                                val arrivalMs = nowMs()
                                val scheduled = (toLocalMs(packet.serverTimeMs) ?: arrivalMs) + delayMs
                                startAtMs = if (scheduled < arrivalMs || scheduled > arrivalMs + delayMs + CLOCK_SLACK_MS) {
                                    arrivalMs + delayMs
                                } else {
                                    scheduled
                                }
                            }
                            decode(codec, frame, timeUs, info, pcm)
                            timeUs += SAMPLES_PER_FRAME * 1_000_000L / frameFormat.sampleRate
                        }
                    } else {
                        // Nothing arrived (host paused): already-decoded sound must not wait for the
                        // next packet to be heard.
                        decoder?.let { drain(it, info, pcm) }
                    }
                    val audio = track ?: continue
                    val start = startAtMs ?: continue
                    if (!playing && nowMs() >= start) {
                        audio.play()
                        playing = true
                        lastCheckMs = nowMs()
                    }
                    if (playing) {
                        if (nowMs() - lastCheckMs >= CHECK_EVERY_MS) {
                            lastCheckMs = nowMs()
                            val currentFormat = format ?: continue
                            dropOldGuestBacklog(pcm, currentFormat.sampleRate * currentFormat.channelCount * 2)
                        }
                        while (running && pcm.isNotEmpty()) {
                            val chunk = pcm.poll() ?: break
                            var offset = 0
                            while (offset < chunk.size) {
                                if (!running) break
                                val written = audio.write(chunk, offset, chunk.size - offset)
                                if (written <= 0) throw IOException("AudioTrack.write a écrit $written octets")
                                offset += written
                            }
                        }
                    }
                } catch (_: InterruptedException) {
                    break // stop() asked the worker to leave.
                } catch (e: Exception) {
                    Log.e(TAG, "Lecture invité interrompue ($e) : reconstruction du décodeur", e)
                    resetSound()
                    try {
                        Thread.sleep(RETRY_DELAY_MS)
                    } catch (_: InterruptedException) {
                        break
                    }
                }
            }
        } catch (_: InterruptedException) {
            // stop() asked the worker to leave.
        } finally {
            decoder?.let { releaseCodec(it) }
            track?.let { releaseTrack(it) }
        }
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
                }
            } finally {
                codec.releaseOutputBuffer(index, false)
            }
        }
    }

    private fun createDecoder(format: TapFormat): MediaCodec {
        val media = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, format.sampleRate, format.channelCount).apply {
            // Exactly what MediaExtractor hands a decoder for an ADTS stream: the ADTS flag *and*
            // the AudioSpecificConfig as csd-0. With the flag alone, plenty of real decoders accept
            // the configuration and then never produce a single sample.
            setInteger(MediaFormat.KEY_IS_ADTS, 1)
            setByteBuffer("csd-0", ByteBuffer.wrap(AdtsHeader.audioSpecificConfig(format.sampleRate, format.channelCount)))
            setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 8192)
        }
        val codec = MediaCodec.createDecoderByType(MediaFormat.MIMETYPE_AUDIO_AAC)
        try {
            codec.configure(media, null, null, 0)
            codec.start()
            return codec
        } catch (e: Exception) {
            runCatching { codec.release() }
            throw e
        }
    }

    private fun createTrack(format: TapFormat): AudioTrack {
        val mask = if (format.channelCount == 1) AudioFormat.CHANNEL_OUT_MONO else AudioFormat.CHANNEL_OUT_STEREO
        val oneSecond = format.sampleRate * format.channelCount * 2
        val minimum = AudioTrack.getMinBufferSize(format.sampleRate, mask, AudioFormat.ENCODING_PCM_16BIT)
        val track = AudioTrack.Builder()
            .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
            .setAudioFormat(AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT).setSampleRate(format.sampleRate).setChannelMask(mask).build())
            .setBufferSizeInBytes(maxOf(if (minimum > 0) minimum else oneSecond, oneSecond))
            .setTransferMode(AudioTrack.MODE_STREAM)
            .build()
        if (track.state != AudioTrack.STATE_INITIALIZED) {
            track.release()
            throw IOException("AudioTrack non initialisé pour le format $format")
        }
        return track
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
        const val TAG = "GagGuestPlayer"
        const val SAMPLES_PER_FRAME = 1024L

        /** About a minute of 100 ms packets: more than that means the phone is hopelessly behind. */
        const val MAX_QUEUED_PACKETS = 600
        const val CHECK_EVERY_MS = 2_000L
        const val RETRY_DELAY_MS = 200L

        /** How far the relay-clock conversion may stray from the expected date before it is distrusted. */
        const val CLOCK_SLACK_MS = 5_000L
    }
}
