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

    /** Mean loudness (0..1) of the last buffer; read-only, so it never disturbs [poll]. */
    @Volatile var energy = 0f
        private set

    /** Tempo of the music now playing, for the animations. */
    val rhythm = TempoDetector()

    internal fun feed(pcm: ByteArray, size: Int) {
        format?.let { rhythm.feed(pcm, size, it.sampleRate, it.channelCount, SystemClock.elapsedRealtime()) }
        var sum = 0L
        var count = 0
        var i = 0
        while (i + 1 < size) {
            sum += kotlin.math.abs((pcm[i + 1].toInt() shl 8) or (pcm[i].toInt() and 0xFF))
            count++
            i += 64
        }
        if (count > 0) energy = (sum / count / 10000f).coerceIn(0f, 1f)
        meter.feed(pcm, size)
        listener?.onPcm(pcm, size)
    }

    fun poll(nowMs: Long = SystemClock.elapsedRealtime()): TapStats {
        val reading = meter.poll(nowMs)
        return TapStats(format, supported, reading.bytesPerSecond, reading.peak, reading.totalBytes)
    }
}

/** Passes every sample through untouched while copying it to [AudioTap]. */
@UnstableApi
class AudioTapProcessor : BaseAudioProcessor() {
    private var scratch = ByteArray(0)

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        // Only plain 16-bit PCM is tapped for now; anything else plays normally and is reported as unsupported.
        if (inputAudioFormat.encoding != C.ENCODING_PCM_16BIT) {
            AudioTap.configured(null)
            return AudioProcessor.AudioFormat.NOT_SET
        }
        AudioTap.configured(TapFormat(inputAudioFormat.sampleRate, inputAudioFormat.channelCount))
        return inputAudioFormat
    }

    override fun onFlush() { AudioTap.rhythm.reset() }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val size = inputBuffer.remaining()
        if (size == 0) return
        if (scratch.size < size) scratch = ByteArray(size)
        inputBuffer.duplicate().get(scratch, 0, size)
        AudioTap.feed(scratch, size)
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
