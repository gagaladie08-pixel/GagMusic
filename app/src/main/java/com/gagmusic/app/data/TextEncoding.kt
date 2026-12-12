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

    /**
     * Text that looks mis-decoded and that [repair] cannot fix on its own.
     *
     * `DestinÃŠe` is the case: the writer's `É` became `Ã` plus `Š`, and `ÃŠ` is not a valid
     * UTF-8 sequence, so no structural rule can say what was meant. Half of the pair is still a
     * signature, though, and a reader can see it. So every string is listed whose bytes, read
     * back as UTF-8, would have been a letter.
     */
    fun suspect(value: String): Boolean = suggestion(value) != value

    /**
     * What the string most likely said, as a proposal the reader confirms or rewrites.
     *
     * [repair] answers first when the structure is sound. Otherwise the pairs with a single
     * reading are translated — `Ã©` is always `é`, `â€™` is always `’` — and a `Ã` followed by
     * a byte that is not a valid UTF-8 continuation is completed the only way French allows:
     * `ÃŠ` was `É`, because `Å` and `È` are written `Ã…` and `Ãˆ` by the same mistake.
     */
    fun suggestion(value: String): String {
        // The table comes first, and this is not a detail. `ÃŠ` *is* a valid UTF-8 sequence: its
        // bytes are C3 8A, which read as UTF-8 give `Ê`. So a structural repair cannot see that
        // anything is wrong — it produces a wrong accent that looks like a real answer. The true
        // pair came from C3 89, `Ã` + `Š`, and only the table knows that `É` was meant.
        var replaced = false
        val builder = StringBuilder()
        var index = 0
        while (index < value.length) {
            val fixed = doubles.firstOrNull { (broken, _) -> value.startsWith(broken, index) }
            if (fixed != null) { builder.append(fixed.second); index += fixed.first.length; replaced = true }
            else { builder.append(value[index]); index++ }
        }
        if (replaced) return builder.toString()
        return repair(value)
    }

    /**
     * The pairs, longest first.
     *
     * `ÃŠ` sits here although its second byte is not a valid UTF-8 continuation: that is exactly
     * why [repair] refuses it, and exactly why `É` is the only reading French allows — `Å` and
     * `È` are written `Ã…` and `Ãˆ` by the same mistake.
     */
    private val doubles = listOf(
        "â€\u009d" to "”", "â€œ" to "“", "â€˜" to "‘", "â€™" to "’", "â€“" to "–", "â€”" to "—",
        "ÃŠ" to "É", "Ã‰" to "É", "Ã©" to "é", "Ã¨" to "è", "Ãª" to "ê", "Ã«" to "ë",
        "Ã®" to "î", "Ã¯" to "ï", "Ã´" to "ô", "Ã¹" to "ù", "Ã»" to "û", "Ã§" to "ç",
        "Ã " to "à", "Ã¢" to "â", "Ã—" to "×", "Å“" to "œ", "Å’" to "Œ",
    )
}
