package com.yogeshpaliyal.hisab.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SettlementRevertTest {
    @Test
    fun a_payment_recorded_by_mistake_can_be_reverted_and_restored() {
        val clock = FakeClock()
        val a = device("A", clock); val b = device("B", clock)
        a.createGroup(GROUP, "Flat", "Asha")
        syncInMemory(a, b); b.setMyName("Bala"); syncInMemory(a, b)
        a.addExpense(expense("Rent", 1000, "A", equal("A", "B"))) // B owes A ₹500
        syncInMemory(a, b)

        val pay = b.recordSettlement("B", "A", 20_000) // partial: ₹200 of ₹500
        syncInMemory(a, b)
        assertEquals(-30_000L, a.state().balances["B"])

        clock.millis += 1000
        val before = a.state()
        b.revertSettlement(pay)
        syncInMemory(a, b)
        val s = a.state()
        assertTrue(s.settlements.single().isReverted)
        assertEquals(-50_000L, s.balances["B"])
        val last = b.store.all().filter { it.author == "B" }.takeLast(1)
        assertEquals(listOf("Bala reverted a payment: Bala paid Asha ₹200.00"), Changes.describe(last, before, s, myId = "A"))

        clock.millis += 1000
        a.restoreSettlement(pay)
        syncInMemory(a, b)
        assertFalse(b.state().settlements.single().isReverted)
        assertEquals(-30_000L, b.state().balances["B"])
        assertEquals(a.state(), b.state())
    }
}
