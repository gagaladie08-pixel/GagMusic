package com.gagmusic.app

import com.gagmusic.app.data.NoNetworkPartyTransport
import com.gagmusic.app.data.PartyFullException
import com.gagmusic.app.data.PartyMember
import com.gagmusic.app.data.PartyMessage
import com.gagmusic.app.data.PartyRole
import com.gagmusic.app.data.PartyTransport
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PartyViewModelTest {
    private class FakeTransport(private val result: Result<List<PartyMember>>) : PartyTransport {
        var closed = 0
        override val isConnected = true
        override suspend fun join(code: String, name: String) = result
        override fun close() { closed++ }
    }

    @Test fun nothingIsPretendedWhileNoRealLinkExists() {
        val vm = PartyViewModel(NoNetworkPartyTransport())
        assertFalse(vm.isNetworkReady)
    }

    @Test fun creatingASessionMakesYouTheHostWithACode() {
        val vm = PartyViewModel(NoNetworkPartyTransport())
        vm.create("Awa")
        val session = vm.state.value.session
        assertNotNull(session)
        assertEquals(PartyRole.HOST, session!!.role)
        assertEquals(5, session.code.length)
        assertEquals("Awa", session.host?.name)
    }

    @Test fun aSecondCreateKeepsTheSameSession() {
        val vm = PartyViewModel(NoNetworkPartyTransport())
        vm.create("Awa")
        val code = vm.state.value.session!!.code
        vm.create("Autre")
        assertEquals(code, vm.state.value.session!!.code)
    }

    @Test fun anInvalidCodeIsRefusedWithoutAskingTheNetwork() = runBlocking {
        val transport = FakeTransport(Result.success(emptyList()))
        val vm = PartyViewModel(transport)
        vm.joinNow("12", "Awa")
        assertEquals(PartyMessage.INVALID_CODE, vm.state.value.message)
        assertNull(vm.state.value.session)
    }

    @Test fun withoutANetworkJoiningFailsPlainlyInsteadOfPretending() = runBlocking {
        val vm = PartyViewModel(NoNetworkPartyTransport())
        vm.joinNow("abc23", "Awa")
        assertEquals(PartyMessage.UNREACHABLE, vm.state.value.message)
        assertNull(vm.state.value.session)
        assertFalse(vm.state.value.joining)
    }

    @Test fun aFullRoomIsReportedAsFull() = runBlocking {
        val vm = PartyViewModel(FakeTransport(Result.failure(PartyFullException())))
        vm.joinNow("ABC23", "Awa")
        assertEquals(PartyMessage.SESSION_FULL, vm.state.value.message)
    }

    @Test fun joiningSucceedsWhenTheTransportAnswers() = runBlocking {
        val members = listOf(PartyMember("host", "Hôte", isHost = true), PartyMember("me", "Awa"))
        val vm = PartyViewModel(FakeTransport(Result.success(members)))
        vm.joinNow(" abc-23 ", "Awa")
        val session = vm.state.value.session
        assertNotNull(session)
        assertEquals("ABC23", session!!.code)
        assertEquals(PartyRole.GUEST, session.role)
        assertEquals(2, session.members.size)
    }

    @Test fun leavingClosesTheLinkAndClearsTheSession() {
        val transport = FakeTransport(Result.success(emptyList()))
        val vm = PartyViewModel(transport)
        vm.create("Awa")
        vm.leave()
        assertNull(vm.state.value.session)
        assertTrue(transport.closed >= 1)
    }
}
