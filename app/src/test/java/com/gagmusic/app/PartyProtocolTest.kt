package com.gagmusic.app

import com.gagmusic.app.data.ClockSync
import com.gagmusic.app.data.PartyFullException
import com.gagmusic.app.data.PartyInvalidCodeException
import com.gagmusic.app.data.PartyMember
import com.gagmusic.app.data.PartyNotFoundException
import com.gagmusic.app.data.PartyProtocol
import com.gagmusic.app.data.PartyUnreachableException
import com.gagmusic.app.data.RelayMessage
import com.gagmusic.app.data.RelayUrl
import org.json.JSONObject
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer

class PartyProtocolTest {
    @Test fun theMessagesTheAppSendsAreWhatTheRelayExpects() {
        val create = JSONObject(PartyProtocol.create("Awa"))
        assertEquals("create", create.getString("t"))
        assertEquals("Awa", create.getString("name"))
        val join = JSONObject(PartyProtocol.join("ABC23", "Bob"))
        assertEquals("join", join.getString("t"))
        assertEquals("ABC23", join.getString("code"))
        assertEquals(42L, JSONObject(PartyProtocol.ping(42)).getLong("c"))
    }

    @Test fun aCreatedSessionIsRead() {
        val message = PartyProtocol.parse("""{"t":"created","code":"ABC23","id":"x1","members":[{"id":"x1","name":"Awa","isHost":true}]}""")
        assertEquals(RelayMessage.Created("ABC23", "x1", listOf(PartyMember("x1", "Awa", true))), message)
    }

    @Test fun aJoinedSessionAndItsPeopleAreRead() {
        val message = PartyProtocol.parse("""{"t":"joined","code":"ABC23","id":"g1","members":[{"id":"h","name":"Awa","isHost":true},{"id":"g1","name":"Bob","isHost":false}]}""")
        assertEquals(RelayMessage.Joined("ABC23", "g1", listOf(PartyMember("h", "Awa", true), PartyMember("g1", "Bob", false))), message)
    }

    @Test fun membersEndedPongAndErrorAreRead() {
        assertEquals(RelayMessage.Members(listOf(PartyMember("a", "A", true))), PartyProtocol.parse("""{"t":"members","members":[{"id":"a","name":"A","isHost":true}]}"""))
        assertEquals(RelayMessage.Ended, PartyProtocol.parse("""{"t":"ended"}"""))
        assertEquals(RelayMessage.Pong(42, 1_700_000_000_123), PartyProtocol.parse("""{"t":"pong","c":42,"s":1700000000123}"""))
        assertEquals(RelayMessage.Error("full"), PartyProtocol.parse("""{"t":"error","reason":"full"}"""))
    }

    @Test fun anythingUnexpectedIsIgnoredNotFatal() {
        assertNull(PartyProtocol.parse("pas du json"))
        assertNull(PartyProtocol.parse("""{"t":"inconnu"}"""))
        assertNull(PartyProtocol.parse("""{"t":"created"}"""))
        assertNull(PartyProtocol.parse(""))
    }

    @Test fun anAudioPacketIsSplitIntoItsDateItsNumberAndItsFrames() {
        val frames = byteArrayOf(0x11, 0x22, 0x33)
        val data = ByteBuffer.allocate(12 + frames.size).putLong(1_700_000_000_456).putInt(7).put(frames).array()
        val packet = PartyProtocol.parseAudio(data)
        assertNotNull(packet)
        assertEquals(1_700_000_000_456, packet!!.serverTimeMs)
        assertEquals(7, packet.sequence)
        assertArrayEquals(frames, packet.frames)
    }

    @Test fun aPacketWithoutSoundIsRefused() {
        assertNull(PartyProtocol.parseAudio(ByteArray(12)))
        assertNull(PartyProtocol.parseAudio(ByteArray(3)))
    }

    @Test fun eachRefusalBecomesTheRightFailure() {
        assertTrue(PartyProtocol.failureFor("full") is PartyFullException)
        assertTrue(PartyProtocol.failureFor("not_found") is PartyNotFoundException)
        assertTrue(PartyProtocol.failureFor("bad_code") is PartyInvalidCodeException)
        assertTrue(PartyProtocol.failureFor("busy") is PartyUnreachableException)
        assertTrue(PartyProtocol.failureFor("unreachable") is PartyUnreachableException)
    }

    @Test fun theClockIsUnknownUntilTheFirstReply() {
        val clock = ClockSync()
        assertFalse(clock.ready)
        assertNull(clock.toLocal(1000))
    }

    @Test fun theOffsetIsTakenAtTheMiddleOfTheRoundTrip() {
        val clock = ClockSync()
        clock.addSample(sentMs = 1000, receivedMs = 1100, serverMs = 5050) // the relay read 5050 when this phone read 1050
        assertTrue(clock.ready)
        assertEquals(2000L, clock.toLocal(6000))
    }

    @Test fun theFastestRoundTripWinsAndSlowOnesAreIgnored() {
        val clock = ClockSync()
        clock.addSample(1000, 1100, 5050)
        clock.addSample(2000, 2300, 9999)  // slower: less trustworthy, ignored
        assertEquals(2000L, clock.toLocal(6000))
        clock.addSample(3000, 3020, 7020)  // faster: replaces the estimate
        assertEquals(3010L, clock.toLocal(7020))
    }

    @Test fun aReplyThatArrivesBeforeItWasSentIsIgnored() {
        val clock = ClockSync()
        clock.addSample(2000, 1000, 5000)
        assertFalse(clock.ready)
    }

    @Test fun aPastedAddressBecomesASecureOne() {
        assertEquals("wss://mon-relais.onrender.com", RelayUrl.normalize("mon-relais.onrender.com"))
        assertEquals("wss://mon-relais.onrender.com", RelayUrl.normalize(" https://mon-relais.onrender.com/ "))
        assertEquals("wss://Host.example:8443/chemin", RelayUrl.normalize("WSS://Host.example:8443/chemin"))
    }

    @Test fun anUnsecureOrMeaninglessAddressIsRefused() {
        for (bad in listOf("", "   ", "ws://relais.example", "http://relais.example", "ftp://relais.example", "wss://", "a b.com", "-mauvais.com", "relais..com")) {
            assertNull("«$bad» devrait être refusée", RelayUrl.normalize(bad))
        }
    }
}
