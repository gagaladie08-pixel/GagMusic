package com.gagmusic.app.playback

import kotlin.math.*

/** bpm is 0 while unknown; beatAt is the audio time (seconds) of a recent beat; loudness is 0..1. */
data class Tempo(val bpm: Float = 0f, val confidence: Float = 0f, val beatAt: Double = 0.0, val loudness: Float = 0f)

/**
 * Finds the beat of the decoded sound: loudness is followed 100 times a second, its sudden rises
 * are the hits, and the spacing at which the hits best repeat is the tempo. No microphone, no network.
 */
class TempoDetector {
    private val window = 800 // eight seconds
    private val hits = FloatArray(window)
    private val levels = FloatArray(window)
    private var frames = 0L
    private var sum = 0.0
    private var samples = 0
    private var inHop = 0
    private var previous = 0f
    private var rate = 0
    private var channels = 0
    private var anchorMs = 0L
    private var lastMs = 0L
    @Volatile private var restart = true
    @Volatile var tempo = Tempo()
        private set

    /** After a seek or a new track: what was heard no longer says anything. */
    fun reset() { restart = true; tempo = Tempo() }

    /** Audio time (seconds) heard at [nowMs]; the tap reads ahead of the loudspeaker. */
    fun heardAt(nowMs: Long): Double = (nowMs - anchorMs) / 1000.0

    /** 1 on each beat, fading fast; 0 while the rhythm is not sure enough to dance to. */
    fun pulse(nowMs: Long): Float {
        val t = tempo
        if (t.bpm <= 0f || t.confidence < .35f) return 0f
        val period = 60.0 / t.bpm
        val age = ((heardAt(nowMs) - t.beatAt) % period + period) % period
        return exp(-age / .12).toFloat()
    }

    fun feed(pcm: ByteArray, size: Int, sampleRate: Int, channelCount: Int, nowMs: Long) {
        if (sampleRate <= 0 || channelCount <= 0) return
        if (restart || sampleRate != rate || channelCount != channels) {
            restart = false; rate = sampleRate; channels = channelCount
            hits.fill(0f); levels.fill(0f); frames = 0; sum = 0.0; samples = 0; inHop = 0; previous = 0f
            anchorMs = nowMs; tempo = Tempo()
        } else if (nowMs - lastMs > 500) anchorMs += nowMs - lastMs // a pause
        lastMs = nowMs
        val frameBytes = 2 * channelCount
        val hop = sampleRate / 100
        var i = 0
        while (i + 1 < size) {
            val v = ((pcm[i + 1].toInt() shl 8) or (pcm[i].toInt() and 0xFF)).toFloat()
            sum += v * v; samples++
            i += frameBytes
            if (++inHop >= hop) {
                val level = sqrt(sum / samples).toFloat()
                val at = (frames % window).toInt()
                hits[at] = max(0f, level - previous); levels[at] = level
                previous = level; frames++; sum = 0.0; samples = 0; inHop = 0
                if (frames >= 400 && frames % 100 == 0L) analyse()
            }
        }
    }

    private fun analyse() {
        val n = min(frames, window.toLong()).toInt()
        val first = frames - n
        val raw = FloatArray(n) { hits[((first + it) % window).toInt()] }
        val loudness = (FloatArray(n) { levels[((first + it) % window).toInt()] }.average().toFloat() / 10000f).coerceIn(0f, 1f)
        val smooth = FloatArray(n) { (raw[max(0, it - 1)] + 2 * raw[it] + raw[min(n - 1, it + 1)]) / 4 }
        val mean = smooth.average().toFloat()
        val x = FloatArray(n) { smooth[it] - mean }
        var power = 0f
        x.forEach { power += it * it }
        power /= n
        if (power < 100f) { tempo = Tempo(loudness = loudness); return }
        fun similarity(lag: Int): Float {
            var s = 0f
            for (i in lag until n) s += x[i] * x[i - lag]
            return s / (n - lag) / power
        }
        var best = 0
        var bestScore = 0f
        for (lag in 33..100) { // 180 down to 60 BPM
            // Twice or half a tempo repeats just as well: prefer what people would tap.
            val octaves = ln(6000f / lag / 115f) / ln(2f)
            val score = similarity(lag) * exp(-.5f * octaves * octaves / .8f)
            if (score > bestScore) { bestScore = score; best = lag }
        }
        if (best == 0) { tempo = Tempo(loudness = loudness); return }
        val here = similarity(best)
        val before = similarity(best - 1)
        val after = similarity(best + 1)
        val curve = before - 2 * here + after
        val period = best + if (curve < 0f) (.5f * (before - after) / curve).coerceIn(-.5f, .5f) else 0f
        // Where the hits fall: the offset from the newest sound that collects the most of them.
        var offset = 0
        var collected = -1f
        for (o in 0 until period.toInt()) {
            var s = 0f
            var at = n - 1f - o
            while (at >= 0f) { s += smooth[at.roundToInt().coerceIn(0, n - 1)]; at -= period }
            if (s > collected) { collected = s; offset = o }
        }
        tempo = Tempo(6000f / period, here.coerceIn(0f, 1f), (first + n - 1 - offset) / 100.0, loudness)
    }
}
