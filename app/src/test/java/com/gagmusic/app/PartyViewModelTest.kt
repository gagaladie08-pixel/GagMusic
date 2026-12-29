package com.gagmusic.app

import com.gagmusic.app.data.AudioPacket
import com.gagmusic.app.data.MemoryPartySettings
import com.gagmusic.app.data.NoNetworkPartyTransport
import com.gagmusic.app.data.PartyAudio
import com.gagmusic.app.data.PartyChatLine
import com.gagmusic.app.data.PartyEntry
import com.gagmusic.app.data.PartyEvent
import com.gagmusic.app.data.PartyFullException
import com.gagmusic.app.data.PartyMember
import com.gagmusic.app.data.PartyMessage
import com.gagmusic.app.data.PartyNotFoundException
import com.gagmusic.app.data.PartyRole
import com.gagmusic.app.data.PartyWrongPasswordException
import com.gagmusic.app.data.PlaybackInfo
import com.gagmusic.app.data.TrackInfo
import com.gagmusic.app.data.PartyTransport
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PartyViewModelTest {
    private val host = PartyMember("h1", "Awa", isHost = true)
    private val guest = PartyMember("g1", "Bob")

    private class FakeTransport(
        var created: Result<PartyEntry>,
        var joined: Result<PartyEntry>,
    ) : PartyTransport {
        val shared = MutableSharedFlow<PartyEvent>(replay = 8, onBufferOverflow = BufferOverflow.DROP_OLDEST)
        override val events: Flow<PartyEvent> = shared
        var joinCalls = 0
        var closed = 0
        var lastPassword: String? = null
        val tracks = mutableListOf<TrackInfo>()
        val playbacks = mutableListOf<PlaybackInfo>()
        val chats = mutableListOf<String>()
        val sent = mutableListOf<ByteArray>()
        var listener: ((AudioPacket) -> Unit)? = null
        override suspend fun create(name: String, password: String): Result<PartyEntry> { lastPassword = password; return created }
        override suspend fun join(code: String, name: String, password: String): Result<PartyEntry> { joinCalls++; lastPassword = password; return joined }
        override fun publishTrack(info: TrackInfo) { tracks += info }
        override fun publishPlayback(info: PlaybackInfo) { playbacks += info }
        override fun sendChat(text: String) { chats += text }
        override fun sendAudio(packet: ByteArray) { sent += packet }
        override fun setAudioListener(listener: ((AudioPacket) -> Unit)?) { this.listener = listener }
        override fun toLocalTime(serverTimeMs: Long): Long? = serverTimeMs - 1000
        override fun close() { closed++ }
    }

    private class FakeAudio : PartyAudio {
        var send: ((ByteArray) -> Unit)? = null
        var clock: ((Long) -> Long?)? = null
        val played = mutableListOf<AudioPacket>()
        var stops = 0
        override fun startSending(send: (ByteArray) -> Unit) { this.send = send }
        override fun startPlaying(toLocalMs: (Long) -> Long?) { clock = toLocalMs }
        override fun play(packet: AudioPacket) { played += packet }
        override fun stop() { stops++ }
        var rate = 0
        override fun setBitrate(bitrate: Int) { rate = bitrate }
        var silent = false
        override fun setMuted(muted: Boolean) { silent = muted }
    }

    private fun entry(role: PartyRole) = PartyEntry("ABC23", "me", if (role == PartyRole.HOST) listOf(host) else listOf(host, guest))

    private fun transport() = FakeTransport(Result.success(entry(PartyRole.HOST)), Result.success(entry(PartyRole.GUEST)))

    private fun viewModel(
        link: PartyTransport,
        audio: PartyAudio = FakeAudio(),
        settings: MemoryPartySettings = MemoryPartySettings(),
        now: Long = 100_000,
    ) = PartyViewModel(settings, { link }, audio, CoroutineScope(Dispatchers.Unconfined), { now })

    private fun track(title: String = "Titre", cover: ByteArray? = byteArrayOf(1, 2)) = TrackInfo("m1", title, "Artiste", 200_000, cover, "ligne", "")

    @Test fun withoutAnAddressTheSessionStaysOnThePhoneAndSaysSo() = runBlocking {
        val vm = PartyViewModel(MemoryPartySettings(), { NoNetworkPartyTransport() }, FakeAudio(), CoroutineScope(Dispatchers.Unconfined), { 100_000L })
        assertNull(vm.relayUrl.value)
        vm.createNow("Awa")
        val session = vm.state.value.session
        assertNotNull(session)
        assertEquals(PartyRole.HOST, session!!.role)
        assertEquals(5, session.code.length)
        vm.leave()
        vm.joinNow("abc23", "Awa")
        assertEquals(PartyMessage.UNREACHABLE, vm.state.value.message)
    }

    @Test fun onlyAGuestPausesAndOnlyForItself() = runBlocking {
        val hostAudio = FakeAudio()
        val hosting = viewModel(transport(), hostAudio)
        hosting.createNow("Awa")
        hosting.toggleGuestPause()
        assertEquals(false, hosting.guestPaused.value)

        val link = transport()
        val audio = FakeAudio()
        val vm = viewModel(link, audio)
        vm.joinNow("ABC23", "Bob")
        vm.toggleGuestPause()
        assertEquals(true, audio.silent)
        assertEquals(true, vm.guestPaused.value)
        assertTrue(link.playbacks.isEmpty())
        vm.leave()
        assertEquals(false, vm.guestPaused.value)
    }

    @Test fun aSecondCreateKeepsTheSameSession() = runBlocking {
        val vm = viewModel(transport())
        vm.createNow("Awa")
        val code = vm.state.value.session!!.code
        vm.createNow("Autre")
        assertEquals(code, vm.state.value.session!!.code)
    }

    @Test fun theHostStartsSendingAndWhatItEncodesReachesTheRelay() = runBlocking {
        val link = transport()
        val audio = FakeAudio()
        val vm = viewModel(link, audio)
        vm.createNow("Awa")
        assertEquals(PartyRole.HOST, vm.state.value.session!!.role)
        val packet = byteArrayOf(1, 2, 3)
        audio.send!!.invoke(packet)
        assertEquals(1, link.sent.size)
        assertArrayEquals(packet, link.sent[0])
        assertNull(audio.clock)
    }

    @Test fun aGuestPlaysWhatArrivesOnTheRelaysClock() = runBlocking {
        val link = transport()
        val audio = FakeAudio()
        val vm = viewModel(link, audio)
        vm.joinNow(" abc-23 ", "Bob")
        val session = vm.state.value.session
        assertEquals("ABC23", session!!.code)
        assertEquals(PartyRole.GUEST, session.role)
        assertEquals(2, session.members.size)
        assertEquals(5000L, audio.clock!!.invoke(6000))
        val packet = AudioPacket(1L, 0, byteArrayOf(9))
        link.listener!!.invoke(packet)
        assertEquals(listOf(packet), audio.played)
        assertNull(audio.send)
    }

    @Test fun anInvalidCodeIsRefusedWithoutAskingTheRelay() = runBlocking {
        val link = transport()
        val vm = viewModel(link)
        vm.joinNow("12", "Bob")
        assertEquals(PartyMessage.INVALID_CODE, vm.state.value.message)
        assertEquals(0, link.joinCalls)
    }

    @Test fun aFullOrUnknownSessionIsReportedPlainly() = runBlocking {
        val link = transport()
        val audio = FakeAudio()
        val vm = viewModel(link, audio)
        link.joined = Result.failure(PartyFullException())
        vm.joinNow("ABC23", "Bob")
        assertEquals(PartyMessage.SESSION_FULL, vm.state.value.message)
        link.joined = Result.failure(PartyNotFoundException())
        vm.joinNow("ABC23", "Bob")
        assertEquals(PartyMessage.NOT_FOUND, vm.state.value.message)
        assertNull(vm.state.value.session)
        assertNull(audio.clock)
        assertTrue(link.closed >= 2)
    }

    @Test fun theListOfPeopleFollowsTheRelay() = runBlocking {
        val link = transport()
        val vm = viewModel(link)
        vm.createNow("Awa")
        link.shared.tryEmit(PartyEvent.MembersChanged(listOf(host, guest, PartyMember("g2", "Cécile"))))
        assertEquals(3, vm.state.value.session!!.members.size)
    }

    @Test fun whenTheHostEndsTheSessionTheGuestIsToldAndTheSoundStops() = runBlocking {
        val link = transport()
        val audio = FakeAudio()
        val vm = viewModel(link, audio)
        vm.joinNow("ABC23", "Bob")
        link.shared.tryEmit(PartyEvent.Ended)
        assertNull(vm.state.value.session)
        assertEquals(PartyMessage.ENDED, vm.state.value.message)
        assertEquals(1, audio.stops)
        assertTrue(link.closed >= 1)
    }

    @Test fun aDroppedConnectionEndsTheSessionWithAnExplanation() = runBlocking {
        val link = transport()
        val vm = viewModel(link)
        vm.createNow("Awa")
        link.shared.tryEmit(PartyEvent.Lost)
        assertNull(vm.state.value.session)
        assertEquals(PartyMessage.CONNECTION_LOST, vm.state.value.message)
    }

    @Test fun leavingClosesTheLinkAndStopsTheSound() = runBlocking {
        val link = transport()
        val audio = FakeAudio()
        val vm = viewModel(link, audio)
        vm.createNow("Awa")
        vm.leave()
        assertNull(vm.state.value.session)
        assertNull(vm.state.value.message)
        assertEquals(1, audio.stops)
        assertEquals(1, link.closed)
    }

    @Test fun theRelayAddressIsCleanedSavedAndForgotten() {
        val settings = MemoryPartySettings()
        val vm = viewModel(transport(), settings = settings)
        assertTrue(vm.saveRelayUrl(" https://mon-relais.onrender.com/ "))
        assertEquals("wss://mon-relais.onrender.com", vm.relayUrl.value)
        assertEquals("wss://mon-relais.onrender.com", settings.relayUrl)
        assertFalse(vm.saveRelayUrl("ws://pas-securise"))
        assertEquals(PartyMessage.INVALID_SERVER, vm.state.value.message)
        assertEquals("wss://mon-relais.onrender.com", vm.relayUrl.value) // a bad entry changes nothing
        assertTrue(vm.saveRelayUrl("  "))
        assertNull(vm.relayUrl.value)
        assertNull(settings.relayUrl)
    }

    @Test fun theNameIsRememberedForNextTime() = runBlocking {
        val settings = MemoryPartySettings()
        val vm = viewModel(transport(), settings = settings)
        vm.createNow("  Awa ")
        assertEquals("Awa", settings.displayName)
        assertEquals("Awa", vm.savedName)
    }

    @Test fun thePasswordGoesToTheRelayButIsNeverKept() = runBlocking {
        val link = transport()
        val settings = MemoryPartySettings()
        val vm = viewModel(link, settings = settings)
        vm.createNow("Awa", "secret")
        assertEquals("secret", link.lastPassword)
        vm.leave()
        vm.joinNow("ABC23", "Bob", "autre")
        assertEquals("autre", link.lastPassword)
        assertNull(settings.relayUrl)
        assertEquals("Bob", settings.displayName)
    }

    @Test fun aWrongPasswordIsReported() = runBlocking {
        val link = transport()
        link.joined = Result.failure(PartyWrongPasswordException())
        val vm = viewModel(link)
        vm.joinNow("ABC23", "Bob", "faux")
        assertEquals(PartyMessage.WRONG_PASSWORD, vm.state.value.message)
        assertNull(vm.state.value.session)
    }

    @Test fun theHostWaitsInTheLobbyUntilTheFirstGuestThenKeepsThePlayer() = runBlocking {
        val link = transport()
        val vm = viewModel(link)
        vm.createNow("Awa")
        assertFalse(vm.state.value.live)
        link.shared.tryEmit(PartyEvent.MembersChanged(listOf(host, guest)))
        assertTrue(vm.state.value.live)
        link.shared.tryEmit(PartyEvent.MembersChanged(listOf(host)))
        assertTrue(vm.state.value.live) // everyone left: the player stays, the host is not thrown back to a waiting page
    }

    @Test fun aGuestIsInThePlayerAtOnce() = runBlocking {
        val vm = viewModel(transport())
        vm.joinNow("ABC23", "Bob")
        assertTrue(vm.state.value.live)
    }

    @Test fun onlyTheHostPublishesWhatIsPlaying() = runBlocking {
        val link = transport()
        val vm = viewModel(link)
        vm.publishTrack(track())                  // no session yet
        vm.createNow("Awa")
        vm.publishTrack(track())
        vm.publishPlayback(PlaybackInfo(true, 1000, 200_000))
        assertEquals(1, link.tracks.size)
        assertEquals(1, link.playbacks.size)
        vm.leave()
        vm.joinNow("ABC23", "Bob")
        vm.publishTrack(track())                  // a guest never decides what is played
        assertEquals(1, link.tracks.size)
    }

    @Test fun aGuestSeesTheHostsSongAtTheMomentItsSoundArrives() = runBlocking {
        val link = transport()
        val vm = viewModel(link, now = 100_000)
        vm.joinNow("ABC23", "Bob")
        // Heard by the relay at 97 000 -> 96 000 on this phone -> played at 100 000, which is now.
        link.shared.tryEmit(PartyEvent.TrackChanged(97_000, track("Hello")))
        assertEquals("Hello", vm.guestNow.value.track?.title)
        assertEquals(200_000L, vm.guestNow.value.durationMs)
        link.shared.tryEmit(PartyEvent.PlaybackChanged(97_000, PlaybackInfo(true, 5_000, 200_000)))
        assertTrue(vm.guestNow.value.playing)
        assertEquals(7_000L, vm.guestNow.value.positionAt(102_000))
    }

    @Test fun anOldChangeAppliesAtOnceAndTheTimelineStaysRight() = runBlocking {
        val link = transport()
        val vm = viewModel(link, now = 100_000)
        vm.joinNow("ABC23", "Bob")
        link.shared.tryEmit(PartyEvent.TrackChanged(1_000, track("Ancien")))
        link.shared.tryEmit(PartyEvent.PlaybackChanged(1_000, PlaybackInfo(true, 5_000, 200_000)))
        assertEquals("Ancien", vm.guestNow.value.track?.title)
        // Anchored in the past: the position keeps counting from there instead of starting again at 5 s.
        assertEquals(5_000L + (100_000 - 4_000), vm.guestNow.value.positionAt(100_000))
    }

    @Test fun endingTheSessionClearsWhatTheGuestSaw() = runBlocking {
        val link = transport()
        val vm = viewModel(link, now = 100_000)
        vm.joinNow("ABC23", "Bob")
        link.shared.tryEmit(PartyEvent.TrackChanged(97_000, track()))
        link.shared.tryEmit(PartyEvent.Ended)
        assertNull(vm.guestNow.value.track)
    }

    private fun line(number: Int, from: String = "h1", name: String = "Awa", text: String = "Salut") = PartyChatLine(number, from, name, text, 1_000L + number)

    @Test fun aMessageIsCleanedBeforeItIsSent() = runBlocking {
        val link = transport()
        val vm = viewModel(link)
        vm.joinNow("ABC23", "Bob")
        assertTrue(vm.sendChat("  Salut   à \n tous  "))
        assertEquals(listOf("Salut à tous"), link.chats)
    }

    @Test fun anEmptyMessageOrOneOutsideASessionIsNotSent() = runBlocking {
        val link = transport()
        val vm = viewModel(link)
        assertFalse(vm.sendChat("Bonjour"))
        vm.joinNow("ABC23", "Bob")
        assertFalse(vm.sendChat("   "))
        assertTrue(link.chats.isEmpty())
    }

    @Test fun aLongMessageIsCutToWhatTheRelayAccepts() = runBlocking {
        val link = transport()
        val vm = viewModel(link)
        vm.createNow("Awa")
        vm.sendChat("x".repeat(2_000))
        assertEquals(500, link.chats.single().length)
    }

    @Test fun receivedMessagesAreKeptInOrderAndTheHostSeesThemToo() = runBlocking {
        val link = transport()
        val vm = viewModel(link)
        vm.createNow("Awa")
        link.shared.tryEmit(PartyEvent.ChatReceived(line(0, "g1", "Bob", "Coucou")))
        link.shared.tryEmit(PartyEvent.ChatReceived(line(1, "h1", "Awa", "Salut")))
        assertEquals(listOf("Coucou", "Salut"), vm.chat.value.map { it.text })
        assertEquals("Bob", vm.chat.value.first().name)
    }

    @Test fun aReplayedMessageDoesNotAppearTwice() = runBlocking {
        val link = transport()
        val vm = viewModel(link)
        vm.joinNow("ABC23", "Bob")
        link.shared.tryEmit(PartyEvent.ChatReceived(line(3)))
        link.shared.tryEmit(PartyEvent.ChatReceived(line(3)))
        assertEquals(1, vm.chat.value.size)
    }

    @Test fun onlyTheLastHundredMessagesAreKept() = runBlocking {
        val link = transport()
        val vm = viewModel(link)
        vm.joinNow("ABC23", "Bob")
        repeat(130) { link.shared.tryEmit(PartyEvent.ChatReceived(line(it, text = "m$it"))) }
        assertEquals(100, vm.chat.value.size)
        assertEquals("m30", vm.chat.value.first().text)
        assertEquals("m129", vm.chat.value.last().text)
    }

    @Test fun theChatIsEmptiedWhenTheSessionEnds() = runBlocking {
        val link = transport()
        val vm = viewModel(link)
        vm.joinNow("ABC23", "Bob")
        link.shared.tryEmit(PartyEvent.ChatReceived(line(0)))
        vm.leave()
        assertTrue(vm.chat.value.isEmpty())
    }

    @Test fun theSessionKnowsWhichPersonIsMe() = runBlocking {
        val link = transport()
        val vm = viewModel(link)
        vm.joinNow("ABC23", "Bob")
        assertEquals("me", vm.state.value.session?.selfId)
    }

    private class FakeVoice : com.gagmusic.app.data.PartyVoice {
        val heard = mutableListOf<Int>()
        var done: (() -> Unit)? = null
        override fun startRecording(onLimit: () -> Unit) = true
        override fun stopRecording(): Pair<ByteArray, Long> = byteArrayOf(7) to 2_000L
        override fun cancelRecording() = Unit
        override fun play(sound: ByteArray, onDone: () -> Unit) { heard += sound[0].toInt(); done = onDone }
        override fun stopPlaying() = Unit
    }

    private fun voiceLine(number: Int, from: String = "h1", old: Boolean = false) =
        PartyEvent.ChatReceived(PartyChatLine(number, from, "Awa", "", 0, byteArrayOf(number.toByte()), 2_000, old))

    @Test fun voiceMessagesAreHeardOneAfterTheOtherButNeverOnesOwnOrOldOnes() = runBlocking {
        val link = transport()
        val voice = FakeVoice()
        val vm = PartyViewModel(MemoryPartySettings(), { link }, FakeAudio(), CoroutineScope(Dispatchers.Unconfined), { 100_000L }, voice = voice)
        vm.joinNow("ABC23", "Bob")
        link.shared.emit(voiceLine(1, old = true))
        link.shared.emit(voiceLine(2, from = "me"))
        link.shared.emit(voiceLine(3))
        link.shared.emit(voiceLine(4))
        assertEquals(listOf(3), voice.heard)
        voice.done!!.invoke()
        assertEquals(listOf(3, 4), voice.heard)
        voice.done!!.invoke()
        vm.setVoiceAutoPlay(false)
        link.shared.emit(voiceLine(5))
        assertEquals(listOf(3, 4), voice.heard)
    }

    @Test fun theHostSendsAt128UnlessItChooses256() = runBlocking {
        val audio = FakeAudio()
        val vm = viewModel(transport(), audio)
        vm.createNow("Awa")
        assertEquals(128_000, audio.rate)
        vm.setBitrate(256_000)
        assertEquals(256_000, audio.rate)
        vm.setBitrate(999)
        assertEquals(256_000, vm.bitrate.value)
    }

    @Test fun aNewSongIsSentWithoutAnyScreen() = runBlocking {
        val link = transport()
        val vm = viewModel(link)
        val songs = kotlinx.coroutines.flow.MutableStateFlow<HostSong?>(HostSong("1", "Un", "A", 1_000, null, "", "", true))
        vm.followHost(songs) { PlaybackInfo(true, 0, 1_000) }
        vm.createNow("Awa")
        songs.value = HostSong("2", "Deux", "A", 1_000, null, "", "", true)
        assertEquals(listOf("Un", "Deux"), link.tracks.map { it.title })
        vm.leave()
    }

    @Test fun aNetworkCutKeepsTheSessionAndRestartsTheGuestSound() = runBlocking {
        val link = transport()
        val audio = FakeAudio()
        val vm = viewModel(link, audio)
        vm.joinNow("ABC23", "Bob")
        link.shared.emit(PartyEvent.Reconnecting)
        assertTrue(vm.state.value.reconnecting)
        assertNotNull(vm.state.value.session)
        assertFalse(vm.sendChat("allô"))
        audio.clock = null
        link.shared.emit(PartyEvent.Reconnected(listOf(host, guest)))
        assertFalse(vm.state.value.reconnecting)
        assertNotNull(audio.clock)
        vm.leave()
    }

    @Test fun aGuestIsToldWhenTheHostIsCutAndItsSoundRestartsAfter() = runBlocking {
        val link = transport()
        val audio = FakeAudio()
        val vm = viewModel(link, audio)
        vm.joinNow("ABC23", "Bob")
        link.shared.emit(PartyEvent.HostAway(true))
        assertTrue(vm.state.value.hostAway)
        audio.clock = null
        link.shared.emit(PartyEvent.HostAway(false))
        assertFalse(vm.state.value.hostAway)
        assertNotNull(audio.clock)
        vm.leave()
    }

    @Test fun aGuestGetsASummaryWhenTheHostEndsTheSession() = runBlocking {
        val link = transport()
        val vm = viewModel(link)
        vm.joinNow("ABC23", "Bob")
        link.shared.emit(PartyEvent.TrackChanged(0, track("Un")))
        link.shared.emit(PartyEvent.Ended)
        assertEquals("1 morceau, moins d’une minute ensemble", vm.state.value.summary?.sentence())
    }
}
