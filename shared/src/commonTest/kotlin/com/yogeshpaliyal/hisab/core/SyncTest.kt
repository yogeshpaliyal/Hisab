package com.yogeshpaliyal.hisab.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SyncTest {

    private fun threeRoommates(): Triple<Replica, Replica, Replica> {
        val a = device("A"); val b = device("B"); val c = device("C")
        a.createGroup(GROUP, "Flat 302", "Asha")
        syncInMemory(a, b); b.setMyName("Bala")
        syncInMemory(b, c); c.setMyName("Chetan")
        syncInMemory(a, c); syncInMemory(a, b); syncInMemory(b, c)
        return Triple(a, b, c)
    }

    @Test
    fun changes_from_A_reach_C_through_B_without_A_and_C_meeting() {
        val a = device("A"); val b = device("B"); val c = device("C")
        a.createGroup(GROUP, "Flat", "Asha")
        a.addExpense(expense("Groceries", 300, "A", equal("A", "B", "C")))

        syncInMemory(a, b)          // A meets B
        // A leaves. B meets C:
        val (fromB, _) = syncInMemory(b, c)

        assertEquals(3, fromB.sentCount, "B forwards A's 3 events (group, member, expense)")
        assertEquals(1, c.state().expenses.size)
        assertEquals("Groceries", c.state().expenses.single().data.description)
        assertEquals("A", c.state().expenses.single().createdBy)
        assertEquals(a.state(), c.state())
    }

    @Test
    fun syncing_again_sends_nothing() {
        val (a, b, _) = threeRoommates()
        val (sa, sb) = syncInMemory(a, b)
        assertEquals(0, sa.sentCount)
        assertEquals(0, sb.sentCount)
    }

    @Test
    fun everyone_converges_no_matter_who_meets_whom() {
        val (a, b, c) = threeRoommates()
        a.addExpense(expense("Rent", 30000, "A", equal("A", "B", "C")))
        b.addExpense(expense("Wifi", 999, "B", equal("A", "B", "C")))
        c.addExpense(expense("Gas", 1100, "C", equal("A", "C")))

        syncInMemory(c, a)
        syncInMemory(a, b)
        syncInMemory(b, c)

        assertEquals(a.state(), b.state())
        assertEquals(b.state(), c.state())
        assertEquals(0L, a.state().balances.values.sum())
        assertEquals(3, a.state().expenses.size)
    }

    @Test
    fun concurrent_edits_resolve_the_same_way_everywhere() {
        val clockA = FakeClock(); val clockC = FakeClock()
        val a = device("A", clockA); val c = device("C", clockC)
        a.createGroup(GROUP, "Flat", "Asha")
        val id = a.addExpense(expense("Dinner", 900, "A", equal("A", "C")))
        syncInMemory(a, c)

        // Both edit offline; C edits later in wall-clock time.
        clockA.millis += 1_000; a.editExpense(id, expense("Dinner (A)", 1000, "A", equal("A", "C")))
        clockC.millis += 5_000; c.editExpense(id, expense("Dinner (C)", 1200, "A", equal("A", "C")))
        syncInMemory(a, c)

        assertEquals(a.state(), c.state())
        assertEquals("Dinner (C)", a.state().expenses.single().data.description)
        assertEquals("C", a.state().expenses.single().lastEditedBy)
    }

    @Test
    fun edit_after_seeing_an_event_wins_even_with_a_wrong_clock() {
        val clockA = FakeClock(10_000_000)
        val clockB = FakeClock(1_000)            // B's phone clock is way behind
        val a = device("A", clockA); val b = device("B", clockB)
        a.createGroup(GROUP, "Flat", "Asha")
        val id = a.addExpense(expense("Milk", 60, "A", equal("A", "B")))
        a.editExpense(id, expense("Milk", 70, "A", equal("A", "B")))
        syncInMemory(a, b)

        b.editExpense(id, expense("Milk", 80, "A", equal("A", "B"))) // made after seeing A's edit
        syncInMemory(a, b)

        assertEquals(8000L, a.state().expenses.single().data.amount)
        assertEquals(a.state(), b.state())
    }

    @Test
    fun delete_survives_a_concurrent_edit() {
        val clockA = FakeClock(); val clockB = FakeClock()
        val a = device("A", clockA); val b = device("B", clockB)
        a.createGroup(GROUP, "Flat", "Asha")
        val id = a.addExpense(expense("Snacks", 200, "A", equal("A", "B")))
        syncInMemory(a, b)

        clockA.millis += 1; a.deleteExpense(id)
        clockB.millis += 9_999; b.editExpense(id, expense("Snacks", 250, "A", equal("A", "B")))
        syncInMemory(a, b)

        // Soft delete: still listed, crossed out, not counted; the later edit doesn't undelete it.
        val x = a.state().expenses.single()
        assertTrue(x.isDeleted)
        assertEquals(0L, a.state().totalSpent)
        assertEquals(setOf(0L), a.state().balances.values.toSet())
        assertEquals(a.state(), b.state())
    }

    @Test
    fun wrong_group_is_rejected() {
        val a = device("A"); val other = device("X")
        a.createGroup(GROUP, "Flat", "Asha")
        val sa = com.yogeshpaliyal.hisab.sync.SyncSession(a, GROUP, "Asha")
        val sx = com.yogeshpaliyal.hisab.sync.SyncSession(other, "another-group", "X")
        sa.onMessage(sx.start())
        assertNotNull(sa.error)
        assertTrue(sa.isFinished)
        assertNull(sx.error)
    }

    @Test
    fun big_logs_are_sent_in_batches() {
        val a = device("A"); val b = device("B")
        a.createGroup(GROUP, "Flat", "Asha")
        repeat(450) { a.addExpense(expense("Chai $it", 10, "A", equal("A"))) }
        val (sa, sb) = syncInMemory(a, b)
        assertEquals(452, sa.sentCount)
        assertEquals(452, sb.receivedCount)
        assertEquals(a.state(), b.state())
    }

    @Test
    fun out_of_order_and_duplicate_delivery_is_safe() {
        val a = device("A")
        a.createGroup(GROUP, "Flat", "Asha")
        a.addExpense(expense("Tea", 20, "A", equal("A")))
        val events = a.store.all()

        val store = InMemoryEventStore()
        store.append(events.reversed())
        store.append(events)
        assertEquals(events.size, store.all().size)

        // A gap (seq 3 without 2) is held back, not stored out of order.
        val gapStore = InMemoryEventStore()
        gapStore.append(listOf(events[0], events[2]))
        assertEquals(1L, gapStore.versionVector()["A"])
    }
}
