package com.yogeshpaliyal.hisab.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DeviceTest {
    private val clock = FakeClock()

    /** Asha's phone ("A", her secret "sa") made the group; Wife's phone ("W") joined as herself. */
    private fun home(): Pair<Replica, Replica> {
        val a = Replica("A", InMemoryEventStore(), clock::now, testIds("A"), memberId = "A", secret = "sa")
        a.createGroup(GROUP, "Home", "Asha")
        val w = Replica("W", InMemoryEventStore(), clock::now, testIds("W"), memberId = "W", secret = "sw")
        syncInMemory(a, w)
        clock.millis += 1000
        w.setMyName("Priya")
        syncInMemory(a, w)
        return a to w
    }

    private fun tablet(asId: String) = Replica("T", InMemoryEventStore(), clock::now, testIds("T"), memberId = asId)

    @Test
    fun codes_are_six_digits_and_tied_to_group_and_device() {
        val c = Devices.codeOf(GROUP, "T")
        assertEquals(6, c.length)
        assertTrue(c.all { it.isDigit() })
        assertEquals(c, Devices.codeOf(GROUP, "T"))
        assertTrue(c != Devices.codeOf(GROUP, "U") || c != Devices.codeOf("other", "T"))
    }

    @Test
    fun a_second_device_writes_as_someone_only_after_approval() {
        val (a, _) = home()
        val t = tablet("A")
        syncInMemory(a, t)
        assertTrue("A" in t.state().proven)
        assertFalse(t.canWrite())
        assertFailsWith<IllegalArgumentException> { t.addExpense(expense("Milk", 60, "A", equal("A", "W"))) }

        clock.millis += 1000
        a.approveDevice(Devices.codeOf(GROUP, "T"), "A", null)
        syncInMemory(a, t)
        assertTrue(t.canWrite())
        clock.millis += 1000
        t.addExpense(expense("Milk", 60, "A", equal("A", "W")))
        syncInMemory(a, t)
        val s = a.state()
        assertEquals("Milk", s.expenses.first().data.description)
        assertEquals("A", s.expenses.first().createdBy)
        assertEquals(setOf("A", "T"), s.devices["A"])
        assertEquals(setOf("A", "W"), s.members.keys, "no duplicate person")
    }

    @Test
    fun any_member_can_approve_and_a_forged_change_is_ignored() {
        val (a, w) = home()
        // A modified app on another phone writes as Asha without approval: everyone ignores it.
        val forged = Envelope("x1", "X", 1, Hlc(clock.millis + 5000, 0, "X"), Payload.ExpenseAdded("e1", expense("Fake", 999, "W", equal("A", "W"))), member = "A")
        a.receive(listOf(forged))
        assertTrue(a.state().expenses.isEmpty())
        assertEquals(1, a.state().ignored["A"])

        // Priya approves Asha's tablet (Asha's phone is lost).
        val t = tablet("A")
        syncInMemory(w, t)
        clock.millis += 10_000
        w.approveDevice(Devices.codeOf(GROUP, "T"), "A", null)
        syncInMemory(w, t)
        assertTrue(t.canWrite())
    }

    @Test
    fun a_shared_device_adds_for_others_but_is_never_a_person() {
        val (a, _) = home()
        val t = Replica("T", InMemoryEventStore(), clock::now, testIds("T"), memberId = Devices.sharedId("T"))
        syncInMemory(a, t)
        assertFalse(t.canWrite())
        clock.millis += 1000
        a.approveDevice(Devices.codeOf(GROUP, "T"), null, "Kitchen tablet")
        syncInMemory(a, t)
        assertTrue(t.canWrite())
        clock.millis += 1000
        t.addExpense(expense("Vegetables", 300, "W", equal("A", "W")))
        syncInMemory(a, t)
        val s = a.state()
        assertEquals("Kitchen tablet", s.nameOf(Devices.sharedId("T")))
        assertNull(s.members[Devices.sharedId("T")])
        assertEquals(15_000L, s.balances["W"])
        assertFailsWith<IllegalArgumentException> { t.approveDevice("123456", "A", null) }
    }

    @Test
    fun a_removed_device_is_ignored_from_then_on() {
        val (a, _) = home()
        val t = tablet("A")
        syncInMemory(a, t)
        a.approveDevice(Devices.codeOf(GROUP, "T"), "A", null)
        syncInMemory(a, t)
        clock.millis += 1000
        t.addExpense(expense("Before", 100, "A", equal("A", "W")))
        syncInMemory(a, t)
        clock.millis += 1000
        a.removeDevice("T", "A")
        clock.millis += 1000
        // The tablet hasn't heard yet and writes again: ignored once the removal is known.
        t.addExpense(expense("After", 100, "A", equal("A", "W")))
        syncInMemory(a, t)
        assertEquals(listOf("Before"), a.state().expenses.map { it.data.description })
        assertEquals(a.state(), t.state())
        assertFalse(t.canWrite())
    }

    @Test
    fun a_phone_restored_from_its_own_backup_takes_its_identity_back_twice() {
        val (a, w) = home()
        // New install, same person and secret (from the backup), same log.
        val a2 = Replica("A2", InMemoryEventStore().also { it.append(a.store.all()) }, clock::now, testIds("A2"), memberId = "A", secret = "sa")
        assertFalse(a2.canWrite())
        clock.millis += 1000
        assertTrue(a2.restoreIdentity())
        a2.addExpense(expense("Gas", 900, "A", equal("A", "W")))
        syncInMemory(a2, w)
        assertEquals("Gas", w.state().expenses.first().data.description)

        // Restored again later: the next step of the chain works; the old one can't be replayed.
        val a3 = Replica("A3", InMemoryEventStore().also { it.append(w.store.all()) }, clock::now, testIds("A3"), memberId = "A", secret = "sa")
        clock.millis += 1000
        assertTrue(a3.restoreIdentity())
        val thief = Replica("Z", InMemoryEventStore().also { it.append(w.store.all()) }, clock::now, testIds("Z"), memberId = "A", secret = "wrong")
        assertFalse(thief.restoreIdentity())
    }

    @Test
    fun taking_over_someone_added_without_the_app_needs_approval() {
        val (a, _) = home()
        clock.millis += 1000
        val ravi = a.addGuest("Ravi")
        a.addExpense(expense("Hotel", 2000, "A", equal("A", ravi)))
        val r = Replica("R", InMemoryEventStore(), clock::now, testIds("R"), memberId = ravi)
        syncInMemory(a, r)
        assertFalse(r.canWrite())
        clock.millis += 1000
        a.approveDevice(Devices.codeOf(GROUP, "R"), ravi, null)
        syncInMemory(a, r)
        assertTrue(r.canWrite())
        clock.millis += 1000
        r.setMyName("Ravi")
        syncInMemory(a, r)
        val s = a.state()
        assertFalse(s.members[ravi]!!.isGuest)
        assertEquals(-100_000L, s.balances[ravi])
    }

    @Test
    fun groups_from_older_versions_keep_working_until_a_proof_is_published() {
        // No secrets: like phones on version 4. A restored phone writes as the same person.
        val a = device("A", clock)
        a.createGroup(GROUP, "Flat", "Asha")
        val a2 = Replica("A2", InMemoryEventStore().also { it.append(a.store.all()) }, clock::now, testIds("A2"), memberId = "A")
        assertTrue(a2.canWrite())
        clock.millis += 1000
        a2.addExpense(expense("Rent", 100, "A", equal("A")))
        assertEquals(1, a2.state().expenses.size)
    }
}
