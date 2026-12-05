package com.yogeshpaliyal.hisab.core

/** One person's numbers for a period. */
data class ReportRow(
    val memberId: String,
    /** What they paid out of pocket for the group's expenses. */
    val paid: Paise,
    /** Their effective expense: their share of what was spent, however each bill was split. */
    val share: Paise,
) {
    /** Paid more than their share (positive) or less (negative), within this period. */
    val net: Paise get() = paid - share
}

data class SpendReport(
    val fromMillis: Long?,
    val toMillis: Long?,
    val totalSpent: Paise,
    val expenseCount: Int,
    /** Everyone with something paid or a share, highest share first. */
    val rows: List<ReportRow>,
) {
    /** Total divided by the people who had a share: the "fair" share if everything were split equally. */
    val averagePerPerson: Paise get() = rows.count { it.share > 0 }.let { if (it == 0) 0 else totalSpent / it }
}

object Reports {
    /**
     * Who paid what and each person's effective expense for expenses dated in
     * [fromMillis, toMillis) (null = open-ended). Payments between roommates (settle-ups)
     * aren't spending, so they're left out.
     */
    fun build(ledger: LedgerState, fromMillis: Long?, toMillis: Long?): SpendReport {
        val paid = mutableMapOf<String, Paise>()
        val share = mutableMapOf<String, Paise>()
        var total = 0L
        var count = 0
        for (e in ledger.expenses) {
            if (e.isDeleted) continue
            val at = e.data.spentAtMillis
            if (fromMillis != null && at < fromMillis) continue
            if (toMillis != null && at >= toMillis) continue
            val shares = runCatching { SplitCalculator.owedShares(e.data.amount, e.data.paidBy, e.data.split) }.getOrNull() ?: continue
            total += e.data.amount
            count++
            // A linked guest's numbers count as its member's.
            val payer = ledger.resolve(e.data.paidBy)
            paid[payer] = (paid[payer] ?: 0) + e.data.amount
            shares.forEach { (m, s) -> ledger.resolve(m).let { r -> share[r] = (share[r] ?: 0) + s } }
        }
        val rows = (paid.keys + share.keys).map { ReportRow(it, paid[it] ?: 0, share[it] ?: 0) }
            .sortedWith(compareByDescending<ReportRow> { it.share }.thenBy { ledger.nameOf(it.memberId) })
        return SpendReport(fromMillis, toMillis, total, count, rows)
    }
}
