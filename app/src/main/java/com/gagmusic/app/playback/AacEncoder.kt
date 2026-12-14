package com.gagmusic.app.playback

import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.util.Log
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

/**
 * Turns the sound tapped from the player into AAC-LC frames, each with its ADTS header.
 *
 * The player thread only copies the bytes into a queue (it must never wait); a worker thread does the
 * encoding. If the encoder falls behind, the oldest sound is dropped rather than the player slowed down:
 * the host's own listening always comes first.
 *
 * 256 kbit/s is close to impossible to tell from the original for most listeners, and is about 115 MB per
 * hour for each guest.
 */
class AacEncoder(
    private val bitrate: Int = 256_000,
    private val sink: (frame: ByteArray) -> Unit,
) : PcmListener {
    private val queue = LinkedBlockingQueue<ByteArray>(QUEUE_CHUNKS)
    @Volatile private var wanted: TapFormat? = null
    @Volatile private var running = false
    private var worker: Thread? = null

    /** Starts listening to [AudioTap]; the track already playing, if any, is picked up at once. */
    @androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
    fun start() {
        if (running) return
        running = true
        wanted = AudioTap.currentFormat
        AudioTap.listener = this
        worker = Thread(this::encodeLoop, "gag-aac-encoder").also { it.start() }
    }

    @androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
    fun stop() {
        running = false
        if (AudioTap.listener === this) AudioTap.listener = null
        worker?.interrupt()
        worker = null
        queue.clear()
    }

    override fun onFormat(format: TapFormat?) {
        // A new track may use another sample rate: the encoder is rebuilt, and sound of the old one is thrown away.
        queue.clear()
        wanted = format
    }

    override fun onPcm(pcm: ByteArray, size: Int) {
        if (!running) return
        if (!queue.offer(pcm.copyOf(size))) { queue.poll(); queue.offer(pcm.copyOf(size)) }
    }

    private fun encodeLoop() {
        var codec: MediaCodec? = null
        var active: TapFormat? = null
        var timeUs = 0L
        val info = MediaCodec.BufferInfo()
        try {
            while (running) {
                // One failed iteration (a codec a phone refuses, a socket that hiccups) rebuilds the
                // encoder and tries the next sound instead of ending the party's sound for good:
                // a worker thread that dies quietly leaves the guests in silence until the next session.
                try {
                    val chunk = queue.poll(100, TimeUnit.MILLISECONDS)
                    val format = wanted
                    if (format != active) {
                        codec?.let { release(it) }
                        codec = null
                        active = format
                        timeUs = 0
                        if (format != null && AdtsHeader.supports(format)) codec = create(format)
                    }
                    val encoder = codec ?: continue
                    val current = active ?: continue
                    if (chunk != null) {
                        feed(encoder, chunk, timeUs, info, current)
                        timeUs += chunk.size * 1_000_000L / (current.sampleRate * current.channelCount * 2L)
                    }
                    drain(encoder, info, current)
                } catch (_: InterruptedException) {
                    break // stop() asked the worker to leave.
                } catch (e: Exception) {
                    Log.e(TAG, "Encodage interrompu ($e) : reconstruction de l'encodeur", e)
                    codec?.let { release(it) }
                    codec = null
                    active = null
                    timeUs = 0
                    queue.clear()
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
            codec?.let { release(it) }
        }
    }

    private fun create(format: TapFormat): MediaCodec {
        // AAC-LC allows at most 6144 bits per channel per 1024-sample frame, i.e. 6 bits per sample:
        // asking a low-rate stream for the full bitrate makes some encoders refuse to configure.
        val cappedBitrate = minOf(bitrate, format.sampleRate * format.channelCount * 6).coerceAtLeast(32_000)
        fun media(withHints: Boolean): MediaFormat = MediaFormat.createAudioFormat(
            MediaFormat.MIMETYPE_AUDIO_AAC, format.sampleRate, format.channelCount,
        ).apply {
            setInteger(MediaFormat.KEY_BIT_RATE, cappedBitrate)
            if (withHints) {
                // Some devices read only one of the two profile keys; give them both.
                setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
                setInteger("profile", MediaCodecInfo.CodecProfileLevel.AACObjectLC)
                setInteger(
                    MediaFormat.KEY_CHANNEL_MASK,
                    if (format.channelCount == 1) AudioFormat.CHANNEL_OUT_MONO else AudioFormat.CHANNEL_OUT_STEREO,
                )
            }
        }
        val codec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC)
        try {
            codec.configure(media(true), null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            codec.start()
            return codec
        } catch (e: Exception) {
            Log.w(TAG, "Premier essai de configuration refusé ($e) : nouvel essai minimal", e)
            release(codec)
            val retry = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC)
            try {
                retry.configure(media(false), null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
                retry.start()
                return retry
            } catch (failure: Exception) {
                release(retry)
                throw failure
            }
        }
    }

    private fun feed(codec: MediaCodec, chunk: ByteArray, startUs: Long, info: MediaCodec.BufferInfo, format: TapFormat) {
        var offset = 0
        var timeUs = startUs
        var stuck = 0
        while (offset < chunk.size && running) {
            val index = codec.dequeueInputBuffer(10_000)
            if (index < 0) {
                drain(codec, info, format)
                if (++stuck > 20) return // the encoder does not take input: drop this chunk
                continue
            }
            val buffer = codec.getInputBuffer(index) ?: return
            buffer.clear()
            val count = minOf(buffer.remaining(), chunk.size - offset)
            buffer.put(chunk, offset, count)
            codec.queueInputBuffer(index, 0, count, timeUs, 0)
            offset += count
            timeUs += count * 1_000_000L / (format.sampleRate * format.channelCount * 2L)
        }
    }

    private fun drain(codec: MediaCodec, info: MediaCodec.BufferInfo, format: TapFormat) {
        while (true) {
            val index = codec.dequeueOutputBuffer(info, 0)
            if (index < 0) return // nothing ready (or the output format changed: nothing to do)
            try {
                // The codec-config buffer is not sound; ADTS makes every frame carry its own settings.
                if (info.size > 0 && (info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0) {
                    val buffer = codec.getOutputBuffer(index) ?: continue
                    buffer.position(info.offset)
                    buffer.limit(info.offset + info.size)
                    val payload = ByteArray(info.size)
                    buffer.get(payload)
                    sink(AdtsHeader.wrap(payload, format.sampleRate, format.channelCount))
                }
            } finally {
                codec.releaseOutputBuffer(index, false)
            }
        }
    }

    private fun release(codec: MediaCodec) {
        runCatching { codec.stop() }
        runCatching { codec.release() }
    }

    private companion object {
        const val TAG = "GagAacEncoder"
        const val RETRY_DELAY_MS = 150L

        /** About two seconds of sound: enough to ride out a slow moment, small enough to never pile up. */
        const val QUEUE_CHUNKS = 400
    }
}
