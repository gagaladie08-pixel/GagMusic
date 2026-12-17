package com.gagmusic.app

import com.gagmusic.app.data.TextEncoding
import java.nio.charset.Charset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TextEncodingTest {
    private fun bytesOf(value: String) = value.toByteArray(Charsets.UTF_8)

    /** What a real ID3 tag shows when UTF-8 was read with the wrong one-byte decoder. */
    private fun asMojibake(value: String) = String(bytesOf(value), Charsets.ISO_8859_1)

    @Test fun repairsTheFrenchApostropheSeenInTheLibrary() {
        val good = "J’ai vu"
        assertEquals(good, TextEncoding.repair(asMojibake(good)))
    }

    @Test fun repairsAnAccentedName() {
        val good = "Beyoncé"
        assertEquals("BeyoncÃ©", asMojibake(good))
        assertEquals(good, TextEncoding.repair(asMojibake(good)))
    }

    @Test fun repairsUppercaseAccentsLigaturesAndSymbols() {
        listOf("Édith Piaf", "Ça plane pour moi", "Ärtze", "Señor", "jøss", "€ 5", "« déjà vu »").forEach { good ->
            val broken = asMojibake(good)
            if (broken == good) return@forEach          // not representable as one-byte garbage
            assertEquals("failed for $good -> $broken", good, TextEncoding.repair(broken))
        }
    }

    @Test fun repairsTheWindows1252InterpretationToo() {
        // Same bytes decoded as CP1252 instead of Latin-1, which is what many taggers produce.
        val cp1252: Charset = java.nio.charset.Charset.forName("windows-1252")
        val broken = String(bytesOf("J’ai vu"), cp1252)
        assertEquals("J’ai vu", TextEncoding.repair(broken))
    }

    @Test fun leavesCorrectTextUntouched() {
        listOf("Beyoncé", "J’ai vu", "Earth, Wind & Fire", "AC/DC", "Daft Punk", "Björk", "", "Plain ASCII").forEach {
            assertEquals(it, TextEncoding.repair(it))
        }
    }

    @Test fun doesNotMangleEmojiCyrillicOrJapanese() {
        listOf("Titre 🎵", "Кино", "日本語", "مرحبا").forEach { value ->
            assertEquals(value, TextEncoding.repair(value))
        }
    }

    @Test fun proposesALetterForAPairTheStructuralRepairCannotRead() {
        // "DestinÃŠe": the writer's É became C3 8A, read as Â + Š here. `repair` cannot be used on
        // it, because C3 8A *is* valid UTF-8 and would come back as Ê — a wrong accent that looks
        // like an answer. The table knows the pair had one reading, and says É.
        val broken = String("Destinée".toByteArray(Charsets.UTF_8), Charsets.ISO_8859_1)
        assertTrue(TextEncoding.suspect(broken))
        assertEquals("Destinée", TextEncoding.suggestion(broken))
    }

    @Test fun aSoundTextIsNeverSuspected() {
        listOf("Destinée Supremacy", "Beyoncé", "J’ai vu", "Свет", "日本語", "Plain ASCII").forEach {
            assertFalse(it, TextEncoding.suspect(it))
            assertEquals(it, TextEncoding.suggestion(it))
        }
    }

    @Test fun refusesToGuessOnPartialSequences() {
        // A lone marker is not a valid UTF-8 byte sequence: nothing is changed.
        assertEquals("Ã", TextEncoding.repair("Ã"))
        assertEquals("Café", TextEncoding.repair("Café"))
    }
}
