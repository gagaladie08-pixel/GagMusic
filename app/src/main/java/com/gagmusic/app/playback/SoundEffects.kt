package com.gagmusic.app.playback

import android.media.audiofx.DynamicsProcessing
import android.media.audiofx.EnvironmentalReverb
import android.media.audiofx.Equalizer
import android.os.Build
import androidx.media3.common.AuxEffectInfo
import androidx.media3.exoplayer.ExoPlayer

/** Applies [SoundSettings] to the player. A phone lacking an effect simply ignores it. */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
class SoundEffects {
    private var session = 0
    private var applied: String? = null
    private var processing: DynamicsProcessing? = null
    private var equalizer: Equalizer? = null
    private var reverb: EnvironmentalReverb? = null

    fun apply(player: ExoPlayer, stored: String) {
        val id = player.audioSessionId
        if (id == 0 || (id == session && stored == applied)) return
        if (id != session) releaseEqualizers()
        session = id
        applied = stored
        val sound = SoundSettings.decode(stored)
        applyBands(id, sound)
        applyReverb(player, sound)
    }

    /** Ten real bands from Android 9; before that, or if refused, the phone's own bands. */
    private fun applyBands(id: Int, sound: SoundSettings) {
        if (!sound.on) {
            runCatching { processing?.enabled = false }
            runCatching { equalizer?.enabled = false }
            return
        }
        if (Build.VERSION.SDK_INT >= 28 && equalizer == null && runCatching { applyTenBands(id, sound) }.isSuccess) return
        runCatching {
            val eq = equalizer ?: Equalizer(0, id).also { equalizer = it }
            val range = eq.bandLevelRange
            for (band in 0 until eq.numberOfBands) {
                val level = sound.gainAt(eq.getCenterFreq(band.toShort()) / 1000f) * 100
                eq.setBandLevel(band.toShort(), level.toInt().coerceIn(range[0].toInt(), range[1].toInt()).toShort())
            }
            eq.enabled = true
        }
    }

    @androidx.annotation.RequiresApi(28)
    private fun applyTenBands(id: Int, sound: SoundSettings) {
        val dp = processing ?: DynamicsProcessing(0, id, DynamicsProcessing.Config.Builder(
            DynamicsProcessing.VARIANT_FAVOR_FREQUENCY_RESOLUTION, 2, true, 10, false, 0, false, 0, true,
        ).setPreEqAllChannelsTo(DynamicsProcessing.Eq(true, true, 10)).build()).also { processing = it }
        val cutoffs = floatArrayOf(44f, 88f, 177f, 355f, 710f, 1420f, 2840f, 5680f, 11360f, 20000f)
        sound.gains().forEachIndexed { i, gain -> dp.setPreEqBandAllChannelsTo(i, DynamicsProcessing.EqBand(true, cutoffs[i], gain)) }
        dp.enabled = true
    }

    private fun applyReverb(player: ExoPlayer, sound: SoundSettings) {
        runCatching {
            if (!sound.on || sound.wet <= 0f) {
                player.setAuxEffectInfo(AuxEffectInfo(AuxEffectInfo.NO_AUX_EFFECT_ID, 0f))
                reverb?.enabled = false
                return
            }
            val effect = reverb ?: EnvironmentalReverb(1, 0).also { reverb = it }
            effect.roomLevel = -1000
            effect.decayTime = (300 + sound.size * 5000).toInt()
            effect.decayHFRatio = (1900 - sound.damping * 1700).toInt().toShort()
            effect.reverbDelay = (sound.delay * 100).toInt()
            effect.reverbLevel = (-2000 + sound.wet * 3000).toInt().toShort()
            effect.enabled = true
            player.setAuxEffectInfo(AuxEffectInfo(effect.id, sound.wet))
        }
    }

    private fun releaseEqualizers() {
        runCatching { processing?.release() }
        runCatching { equalizer?.release() }
        processing = null
        equalizer = null
    }

    fun release() {
        releaseEqualizers()
        runCatching { reverb?.release() }
        reverb = null
    }
}
