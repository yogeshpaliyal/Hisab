package com.yogeshpaliyal.hisab.core

data class Member(val id: String, val name: String)

data class Expense(
    val id: String,
    val data: ExpenseData,
    val createdBy: String,
    val createdAt: Hlc,
    val lastEditedBy: String,
    val lastEditedAt: Hlc,
    /** Every version, oldest first: who added it and each edit, with when. */
    val history: List<ExpenseChange> = emptyList(),
) {
    val isEdited: Boolean get() = lastEditedAt != createdAt
}

/** One step in an expense's history. [before] is null for the version that added it. */
data class ExpenseChange(
    val by: String,
    val at: Hlc,
    val before: ExpenseData?,
    val after: ExpenseData,
)

data class Settlement(
    val id: String,
    val from: String,
    val to: String,
    val amount: Paise,
    val note: String,
    val recordedBy: String,
    val at: Hlc,
)

data class LedgerState(
    val groupId: String?,
    val groupName: String?,
    val currency: String,
    val members: Map<String, Member>,
    /** Most recently added or edited first, so an edit brings an expense back to the top. */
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
        val deleted = mutableSetOf<String>()
        val settlements = mutableListOf<Settlement>()
        val problems = mutableListOf<String>()

        for (e in events.sortedBy { it.hlc }) {
            when (val p = e.payload) {
                is Payload.GroupCreated -> if (groupId == null) {
                    groupId = p.groupId; groupName = p.name; currency = p.currency
                }
                is Payload.MemberJoined -> members[p.memberId] = Member(p.memberId, p.name)
                is Payload.ExpenseAdded -> if (p.expenseId !in deleted && p.expenseId !in expenses) {
                    expenses[p.expenseId] = Expense(
                        p.expenseId, p.expense, e.author, e.hlc, e.author, e.hlc,
                        history = listOf(ExpenseChange(e.author, e.hlc, null, p.expense)),
                    )
                }
                is Payload.ExpenseEdited -> expenses[p.expenseId]?.let { old ->
                    expenses[p.expenseId] = old.copy(
                        data = p.expense,
                        lastEditedBy = e.author,
                        lastEditedAt = e.hlc,
                        history = old.history + ExpenseChange(e.author, e.hlc, old.data, p.expense),
                    )
                }
                is Payload.ExpenseDeleted -> {
                    deleted += p.expenseId
                    expenses.remove(p.expenseId)
                }
                is Payload.SettlementRecorded -> settlements +=
                    Settlement(p.settlementId, p.from, p.to, p.amount, p.note, e.author, e.hlc)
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
        for (s in settlements) {
            add(s.from, s.amount)
            add(s.to, -s.amount)
        }

        return LedgerState(
            groupId = groupId,
            groupName = groupName,
            currency = currency,
            members = members,
            expenses = expenses.values.sortedByDescending { it.lastEditedAt },
            settlements = settlements.reversed(),
            balances = balances,
            totalSpent = totalSpent,
            problems = problems,
        )
    }
}
