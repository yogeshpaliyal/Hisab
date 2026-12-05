package com.yogeshpaliyal.hisab.core

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
sealed interface Split {
    /** Split equally between these members. */
    @Serializable
    @SerialName("equal")
    data class Equal(val members: List<String>) : Split

    /** Exact paise per member; must add up to the expense amount. */
    @Serializable
    @SerialName("exact")
    data class Exact(val amounts: Map<String, Paise>) : Split

    /** Percentages in basis points (10000 = 100%); must add up to 10000. */
    @Serializable
    @SerialName("percent")
    data class Percent(val basisPoints: Map<String, Int>) : Split

    /** Proportional shares, e.g. 2:1:1. */
    @Serializable
    @SerialName("shares")
    data class Shares(val shares: Map<String, Int>) : Split
}

/** Everyone the split mentions. */
fun Split.memberIds(): Set<String> = when (this) {
    is Split.Equal -> members.toSet()
    is Split.Exact -> amounts.keys
    is Split.Percent -> basisPoints.keys
    is Split.Shares -> shares.keys
}

/** The same split with ids replaced (e.g. a linked guest by its member); merged ids add up. */
fun Split.mapMembers(f: (String) -> String): Split = when (this) {
    is Split.Equal -> Split.Equal(members.map(f).distinct())
    is Split.Exact -> Split.Exact(amounts.entries.groupBy({ f(it.key) }, { it.value }).mapValues { it.value.sum() })
    is Split.Percent -> Split.Percent(basisPoints.entries.groupBy({ f(it.key) }, { it.value }).mapValues { it.value.sum() })
    is Split.Shares -> Split.Shares(shares.entries.groupBy({ f(it.key) }, { it.value }).mapValues { it.value.sum() })
}

object SplitCalculator {

    /** Returns null if valid, otherwise a human-readable reason. */
    fun validate(amount: Paise, split: Split): String? {
        if (amount <= 0) return "Amount must be more than zero"
        return when (split) {
            is Split.Equal -> when {
                split.members.isEmpty() -> "Pick at least one person"
                split.members.toSet().size != split.members.size -> "Same person picked twice"
                else -> null
            }
            is Split.Exact -> when {
                split.amounts.isEmpty() -> "Enter at least one amount"
                split.amounts.values.any { it < 0 } -> "Amounts can't be negative"
                split.amounts.values.sum() != amount ->
                    "Amounts add up to ${Money.format(split.amounts.values.sum())}, not ${Money.format(amount)}"
                else -> null
            }
            is Split.Percent -> when {
                split.basisPoints.isEmpty() -> "Enter at least one percentage"
                split.basisPoints.values.any { it < 0 } -> "Percentages can't be negative"
                split.basisPoints.values.sum() != 10_000 -> "Percentages must add up to 100%"
                else -> null
            }
            is Split.Shares -> when {
                split.shares.isEmpty() -> "Enter at least one share"
                split.shares.values.any { it < 0 } -> "Shares can't be negative"
                split.shares.values.sum() <= 0 -> "Total shares must be more than zero"
                else -> null
            }
        }
    }

    /**
     * How much each member owes for this expense. Always sums exactly to [amount].
     * Leftover paise from rounding go to the payer if they're part of the split,
     * otherwise one paisa at a time to participants in id order (deterministic on every device).
     */
    fun owedShares(amount: Paise, paidBy: String, split: Split): Map<String, Paise> {
        validate(amount, split)?.let { throw IllegalArgumentException(it) }
        val weights: Map<String, Long> = when (split) {
            is Split.Exact -> return split.amounts.filterValues { it > 0 }
            is Split.Equal -> split.members.associateWith { 1L }
            is Split.Percent -> split.basisPoints.mapValues { it.value.toLong() }
            is Split.Shares -> split.shares.mapValues { it.value.toLong() }
        }.filterValues { it > 0 }

        val total = weights.values.sum()
        val result = weights.mapValues { (_, w) -> amount * w / total }.toMutableMap()
        var leftover = amount - result.values.sum()
        if (leftover > 0) {
            if (paidBy in result) {
                result[paidBy] = result.getValue(paidBy) + leftover
            } else {
                val order = result.keys.sorted()
                var i = 0
                while (leftover > 0) {
                    val m = order[i % order.size]
                    result[m] = result.getValue(m) + 1
                    leftover--
                    i++
                }
            }
        }
        return result
    }
}
