package com.yogeshpaliyal.hisab.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class MoneyTest {

    @Test
    fun parses_and_formats_rupees() {
        assertEquals(25000L, Money.parseRupees("250"))
        assertEquals(25050L, Money.parseRupees("250.5"))
        assertEquals(125075L, Money.parseRupees("₹1,250.75"))
        assertNull(Money.parseRupees("12.345"))
        assertNull(Money.parseRupees("abc"))
        assertNull(Money.parseRupees("-5"))
        assertEquals("₹1,23,456.70", Money.format(12345670))
        assertEquals("-₹0.05", Money.format(-5))
        assertEquals("₹999.00", Money.format(99900))
    }

    @Test
    fun equal_split_leftover_goes_to_payer() {
        val shares = SplitCalculator.owedShares(10000, "A", equal("A", "B", "C"))
        assertEquals(mapOf("A" to 3334L, "B" to 3333L, "C" to 3333L), shares)
    }

    @Test
    fun equal_split_when_payer_not_included() {
        val shares = SplitCalculator.owedShares(100, "Z", equal("C", "A", "B"))
        assertEquals(mapOf("A" to 34L, "B" to 33L, "C" to 33L), shares)
    }

    @Test
    fun shares_percent_and_exact() {
        assertEquals(
            mapOf("A" to 5000L, "B" to 2500L, "C" to 2500L),
            SplitCalculator.owedShares(10000, "A", Split.Shares(mapOf("A" to 2, "B" to 1, "C" to 1))),
        )
        assertEquals(
            mapOf("A" to 7000L, "B" to 3000L),
            SplitCalculator.owedShares(10000, "B", Split.Percent(mapOf("A" to 7000, "B" to 3000))),
        )
        assertEquals(
            mapOf("A" to 100L, "B" to 900L),
            SplitCalculator.owedShares(1000, "A", Split.Exact(mapOf("A" to 100, "B" to 900))),
        )
        assertNotNull(SplitCalculator.validate(1000, Split.Exact(mapOf("A" to 100))))
        assertNotNull(SplitCalculator.validate(1000, Split.Percent(mapOf("A" to 5000))))
        assertFailsWith<IllegalArgumentException> { SplitCalculator.owedShares(0, "A", equal("A")) }
    }

    @Test
    fun every_split_sums_to_the_amount() {
        for (amount in listOf(1L, 7L, 99L, 100L, 12345L, 999_999L)) {
            for (n in 1..7) {
                val members = (1..n).map { "m$it" }
                val splits = listOf(
                    Split.Equal(members),
                    Split.Shares(members.mapIndexed { i, m -> m to (i + 1) }.toMap()),
                )
                for (s in splits) {
                    assertEquals(amount, SplitCalculator.owedShares(amount, "m1", s).values.sum(), "$amount $s")
                }
            }
        }
    }

    @Test
    fun balances_and_settle_up() {
        val a = device("A"); val b = device("B"); val c = device("C")
        a.createGroup(GROUP, "Flat", "Asha")
        syncInMemory(a, b); b.setMyName("Bala")
        syncInMemory(b, c); c.setMyName("Chetan")
        syncInMemory(a, c)

        a.addExpense(expense("Rent", 30000, "A", equal("A", "B", "C")))   // A +20000, B -10000, C -10000
        a.addExpense(expense("Groceries", 3000, "B", equal("A", "B", "C"))) // B +2000, A -1000, C -1000

        val balances = a.state().balances
        assertEquals(1_900_000L, balances["A"])
        assertEquals(-800_000L, balances["B"])
        assertEquals(-1_100_000L, balances["C"])

        val transfers = SettleUp.suggest(balances)
        assertEquals(listOf(Transfer("C", "A", 1_100_000), Transfer("B", "A", 800_000)), transfers)

        transfers.forEach { a.recordSettlement(it.from, it.to, it.amount) }
        assertEquals(setOf(0L), a.state().balances.values.toSet())
        assertEquals(emptyList(), SettleUp.suggest(a.state().balances))
    }

    @Test
    fun settle_up_needs_at_most_n_minus_1_payments() {
        val balances = mapOf("a" to 500L, "b" to -200L, "c" to -300L, "d" to 100L, "e" to -100L)
        val t = SettleUp.suggest(balances)
        assertEquals(true, t.size <= balances.size - 1)
        val after = balances.toMutableMap()
        t.forEach { after[it.from] = after.getValue(it.from) + it.amount; after[it.to] = after.getValue(it.to) - it.amount }
        assertEquals(setOf(0L), after.values.toSet())
    }
}
