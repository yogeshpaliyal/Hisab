package com.yogeshpaliyal.hisab.core

import com.yogeshpaliyal.hisab.sync.PROTOCOL_VERSION
import com.yogeshpaliyal.hisab.sync.SyncMessage
import com.yogeshpaliyal.hisab.sync.SyncSession
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class GuestTest {
    /** Asha (A) on a trip with Ravi, who has no app yet. */
    private fun trip(clock: FakeClock = FakeClock()): Triple<Replica, Replica, String> {
        val a = device("A", clock)
        val r = device("R", clock)
        a.createGroup(GROUP, "Goa", "Asha")
        clock.millis += 1000
        val guest = a.addGuest("Ravi")
        clock.millis += 1000
        a.addExpense(expense("Hotel", 3000, "A", equal("A", guest))) // Ravi owes ₹1,500
        clock.millis += 1000
        a.addExpense(expense("Cab", 400, guest, equal("A", guest))) // Asha owes Ravi ₹200
        return Triple(a, r, guest)
    }

    @Test
    fun a_guest_counts_like_a_member() {
        val (a, _, guest) = trip()
        val s = a.state()
        assertTrue(s.members[guest]!!.isGuest)
        assertEquals("Ravi", s.nameOf(guest))
        assertEquals(-130_000L, s.balances[guest])
        assertEquals(130_000L, s.balances["A"])
    }

    @Test
    fun claiming_moves_everything_to_the_member_and_unclaiming_moves_it_back() {
        val clock = FakeClock()
        val (a, r, guest) = trip(clock)
        syncInMemory(a, r)
        clock.millis += 1000
        r.setMyName("Ravi K")
        clock.millis += 1000
        r.claimGuest(guest)
        syncInMemory(a, r)

        val s = a.state()
        assertEquals(s, r.state())
        assertNull(s.members[guest], "the guest isn't listed separately any more")
        assertEquals(-130_000L, s.balances["R"])
        assertNull(s.balances[guest])
        assertEquals("Ravi K", s.nameOf(guest), "old expenses show the member's name")
        assertEquals("R", s.resolved(s.expenses.first { it.data.description == "Cab" }.data).paidBy)
        assertEquals(guest, s.linkFor("R")?.guestId)
        val report = Reports.build(s, null, null)
        assertEquals(setOf("A", "R"), report.rows.map { it.memberId }.toSet())

        clock.millis += 1000
        a.unclaimGuest(guest)
        syncInMemory(a, r)
        val back = r.state()
        assertEquals(-130_000L, back.balances[guest])
        assertEquals(0L, back.balances["R"])
    }

    @Test
    fun two_offline_claims_of_one_guest_the_earlier_wins_everywhere() {
        val clock = FakeClock()
        val (a, r, guest) = trip(clock)
        val v = device("V", clock)
        syncInMemory(a, r); syncInMemory(a, v)
        r.setMyName("Ravi"); v.setMyName("Vikram")
        clock.millis += 1000
        r.claimGuest(guest) // earlier
        clock.millis += 1000
        v.claimGuest(guest) // later, offline
        syncInMemory(v, a); syncInMemory(r, a); syncInMemory(a, v)
        listOf(a, r, v).forEach { assertEquals("R", it.state().links[guest]?.memberId) }
        assertEquals(a.state(), v.state())
        assertEquals(0L, a.state().balances["V"])
    }

    @Test
    fun a_member_links_at_most_one_guest_and_removal_needs_no_references() {
        val (a, r, guest) = trip()
        val other = a.addGuest("Sam")
        syncInMemory(a, r)
        r.setMyName("Ravi")
        r.claimGuest(guest)
        assertFailsWith<IllegalArgumentException> { r.claimGuest(other) }
        assertFailsWith<IllegalArgumentException> { a.removeGuest(guest) }
        a.removeGuest(other)
        assertNull(a.state().members[other])
        assertEquals("Sam", a.state().everyone[other]?.name, "history still knows the name")
    }

    @Test
    fun rename_keeps_the_id_and_who_added_them() {
        val (a, _, guest) = trip()
        a.renameGuest(guest, "Ravi Kumar")
        val m = a.state().members[guest]!!
        assertEquals("Ravi Kumar", m.name)
        assertEquals("A", m.addedBy)
    }

    @Test
    fun an_older_app_is_told_apart_from_a_newer_one() {
        val a = device("A")
        a.createGroup(GROUP, "Flat", "Asha")
        val session = SyncSession(a, GROUP, a.deviceId)
        session.start()
        session.onMessage(SyncMessage.Hello(PROTOCOL_VERSION - 1, GROUP, "B", "Bala", emptyMap(), "B"))
        assertEquals(PROTOCOL_VERSION - 1, session.peerProtocol)
        assertEquals("Bala", session.peerName)
        assertNotNull(session.error)
    }
}
