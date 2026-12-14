package com.gagmusic.app

import com.gagmusic.app.data.PARTY_CODE_ALPHABET
import com.gagmusic.app.data.PARTY_CODE_LENGTH
import com.gagmusic.app.data.PARTY_MAX_MEMBERS
import com.gagmusic.app.data.PartyMember
import com.gagmusic.app.data.PartyRole
import com.gagmusic.app.data.PartyRules
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class PartyRulesTest {
    @Test fun aGeneratedCodeHasTheRightLengthAndOnlyUnambiguousCharacters() {
        repeat(200) { seed ->
            val code = PartyRules.generateCode(Random(seed))
            assertEquals(PARTY_CODE_LENGTH, code.length)
            assertTrue(code.all { it in PARTY_CODE_ALPHABET })
            assertTrue(PartyRules.isValidCode(code))
        }
    }

    @Test fun theAlphabetLeavesOutTheCharactersThatLookAlike() {
        assertTrue("IL01O".none { it in PARTY_CODE_ALPHABET })
    }

    @Test fun typedCodesAreComparableWhateverTheSpacingOrCase() {
        assertEquals("ABC23", PartyRules.normalizeCode(" abc-23 "))
        assertEquals("ABC23", PartyRules.normalizeCode("abc23xyz"))
    }

    @Test fun onlyAFiveCharacterCodeFromTheAlphabetIsValid() {
        assertTrue(PartyRules.isValidCode("ABC23"))
        assertFalse(PartyRules.isValidCode("ABC2"))
        assertFalse(PartyRules.isValidCode("ABC234"))
        assertFalse(PartyRules.isValidCode("ABC0O"))
        assertFalse(PartyRules.isValidCode(""))
    }

    @Test fun aBlankNameFallsBackAndALongNameIsCut() {
        assertEquals("Moi", PartyRules.cleanName("   "))
        assertEquals("Awa Traoré", PartyRules.cleanName("  Awa   Traoré "))
        assertEquals(24, PartyRules.cleanName("x".repeat(60)).length)
    }

    @Test fun theHostStartsAloneAndIsTheHost() {
        val session = PartyRules.hostSession("ABC23", "Awa")
        assertEquals(PartyRole.HOST, session.role)
        assertEquals(1, session.members.size)
        assertEquals("Awa", session.host?.name)
        assertFalse(session.isFull)
    }

    @Test fun theRoomClosesAtFivePeople() {
        var session = PartyRules.hostSession("ABC23", "Hôte")
        repeat(PARTY_MAX_MEMBERS - 1) { index ->
            session = PartyRules.withMember(session, PartyMember("g$index", "Invité $index"))!!
        }
        assertEquals(PARTY_MAX_MEMBERS, session.members.size)
        assertTrue(session.isFull)
        assertNull(PartyRules.withMember(session, PartyMember("late", "Trop tard")))
    }

    @Test fun theSamePersonCannotJoinTwice() {
        val session = PartyRules.hostSession("ABC23", "Hôte")
        val joined = PartyRules.withMember(session, PartyMember("g1", "Invité"))!!
        assertNull(PartyRules.withMember(joined, PartyMember("g1", "Invité")))
    }

    @Test fun leavingFreesASeat() {
        var session = PartyRules.hostSession("ABC23", "Hôte")
        repeat(PARTY_MAX_MEMBERS - 1) { session = PartyRules.withMember(session, PartyMember("g$it", "Invité $it"))!! }
        val after = PartyRules.withoutMember(session, "g0")
        assertFalse(after.isFull)
        assertNotNull(PartyRules.withMember(after, PartyMember("new", "Nouveau")))
    }

    @Test fun aMessageIsOneCleanLineCutAtFiveHundredCharacters() {
        assertEquals("Salut à tous", PartyRules.cleanChat("  Salut \n  à\ttous "))
        assertEquals("", PartyRules.cleanChat(" \n "))
        assertEquals(500, PartyRules.cleanChat("a".repeat(900)).length)
    }
}
