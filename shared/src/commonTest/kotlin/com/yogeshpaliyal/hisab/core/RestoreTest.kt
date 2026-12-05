package com.yogeshpaliyal.hisab.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * A phone restored from a backup is the same person (member id) on a new install (author id),
 * so changes made after the backup, on either phone, are never lost.
 */
class RestoreTest {
    @Test
    fun restoring_an_old_backup_loses_nothing() {
        val clock = FakeClock()
        val asha1 = Replica("install-1", InMemoryEventStore(), clock::now, testIds("a1"), memberId = "ASHA")
        val bala = device("BALA", clock)
        asha1.createGroup(GROUP, "Flat", "Asha")
        syncInMemory(asha1, bala); bala.setMyName("Bala")
        asha1.addExpense(expense("Rent", 30000, "ASHA", equal("ASHA", "BALA")))

        // Nightly backup of Asha's phone.
        val backup = asha1.store.all()

        // After the backup, Asha adds more and it reaches Bala.
        clock.millis += 1000
        asha1.addExpense(expense("Milk", 60, "ASHA", equal("ASHA", "BALA")))
        syncInMemory(asha1, bala)

        // Asha's phone is restored from the old backup: same person, new install.
        val asha2 = Replica("install-2", InMemoryEventStore(backup), clock::now, testIds("a2"), memberId = "ASHA")
        clock.millis += 1000
        asha2.addExpense(expense("Gas", 1100, "BALA", equal("ASHA", "BALA")))
        syncInMemory(asha2, bala)

        val names = bala.state().expenses.map { it.data.description }.toSet()
        assertEquals(setOf("Rent", "Milk", "Gas"), names)
        assertEquals(bala.state(), asha2.state())
        // The restored phone's change is still Asha's.
        assertEquals("ASHA", asha2.state().expenses.first { it.data.description == "Gas" }.createdBy)
        assertTrue(asha2.state().members.keys == setOf("ASHA", "BALA"))
    }
}
