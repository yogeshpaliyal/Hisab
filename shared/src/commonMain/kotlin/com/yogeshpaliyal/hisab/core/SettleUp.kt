package com.yogeshpaliyal.hisab.core

data class Transfer(val from: String, val to: String, val amount: Paise)

object SettleUp {
    /**
     * Suggests payments that clear all balances. Greedy: the person who owes the most pays the
     * person owed the most, repeatedly. Needs at most (people - 1) payments; ties are broken by
     * member id so every device suggests the same list.
     */
    fun suggest(balances: Map<String, Paise>): List<Transfer> {
        val creditors = balances.filterValues { it > 0 }.toMutableMap()
        val debtors = balances.filterValues { it < 0 }.mapValues { -it.value }.toMutableMap()
        val result = mutableListOf<Transfer>()

        while (creditors.isNotEmpty() && debtors.isNotEmpty()) {
            val (to, credit) = creditors.entries.maxWith(compareBy<Map.Entry<String, Paise>> { it.value }.thenByDescending { it.key })
            val (from, debt) = debtors.entries.maxWith(compareBy<Map.Entry<String, Paise>> { it.value }.thenByDescending { it.key })
            val amount = minOf(credit, debt)
            result += Transfer(from, to, amount)
            if (credit == amount) creditors.remove(to) else creditors[to] = credit - amount
            if (debt == amount) debtors.remove(from) else debtors[from] = debt - amount
        }
        return result
    }
}
