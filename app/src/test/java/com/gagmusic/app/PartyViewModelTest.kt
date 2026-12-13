package com.gagmusic.app

import com.gagmusic.app.data.AudioPacket
import com.gagmusic.app.data.MemoryPartySettings
import com.gagmusic.app.data.NoNetworkPartyTransport
import com.gagmusic.app.data.PartyAudio
import com.gagmusic.app.data.PartyEntry
import com.gagmusic.app.data.PartyEvent
import com.gagmusic.app.data.PartyFullException
import com.gagmusic.app.data.PartyMember
import com.gagmusic.app.data.PartyMessage
import com.gagmusic.app.data.PartyNotFoundException
import com.gagmusic.app.data.PartyRole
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
        val sent = mutableListOf<ByteArray>()
        var listener: ((AudioPacket) -> Unit)? = null
        override suspend fun create(name: String) = created
        override suspend fun join(code: String, name: String): Result<PartyEntry> { joinCalls++; return joined }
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
    }

    private fun entry(role: PartyRole) = PartyEntry("ABC23", "me", if (role == PartyRole.HOST) listOf(host) else listOf(host, guest))

    private fun transport() = FakeTransport(Result.success(entry(PartyRole.HOST)), Result.success(entry(PartyRole.GUEST)))

    private fun viewModel(
        link: PartyTransport,
        audio: PartyAudio = FakeAudio(),
        settings: MemoryPartySettings = MemoryPartySettings(),
    ) = PartyViewModel(settings, { link }, audio, CoroutineScope(Dispatchers.Unconfined))

    @Test fun withoutAnAddressTheSessionStaysOnThePhoneAndSaysSo() = runBlocking {
        val vm = PartyViewModel(MemoryPartySettings(), { NoNetworkPartyTransport() }, FakeAudio(), CoroutineScope(Dispatchers.Unconfined))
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
}
