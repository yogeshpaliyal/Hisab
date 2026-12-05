package com.yogeshpaliyal.hisab.core

data class Member(val id: String, val name: String)

data class Expense(
    val id: String,
    val data: ExpenseData,
    val createdBy: String,
    val createdAt: Hlc,
    val lastEditedBy: String,
    val lastEditedAt: Hlc,
    /** Every step, oldest first: added, each edit, deletes and restores, with who and when. */
    val history: List<ExpenseChange> = emptyList(),
    /** Set while the expense is deleted (it then doesn't count anywhere). */
    val deletedBy: String? = null,
    val deletedAt: Hlc? = null,
    /** Last add, edit, delete or restore: the list is ordered by this. */
    val lastActivityAt: Hlc = lastEditedAt,
) {
    val isEdited: Boolean get() = lastEditedAt != createdAt
    val isDeleted: Boolean get() = deletedBy != null
}

/** One step in an expense's history. [before] is null for the version that added it. */
data class ExpenseChange(
    val by: String,
    val at: Hlc,
    val before: ExpenseData?,
    val after: ExpenseData,
    val kind: Kind = if (before == null) Kind.Added else Kind.Edited,
) {
    enum class Kind { Added, Edited, Deleted, Restored }
}

data class Settlement(
    val id: String,
    val from: String,
    val to: String,
    val amount: Paise,
    val note: String,
    val recordedBy: String,
    val at: Hlc,
    /** Set while the payment is reverted (it then doesn't count). */
    val revertedBy: String? = null,
    val revertedAt: Hlc? = null,
) {
    val isReverted: Boolean get() = revertedBy != null
}

data class LedgerState(
    val groupId: String?,
    val groupName: String?,
    val currency: String,
    val members: Map<String, Member>,
    /**
     * Most recent activity first, so an edit (or delete) brings an expense back to the top.
     * Deleted ones are included, marked [Expense.isDeleted]; they don't count in totals.
     */
    val expenses: List<Expense>,
    val settlements: List<Settlement>,
    /** Positive = others owe this member; negative = this member owes. Sums to 0. */
    val balances: Map<String, Paise>,
    val totalSpent: Paise,
    val problems: List<String>,
) {
    fun nameOf(memberId: String): String = members[memberId]?.name ?: "Unknown"
}

/**
 * Rebuilds the current state from the full event log. Every device that holds the same set
 * of events computes the exact same state, regardless of the order the events arrived in,
 * because events are replayed in HLC order.
 */
object Ledger {
    fun project(events: List<Envelope>): LedgerState {
        var groupId: String? = null
        var groupName: String? = null
        var currency = "INR"
        val members = linkedMapOf<String, Member>()
        val expenses = linkedMapOf<String, Expense>()
        val settlements = linkedMapOf<String, Settlement>()
        val problems = mutableListOf<String>()

        for (e in events.sortedBy { it.hlc }) {
            when (val p = e.payload) {
                is Payload.GroupCreated -> when {
                    groupId == null -> { groupId = p.groupId; groupName = p.name; currency = p.currency }
                    p.groupId == groupId -> groupName = p.name // a rename: latest wins
                }
                is Payload.MemberJoined -> members[p.memberId] = Member(p.memberId, p.name)
                is Payload.ExpenseAdded -> if (p.expenseId !in expenses) {
                    expenses[p.expenseId] = Expense(
                        p.expenseId, p.expense, e.by, e.hlc, e.by, e.hlc,
                        history = listOf(ExpenseChange(e.by, e.hlc, null, p.expense)),
                    )
                }
                is Payload.ExpenseEdited -> expenses[p.expenseId]?.let { old ->
                    expenses[p.expenseId] = old.copy(
                        data = p.expense,
                        lastEditedBy = e.by,
                        lastEditedAt = e.hlc,
                        lastActivityAt = e.hlc,
                        history = old.history + ExpenseChange(e.by, e.hlc, old.data, p.expense),
                    )
                }
                is Payload.ExpenseDeleted -> expenses[p.expenseId]?.let { old ->
                    expenses[p.expenseId] = old.copy(
                        deletedBy = e.by,
                        deletedAt = e.hlc,
                        lastActivityAt = e.hlc,
                        history = old.history + ExpenseChange(e.by, e.hlc, old.data, old.data, ExpenseChange.Kind.Deleted),
                    )
                }
                is Payload.ExpenseRestored -> expenses[p.expenseId]?.let { old ->
                    expenses[p.expenseId] = old.copy(
                        deletedBy = null,
                        deletedAt = null,
                        lastActivityAt = e.hlc,
                        history = old.history + ExpenseChange(e.by, e.hlc, old.data, old.data, ExpenseChange.Kind.Restored),
                    )
                }
                is Payload.SettlementRecorded -> if (p.settlementId !in settlements) {
                    settlements[p.settlementId] = Settlement(p.settlementId, p.from, p.to, p.amount, p.note, e.by, e.hlc)
                }
                is Payload.SettlementReverted -> settlements[p.settlementId]?.let {
                    settlements[p.settlementId] = it.copy(revertedBy = e.by, revertedAt = e.hlc)
                }
                is Payload.SettlementRestored -> settlements[p.settlementId]?.let {
                    settlements[p.settlementId] = it.copy(revertedBy = null, revertedAt = null)
                }
            }
        }

        val balances = mutableMapOf<String, Paise>()
        members.keys.forEach { balances[it] = 0 }
        fun add(member: String, delta: Paise) {
            balances[member] = (balances[member] ?: 0) + delta
            if (member !in members) members[member] = Member(member, "Unknown")
        }

        var totalSpent = 0L
        for (x in expenses.values) {
            if (x.isDeleted) continue
            val shares = try {
                SplitCalculator.owedShares(x.data.amount, x.data.paidBy, x.data.split)
            } catch (ex: IllegalArgumentException) {
                problems += "\"${x.data.description}\" skipped: ${ex.message}"
                continue
            }
            totalSpent += x.data.amount
            add(x.data.paidBy, x.data.amount)
            shares.forEach { (m, owed) -> add(m, -owed) }
        }
        for (s in settlements.values) {
            if (s.isReverted) continue
            add(s.from, s.amount)
            add(s.to, -s.amount)
        }

        return LedgerState(
            groupId = groupId,
            groupName = groupName,
            currency = currency,
            members = members,
            expenses = expenses.values.sortedByDescending { it.lastActivityAt },
            settlements = settlements.values.reversed(),
            balances = balances,
            totalSpent = totalSpent,
            problems = problems,
        )
    }
}
