package com.gagmusic.app.playback

/** What an ADTS header says about the frame that follows it. */
data class AdtsInfo(val sampleRate: Int, val channelCount: Int, val frameLength: Int, val headerBytes: Int = AdtsHeader.SIZE)

/**
 * ADTS is the tiny header that makes each AAC frame readable on its own: the host wraps every encoded
 * frame with it, so the relay can forward any frame and a guest who joins in the middle of a song can
 * start playing at the next one. Before the decoder plays a frame, the ADTS header is removed again:
 * the decoder itself was configured once with the AudioSpecificConfig (csd-0), as ExoPlayer does.
 * Pure Kotlin, so it is tested on the JVM.
 */
object AdtsHeader {
    const val SIZE = 7
    private val SAMPLE_RATES = intArrayOf(96000, 88200, 64000, 48000, 44100, 32000, 24000, 22050, 16000, 12000, 11025, 8000)
    private const val MAX_FRAME = (1 shl 13) - 1

    /** AAC-LC in one or two channels; anything else cannot be sent. */
    fun supports(format: TapFormat): Boolean = format.channelCount in 1..2 && format.sampleRate in SAMPLE_RATES

    /** The header for a frame whose payload is [payloadSize] bytes long. */
    fun build(payloadSize: Int, sampleRate: Int, channelCount: Int): ByteArray {
        val rate = SAMPLE_RATES.indexOf(sampleRate)
        require(rate >= 0 && channelCount in 1..2) { "Format AAC non pris en charge : $sampleRate Hz, $channelCount canaux" }
        val length = payloadSize + SIZE
        require(length <= MAX_FRAME) { "Trame trop grande : $length octets" }
        return byteArrayOf(
            0xFF.toByte(),
            0xF1.toByte(),                                              // MPEG-4, pas de CRC
            ((1 shl 6) or (rate shl 2) or (channelCount shr 2)).toByte(), // profil AAC-LC
            (((channelCount and 3) shl 6) or (length shr 11)).toByte(),
            ((length and 0x7FF) shr 3).toByte(),
            (((length and 7) shl 5) or 0x1F).toByte(),
            0xFC.toByte(),
        )
    }

    fun wrap(payload: ByteArray, sampleRate: Int, channelCount: Int): ByteArray =
        build(payload.size, sampleRate, channelCount) + payload

    /** Reads the header at [offset]; null when the bytes there are not a valid ADTS header. */
    fun parse(data: ByteArray, offset: Int = 0): AdtsInfo? {
        if (offset < 0 || offset + SIZE > data.size) return null
        val b = IntArray(SIZE) { data[offset + it].toInt() and 0xFF }
        if (b[0] != 0xFF || (b[1] and 0xF6) != 0xF0) return null // synchro 0xFFF, couche 00
        val rate = SAMPLE_RATES.getOrNull((b[2] shr 2) and 0xF) ?: return null
        val channels = ((b[2] and 1) shl 2) or (b[3] shr 6)
        val length = ((b[3] and 3) shl 11) or (b[4] shl 3) or (b[5] shr 5)
        val headerBytes = if ((b[1] and 1) == 1) SIZE else SIZE + 2 // CRC present when protection_absent = 0
        if (channels !in 1..2 || length < headerBytes) return null
        return AdtsInfo(rate, channels, length, headerBytes)
    }

    /**
     * The settings a decoder needs before it can read raw AAC frames: the 2-byte AudioSpecificConfig
     * (AAC-LC, sample-rate index, channel configuration). Android's AAC decoder refuses to play raw
     * frames without it; it is given through "csd-0". Pure Kotlin, like the rest of this file.
     */
    fun audioSpecificConfig(sampleRate: Int, channelCount: Int): ByteArray {
        val rate = SAMPLE_RATES.indexOf(sampleRate)
        require(rate >= 0 && channelCount in 1..2) { "Format AAC non pris en charge : $sampleRate Hz, $channelCount canaux" }
        // 5 bits: audioObjectType = 2 (AAC-LC); 4 bits: sample-rate index; 4 bits: channels; the rest is zero.
        val objectType = 2
        return byteArrayOf(
            ((objectType shl 3) or (rate shr 1)).toByte(),
            (((rate and 1) shl 7) or (channelCount shl 3)).toByte(),
        )
    }

    /**
     * The raw AAC frame that follows the ADTS header, without the header itself, or null when [frame]
     * does not hold one whole valid frame. Android's decoder is configured with the AudioSpecificConfig
     * and then expects raw frames, not ADTS ones.
     */
    fun payload(frame: ByteArray): ByteArray? {
        val info = parse(frame) ?: return null
        if (frame.size < info.frameLength) return null
        return frame.copyOfRange(info.headerBytes, info.frameLength)
    }

    /** Cuts a received batch into whole frames; a damaged or cut-off tail is dropped, never played. */
    fun split(batch: ByteArray): List<ByteArray> {
        val frames = ArrayList<ByteArray>()
        var offset = 0
        while (offset < batch.size) {
            val info = parse(batch, offset) ?: break
            if (offset + info.frameLength > batch.size) break
            frames += batch.copyOfRange(offset, offset + info.frameLength)
            offset += info.frameLength
        }
        return frames
    }
}
