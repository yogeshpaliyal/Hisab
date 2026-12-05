package com.yogeshpaliyal.hisab.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SoftDeleteTest {
    @Test
    fun deleted_expenses_stay_listed_but_dont_count_and_can_be_restored() {
        val clock = FakeClock()
        val a = device("A", clock); val b = device("B", clock)
        a.createGroup(GROUP, "Flat", "Asha")
        syncInMemory(a, b); b.setMyName("Bala"); syncInMemory(a, b)
        val rent = a.addExpense(expense("Rent", 1000, "A", equal("A", "B")))
        clock.millis += 1000
        a.addExpense(expense("Milk", 60, "A", equal("A", "B")))
        syncInMemory(a, b)

        clock.millis += 1000
        val before = a.state()
        b.deleteExpense(rent)
        syncInMemory(a, b)
        val s = a.state()
        assertEquals(listOf("Rent", "Milk"), s.expenses.map { it.data.description }) // deleted one moves to top
        assertTrue(s.expenses.first().isDeleted)
        assertEquals("B", s.expenses.first().deletedBy)
        assertEquals(6_000L, s.totalSpent)
        assertEquals(0L, Reports.build(s, null, null).rows.sumOf { it.net })
        assertEquals(6_000L, Reports.build(s, null, null).totalSpent)
        assertEquals(
            listOf(ExpenseChange.Kind.Added, ExpenseChange.Kind.Deleted),
            s.expenses.first().history.map { it.kind },
        )
        val del = b.store.all().filter { it.author == "B" }.takeLast(1)
        assertEquals(listOf("Bala deleted Rent · ₹1,000.00"), Changes.describe(del, before, s, myId = "A"))

        clock.millis += 1000
        a.restoreExpense(rent)
        syncInMemory(a, b)
        val r = b.state().expenses.first { it.data.description == "Rent" }
        assertFalse(r.isDeleted)
        assertEquals(106_000L, b.state().totalSpent)
        assertEquals(ExpenseChange.Kind.Restored, r.history.last().kind)
        assertEquals(a.state(), b.state())
    }

    @Test
    fun the_later_of_a_delete_and_a_restore_wins_everywhere() {
        val ca = FakeClock(); val cb = FakeClock()
        val a = device("A", ca); val b = device("B", cb)
        a.createGroup(GROUP, "Flat", "Asha")
        val id = a.addExpense(expense("Gas", 1100, "A", equal("A", "B")))
        a.deleteExpense(id)
        syncInMemory(a, b)
        ca.millis += 1000; a.restoreExpense(id)
        cb.millis += 5000; b.deleteExpense(id) // later
        syncInMemory(a, b)
        assertTrue(a.state().expenses.single().isDeleted)
        assertEquals(a.state(), b.state())
    }
}

class RenameGroupTest {
    @Test
    fun renaming_the_group_reaches_everyone_and_the_latest_name_wins() {
        val clock = FakeClock()
        val a = device("A", clock); val b = device("B", clock)
        a.createGroup(GROUP, "Test Home", "Asha")
        syncInMemory(a, b); b.setMyName("Bala"); syncInMemory(a, b)

        clock.millis += 1000
        val before = a.state()
        b.renameGroup("Flat 302")
        syncInMemory(a, b)
        assertEquals("Flat 302", a.state().groupName)
        assertEquals(GROUP, a.state().groupId)
        val last = b.store.all().filter { it.author == "B" }.takeLast(1)
        assertEquals(listOf("Bala renamed the group to “Flat 302”"), Changes.describe(last, before, a.state(), myId = "A"))

        clock.millis += 1000
        a.renameGroup("Flat 302, Marathahalli")
        syncInMemory(a, b)
        assertEquals("Flat 302, Marathahalli", b.state().groupName)
    }
}
