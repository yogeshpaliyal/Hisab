package com.yogeshpaliyal.hisab.core

import kotlin.test.Test
import kotlin.test.assertEquals

class ReportTest {
    @Test
    fun paid_and_effective_share_per_person_in_a_date_range() {
        val a = device("A"); val b = device("B"); val c = device("C")
        a.createGroup(GROUP, "Flat", "Asha")
        syncInMemory(a, b); b.setMyName("Bala")
        syncInMemory(b, c); c.setMyName("Chetan")
        syncInMemory(a, c)

        a.addExpense(expense("Rent", 30000, "A", equal("A", "B", "C"), at = 1_000))
        a.addExpense(expense("Groceries", 3000, "B", Split.Shares(mapOf("A" to 1, "B" to 2)), at = 2_000))
        a.addExpense(expense("Old bill", 999, "C", equal("A", "B", "C"), at = 10))
        a.recordSettlement("B", "A", 500_000) // a payment, not spending

        val r = Reports.build(a.state(), fromMillis = 1_000, toMillis = 3_000)
        assertEquals(3_300_000L, r.totalSpent)
        assertEquals(2, r.expenseCount)
        val byId = r.rows.associateBy { it.memberId }
        assertEquals(3_000_000L, byId.getValue("A").paid)
        assertEquals(1_000_000L + 100_000L, byId.getValue("A").share)
        assertEquals(300_000L, byId.getValue("B").paid)
        assertEquals(1_000_000L + 200_000L, byId.getValue("B").share)
        assertEquals(0L, byId.getValue("C").paid)
        assertEquals(1_000_000L, byId.getValue("C").share)
        assertEquals(1_100_000L, r.averagePerPerson)
        assertEquals(0L, r.rows.sumOf { it.net })
        assertEquals(listOf("B", "A", "C"), r.rows.map { it.memberId })

        // Open-ended range includes the old bill too.
        assertEquals(3_399_900L, Reports.build(a.state(), null, null).totalSpent)
    }
}
