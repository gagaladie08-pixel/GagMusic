package com.gagmusic.app.playback

import android.content.Context
import android.os.SystemClock
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import java.nio.ByteBuffer

/**
 * Taps the sound ExoPlayer is about to play, without microphone and without changing it.
 *
 * Why not the microphone: the host's music is already inside the app as decoded sound, so it is
 * read there. That keeps the promise that the manifest has no microphone permission. The sound is
 * taken before the system volume, so a quiet host phone does not make the guests' sound quiet.
 *
 * Nothing leaves the phone from here: the sound is only measured, and handed to [listener] when a
 * future transport sets one.
 */
@UnstableApi
object AudioTap {
    private val meter = PcmMeter()
    @Volatile private var format: TapFormat? = null
    @Volatile private var supported = true
    @Volatile var listener: PcmListener? = null

    /** The format of the sound now flowing, or null when nothing (or an unsupported format) plays. */
    val currentFormat: TapFormat? get() = format

    internal fun configured(format: TapFormat?) {
        this.format = format
        supported = format != null
        listener?.onFormat(format)
    }

    internal fun feed(pcm: ByteArray, size: Int) {
        meter.feed(pcm, size)
        listener?.onPcm(pcm, size)
    }

    fun poll(nowMs: Long = SystemClock.elapsedRealtime()): TapStats {
        val reading = meter.poll(nowMs)
        return TapStats(format, supported, reading.bytesPerSecond, reading.peak, reading.totalBytes)
    }
}

/**
 * Passes every sample through untouched while copying it to [AudioTap].
 *
 * The copy handed to the listener is always 16-bit PCM ([PcmConvert]); the sound on its way to
 * the headphones is the original buffer, unchanged. Float and high-resolution PCM are tapped too:
 * giving up on them left the guests with silence while the host heard everything normally.
 */
@UnstableApi
class AudioTapProcessor : BaseAudioProcessor() {
    private var scratch = ByteArray(0)
    private var encoding = C.ENCODING_PCM_16BIT

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        encoding = inputAudioFormat.encoding
        val tapped = when (encoding) {
            C.ENCODING_PCM_16BIT, C.ENCODING_PCM_FLOAT, C.ENCODING_PCM_24BIT, C.ENCODING_PCM_32BIT -> true
            else -> false // 8-bit and big-endian variants play normally and are reported as unsupported
        }
        if (!tapped) {
            AudioTap.configured(null)
            return AudioProcessor.AudioFormat.NOT_SET
        }
        AudioTap.configured(TapFormat(inputAudioFormat.sampleRate, inputAudioFormat.channelCount))
        return inputAudioFormat
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val size = inputBuffer.remaining()
        if (size == 0) return
        if (scratch.size < size) scratch = ByteArray(size)
        inputBuffer.duplicate().get(scratch, 0, size)
        val converted = when (encoding) {
            C.ENCODING_PCM_FLOAT -> PcmConvert.floatTo16Bit(scratch, size)
            C.ENCODING_PCM_24BIT -> PcmConvert.int24To16Bit(scratch, size)
            C.ENCODING_PCM_32BIT -> PcmConvert.int32To16Bit(scratch, size)
            else -> null
        }
        if (converted != null) AudioTap.feed(converted, converted.size) else AudioTap.feed(scratch, size)
        replaceOutputBuffer(size).put(inputBuffer).flip()
    }
}

/** The default ExoPlayer setup, plus the tap in the audio chain. */
@UnstableApi
class TapRenderersFactory(context: Context) : DefaultRenderersFactory(context) {
    override fun buildAudioSink(context: Context, enableFloatOutput: Boolean, enableAudioTrackPlaybackParams: Boolean): AudioSink =
        DefaultAudioSink.Builder(context)
            .setEnableFloatOutput(enableFloatOutput)
            .setEnableAudioTrackPlaybackParams(enableAudioTrackPlaybackParams)
            .setAudioProcessors(arrayOf(AudioTapProcessor()))
            .build()
}
