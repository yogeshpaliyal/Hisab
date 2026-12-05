package com.yogeshpaliyal.hisab.core

import com.yogeshpaliyal.hisab.sync.SyncSession
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class HistoryTest {

    private fun pair(): Triple<Replica, Replica, FakeClock> {
        val clock = FakeClock()
        val a = device("A", clock); val b = device("B", clock)
        a.createGroup(GROUP, "Flat", "Asha")
        syncInMemory(a, b); b.setMyName("Bala"); syncInMemory(a, b)
        return Triple(a, b, clock)
    }

    @Test
    fun an_edited_expense_moves_to_the_top() {
        val (a, _, clock) = pair()
        val rent = a.addExpense(expense("Rent", 30000, "A", equal("A", "B")))
        clock.millis += 1000; a.addExpense(expense("Milk", 60, "A", equal("A", "B")))
        clock.millis += 1000; a.addExpense(expense("Wifi", 999, "A", equal("A", "B")))
        assertEquals(listOf("Wifi", "Milk", "Rent"), a.state().expenses.map { it.data.description })

        clock.millis += 1000; a.editExpense(rent, expense("Rent", 31000, "A", equal("A", "B")))
        assertEquals(listOf("Rent", "Wifi", "Milk"), a.state().expenses.map { it.data.description })
    }

    @Test
    fun history_records_who_changed_what_and_when() {
        val (a, b, clock) = pair()
        val id = a.addExpense(expense("Dinner", 900, "A", equal("A", "B")))
        syncInMemory(a, b)
        clock.millis += 60_000
        b.editExpense(id, expense("Dinner", 1000, "B", equal("A", "B")))
        syncInMemory(a, b)

        val history = a.state().expenses.single().history
        assertEquals(2, history.size)
        assertEquals("A", history[0].by); assertNull(history[0].before)
        assertEquals("B", history[1].by)
        assertTrue(history[1].at > history[0].at)
        val state = a.state()
        assertEquals(
            listOf("amount ₹900.00 → ₹1,000.00", "paid by Asha → Bala"),
            Changes.diff(history[1].before!!, history[1].after, state::nameOf),
        )
    }

    @Test
    fun sync_describes_what_roommates_changed() {
        val (a, b, clock) = pair()
        val dinner = a.addExpense(expense("Dinner", 900, "A", equal("A", "B")))
        val snacks = a.addExpense(expense("Snacks", 200, "A", equal("A", "B")))
        syncInMemory(a, b)

        clock.millis += 1000
        b.editExpense(dinner, expense("Dinner", 1200, "A", equal("A", "B")))
        b.deleteExpense(snacks)
        b.addExpense(expense("Gas", 1100, "B", equal("A", "B")))
        b.recordSettlement("B", "A", 50_000)

        val before = a.state()
        val sa = SyncSession(a, GROUP, "Asha"); val sb = SyncSession(b, GROUP, "Bala")
        val toA = ArrayDeque(listOf(sb.start())); val toB = ArrayDeque(listOf(sa.start()))
        while (toA.isNotEmpty() || toB.isNotEmpty()) {
            toB.removeFirstOrNull()?.let { toA += sb.onMessage(it) }
            toA.removeFirstOrNull()?.let { toB += sa.onMessage(it) }
        }
        val lines = Changes.describe(sa.received, before, a.state(), myId = "A")
        assertEquals(
            listOf(
                "Bala edited Dinner: amount ₹900.00 → ₹1,200.00",
                "Bala deleted Snacks · ₹200.00",
                "Bala added Gas · ₹1,100.00",
                "Bala paid Asha ₹500.00",
            ),
            lines,
        )
        // Nothing to report about your own changes coming back.
        assertEquals(emptyList(), Changes.describe(sa.received, before, a.state(), myId = "B"))
    }
}
