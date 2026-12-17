package com.gagmusic.app

import com.gagmusic.app.data.ClockSync
import com.gagmusic.app.data.PartyFullException
import com.gagmusic.app.data.PartyInvalidCodeException
import com.gagmusic.app.data.PartyMember
import com.gagmusic.app.data.PartyNotFoundException
import com.gagmusic.app.data.PartyProtocol
import com.gagmusic.app.data.GuestNow
import com.gagmusic.app.data.PartyChatLine
import com.gagmusic.app.data.PartyUnreachableException
import com.gagmusic.app.data.PartyWrongPasswordException
import com.gagmusic.app.data.PlaybackInfo
import com.gagmusic.app.data.TrackInfo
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

    @Test fun aWrittenMessageIsSentAsTextOnly() {
        val json = JSONObject(PartyProtocol.chat("Salut \"toi\""))
        assertEquals("chat", json.getString("t"))
        assertEquals("Salut \"toi\"", json.getString("text"))
        assertEquals(2, json.length())
    }

    @Test fun aReceivedMessageCarriesTheRelaysNameAndNumber() {
        assertEquals(
            RelayMessage.Chat(PartyChatLine(4, "g1", "Bob", "Coucou", 1_700_000_000_000)),
            PartyProtocol.parse("""{"t":"chat","n":4,"from":"g1","name":"Bob","text":"Coucou","s":1700000000000}"""),
        )
        assertNull(PartyProtocol.parse("""{"t":"chat","n":4}"""))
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

    @Test fun aPasswordIsSentOnlyWhenThereIsOne() {
        assertFalse(JSONObject(PartyProtocol.create("Awa")).has("password"))
        assertEquals("secret", JSONObject(PartyProtocol.create("Awa", "secret")).getString("password"))
        assertFalse(JSONObject(PartyProtocol.join("ABC23", "Bob")).has("password"))
        assertEquals("secret", JSONObject(PartyProtocol.join("ABC23", "Bob", "secret")).getString("password"))
    }

    @Test fun aWrongPasswordBecomesItsOwnFailure() {
        assertTrue(PartyProtocol.failureFor("wrong_password") is PartyWrongPasswordException)
    }

    private fun relayed(json: String, serverMs: Long) = JSONObject(json).put("s", serverMs).toString()

    @Test fun aTrackSurvivesTheTripWithItsCoverAndLyrics() {
        val cover = byteArrayOf(0, 1, 2, 127, -128, -1)
        val info = TrackInfo("m1", "Titre", "Artiste", 215_000, cover, "ligne 1\nligne 2", "0:1000")
        val message = PartyProtocol.parse(relayed(PartyProtocol.track(info), 1_700_000_000_000)) as RelayMessage.Track
        assertEquals(1_700_000_000_000, message.serverTimeMs)
        assertEquals("Titre", message.info.title)
        assertEquals("Artiste", message.info.artist)
        assertEquals(215_000L, message.info.durationMs)
        assertEquals("ligne 1\nligne 2", message.info.lyrics)
        assertEquals("0:1000", message.info.timing)
        assertArrayEquals(cover, message.info.cover)
    }

    @Test fun aTrackWithoutAnUsableCoverStillArrives() {
        val none = PartyProtocol.parse(relayed(PartyProtocol.track(TrackInfo("m", "T", "A", 1, null, "", "")), 5)) as RelayMessage.Track
        assertNull(none.info.cover)
        val broken = PartyProtocol.parse("""{"t":"track","s":5,"title":"T","cover":"%%pas du base64%%"}""") as RelayMessage.Track
        assertNull(broken.info.cover)
        assertEquals("T", broken.info.title)
    }

    @Test fun thePlayerStateSurvivesTheTrip() {
        val message = PartyProtocol.parse(relayed(PartyProtocol.playback(PlaybackInfo(true, 12_345, 215_000)), 42)) as RelayMessage.Playback
        assertEquals(42L, message.serverTimeMs)
        assertEquals(PlaybackInfo(true, 12_345, 215_000), message.info)
    }

    @Test fun aGuestsPositionAdvancesOnlyWhilePlaying() {
        val playing = GuestNow(playing = true, positionMs = 5_000, anchorLocalMs = 1_000, durationMs = 200_000)
        assertEquals(7_500L, playing.positionAt(3_500))
        assertEquals(5_000L, playing.copy(playing = false).positionAt(3_500))
    }

    @Test fun aGuestsPositionStaysInsideTheSong() {
        val song = GuestNow(playing = true, positionMs = 199_000, anchorLocalMs = 0, durationMs = 200_000)
        assertEquals(200_000L, song.positionAt(10_000))
        assertEquals(0L, GuestNow(playing = true, positionMs = 0, anchorLocalMs = 5_000, durationMs = 200_000).positionAt(1_000))
    }
}
