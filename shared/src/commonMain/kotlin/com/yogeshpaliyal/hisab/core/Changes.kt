package com.yogeshpaliyal.hisab.core

/**
 * Plain-language descriptions of changes, for expense history and for the "what changed"
 * notification after a sync. Amounts and names come from the ledger.
 */
object Changes {

    /** What changed between two versions of an expense, e.g. "amount ₹900.00 → ₹1,000.00". Empty if nothing visible. */
    fun diff(before: ExpenseData, after: ExpenseData, nameOf: (String) -> String): List<String> = buildList {
        if (before.description != after.description) add("name “${before.description}” → “${after.description}”")
        if (before.amount != after.amount) add("amount ${Money.format(before.amount)} → ${Money.format(after.amount)}")
        if (before.paidBy != after.paidBy) add("paid by ${nameOf(before.paidBy)} → ${nameOf(after.paidBy)}")
        if (before.split != after.split) add("split changed")
    }

    /**
     * One line per change in [events] (normally what a sync just brought in), using [before]
     * for what things looked like and [after] for names. Events by member [myId] are skipped: you
     * already know about your own changes.
     */
    fun describe(events: List<Envelope>, before: LedgerState, after: LedgerState, myId: String): List<String> {
        val addedHere = mutableSetOf<String>()
        val known = before.expenses.associateBy { it.id }.toMutableMap()
        val lines = mutableListOf<String>()
        fun name(id: String) = after.nameOf(id)

        for (e in events.sortedBy { it.hlc }) {
            val who = name(e.by)
            val mine = e.by == myId
            when (val p = e.payload) {
                is Payload.ExpenseAdded -> {
                    addedHere += p.expenseId
                    if (!mine) lines += "$who added ${p.expense.description} · ${Money.format(p.expense.amount)}"
                }
                is Payload.ExpenseEdited -> {
                    val old = known[p.expenseId]?.data
                    if (!mine && p.expenseId !in addedHere) {
                        val what = old?.let { diff(it, p.expense, ::name) }.orEmpty()
                        lines += if (what.isEmpty()) "$who edited ${p.expense.description}"
                        else "$who edited ${old?.description ?: p.expense.description}: ${what.joinToString(", ")}"
                    }
                    known[p.expenseId]?.let { known[p.expenseId] = it.copy(data = p.expense) }
                }
                is Payload.ExpenseDeleted -> if (!mine) {
                    val old = known[p.expenseId]?.data
                    lines += "$who deleted ${old?.description ?: "an expense"}" + (old?.let { " · ${Money.format(it.amount)}" } ?: "")
                }
                is Payload.ExpenseRestored -> if (!mine) {
                    val old = known[p.expenseId]?.data
                    lines += "$who restored ${old?.description ?: "an expense"}" + (old?.let { " · ${Money.format(it.amount)}" } ?: "")
                }
                is Payload.SettlementReverted -> if (!mine) {
                    lines += "$who reverted a payment" + paymentText(p.settlementId, before, after, ::name)
                }
                is Payload.SettlementRestored -> if (!mine) {
                    lines += "$who restored a payment" + paymentText(p.settlementId, before, after, ::name)
                }
                is Payload.SettlementRecorded -> if (!mine) {
                    lines += "${name(p.from)} paid ${name(p.to)} ${Money.format(p.amount)}" +
                        if (e.by != p.from) " (recorded by $who)" else ""
                }
                is Payload.GuestAdded -> if (!mine) {
                    if (p.guestId in before.everyone) lines += "${name(e.by)} renamed ${before.everyone[p.guestId]?.name} to ${p.name}"
                    else lines += "${name(e.by)} added ${p.name} (no app)"
                }
                is Payload.GuestRemoved -> if (!mine) lines += "${name(e.by)} removed ${before.everyone[p.guestId]?.name ?: "a guest"}"
                is Payload.GuestClaimed -> if (!mine && after.links[p.guestId]?.memberId == p.memberId) {
                    lines += "${name(p.memberId)} is ${after.everyone[p.guestId]?.name}, added earlier: their expenses are now theirs"
                }
                is Payload.GuestUnclaimed -> if (!mine) lines += "${name(e.by)} unlinked ${after.everyone[p.guestId]?.name} from ${before.links[p.guestId]?.let { name(it.memberId) } ?: "a member"}"
                is Payload.DeviceApproved -> if (!mine) {
                    lines += if (p.sharedName != null) "$who approved a shared device: ${p.sharedName}"
                    else "$who approved a new device for ${name(p.asId)}"
                }
                is Payload.DeviceRemoved -> if (!mine) lines += "$who removed a device of ${name(p.memberId)}"
                is Payload.DeviceRestored -> Unit
                is Payload.MemberJoined -> if (!mine && p.memberId !in before.members) {
                    lines += "${p.name} joined"
                }
                is Payload.GroupCreated -> if (!mine && before.groupName != null && p.name != before.groupName) {
                    lines += "$who renamed the group to “${p.name}”"
                }
            }
        }
        return lines
    }

    private fun paymentText(id: String, before: LedgerState, after: LedgerState, name: (String) -> String): String {
        val s = after.settlements.firstOrNull { it.id == id } ?: before.settlements.firstOrNull { it.id == id } ?: return ""
        return ": ${name(s.from)} paid ${name(s.to)} ${Money.format(s.amount)}"
    }
}
