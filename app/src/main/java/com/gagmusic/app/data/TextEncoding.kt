package com.gagmusic.app.data

import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction

/**
 * Repairs text that was UTF-8 but got decoded as Windows-1252/ISO-8859-1.
 *
 * Real tags do this all the time: a file declares ID3 encoding 0 (Latin-1) while the
 * bytes are UTF-8, so `Beyoncé` arrives as `BeyoncÃ©` and `J’ai vu` as `Jâ€™ai vu`.
 * Nothing here ever writes to the audio file; the repaired text only lives in memory
 * and in GagMusic's own index.
 *
 * The rule is structural rather than a list of known broken sequences: if a one-byte
 * re-encoding of the string is *valid UTF-8* and contains multi-byte sequences, then
 * the string was UTF-8 read with the wrong decoder. A genuinely accented string such
 * as `Beyoncé` produces a lone `0xE9`, which is not valid UTF-8, so it is left alone.
 */
object TextEncoding {
    private val oneByteDecoders: List<Charset> = listOfNotNull(
        runCatching { Charset.forName("windows-1252") }.getOrNull(),
        Charsets.ISO_8859_1,
    )

    private fun isStrictUtf8(bytes: ByteArray): Boolean = try {
        Charsets.UTF_8.newDecoder()
            .onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT)
            .decode(ByteBuffer.wrap(bytes))
        true
    } catch (_: CharacterCodingException) {
        false
    }

    fun repair(value: String): String {
        if (value.isEmpty() || value.all { it.code < 0x80 }) return value
        for (charset in oneByteDecoders) {
            // A lossy encode would replace characters with '?', silently destroying the
            // text; only a byte-exact round trip is a trustworthy candidate.
            val bytes = runCatching { value.toByteArray(charset) }.getOrNull() ?: continue
            if (String(bytes, charset) != value) continue
            if (bytes.none { it < 0 }) continue
            if (!isStrictUtf8(bytes)) continue
            val decoded = String(bytes, Charsets.UTF_8)
            if (decoded == value || decoded.contains('\uFFFD')) continue
            return decoded
        }
        return value
    }
}
