package com.yogeshpaliyal.hisab.core

data class Member(
    val id: String,
    val name: String,
    /** Added by someone else, without the app. */
    val isGuest: Boolean = false,
    /** Who added the guest. */
    val addedBy: String? = null,
    /** When they first appeared in the group (joined, or were added as a guest). */
    val since: Hlc? = null,
)

/** A guest linked to the member who turned out to be them. */
data class GuestLink(val guestId: String, val guestName: String, val memberId: String, val by: String, val at: Hlc)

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
    /**
     * Everyone who counts now: members, and guests that aren't removed or linked to a member.
     * A linked guest's expenses, payments and balance belong to the member it's linked to.
     */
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
    /** Linked guests: guest id → the member it counts as. */
    val links: Map<String, GuestLink> = emptyMap(),
    /** Every name ever known, including removed and linked guests and shared devices (for history). */
    val everyone: Map<String, Member> = members,
    /** Identity → the devices (installs) allowed to write as it. */
    val devices: Map<String, Set<String>> = emptyMap(),
    /** Shared household devices: id → name. They aren't people, so they're never in [members]. */
    val sharedDevices: Map<String, String> = emptyMap(),
    /** Identity → changes ignored because a device wasn't allowed to write as it. */
    val ignored: Map<String, Int> = emptyMap(),
    /** Person → how many times a restored phone of theirs took over (for the next restore). */
    val restores: Map<String, Int> = emptyMap(),
    /** People whose identity is protected: another device needs an approval to write as them. */
    val proven: Set<String> = emptySet(),
    /** Added without the app and not taken over by a device yet. */
    val unclaimedGuests: Set<String> = emptySet(),
    val approvals: Map<String, com.yogeshpaliyal.mela.Approval> = emptyMap(),
    val removedDevices: Set<String> = emptySet(),
) {
    /** Whether [installId] may write as [id] right now (mirrors [Devices.authorize]). */
    fun canWrite(id: String, installId: String): Boolean = when {
        "$id|$installId" in removedDevices -> false
        devices[id]?.contains(installId) == true -> true
        groupId != null && approvals[Devices.codeOf(groupId, installId)]?.let { a ->
            if (Devices.isShared(id)) a.sharedName != null else a.asId == id
        } == true -> true
        Devices.isShared(id) || id in unclaimedGuests -> false
        devices[id].isNullOrEmpty() -> true
        else -> id !in proven
    }

    /** The id something counts under: a linked guest's member, else the id itself. */
    fun resolve(id: String): String = links[id]?.memberId ?: id

    fun nameOf(memberId: String): String = (members[resolve(memberId)] ?: everyone[memberId])?.name ?: "Unknown"

    /** The member that linked this one, if [memberId] was a guest. */
    fun linkFor(memberId: String): GuestLink? = links.values.firstOrNull { it.memberId == memberId }

    /** Unlinked guests, for "Are you one of these?". */
    val openGuests: List<Member> get() = members.values.filter { it.isGuest }

    /** [data] with linked guests replaced by their members, so editors and totals see real people. */
    fun resolved(data: ExpenseData): ExpenseData =
        if (links.isEmpty()) data else data.copy(paidBy = resolve(data.paidBy), split = data.split.mapMembers(::resolve))
}

/**
 * Rebuilds the current state from the full event log. Every device that holds the same set
 * of events computes the exact same state, regardless of the order the events arrived in,
 * because events are replayed in HLC order.
 */
object Ledger {
    fun project(all: List<Envelope>): LedgerState {
        val auth = Devices.authorize(all)
        val events = auth.valid
        var groupId: String? = null
        var groupName: String? = null
        var currency = "INR"
        val members = linkedMapOf<String, Member>()
        val expenses = linkedMapOf<String, Expense>()
        val settlements = linkedMapOf<String, Settlement>()
        val problems = mutableListOf<String>()
        val guests = linkedMapOf<String, Member>()
        val removedGuests = mutableSetOf<String>()
        val links = linkedMapOf<String, GuestLink>()

        for (e in events.sortedBy { it.hlc }) {
            when (val p = e.payload) {
                is Payload.GroupCreated -> when {
                    groupId == null -> { groupId = p.groupId; groupName = p.name; currency = p.currency }
                    p.groupId == groupId -> groupName = p.name // a rename: latest wins
                }
                is Payload.MemberJoined -> members[p.memberId] = Member(p.memberId, p.name, since = members[p.memberId]?.since ?: e.hlc)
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
                is Payload.GuestAdded -> {
                    val old = guests[p.guestId]
                    guests[p.guestId] = Member(p.guestId, p.name, isGuest = true, addedBy = old?.addedBy ?: e.by, since = old?.since ?: e.hlc)
                    removedGuests -= p.guestId
                }
                is Payload.GuestRemoved -> if (p.guestId in guests) removedGuests += p.guestId
                is Payload.GuestClaimed -> {
                    val guest = guests[p.guestId]
                    val free = guest != null && p.guestId !in links && links.values.none { it.memberId == p.memberId }
                    if (free) links[p.guestId] = GuestLink(p.guestId, guest!!.name, p.memberId, e.by, e.hlc)
                }
                is Payload.GuestUnclaimed -> links.remove(p.guestId)
                // Who may write as whom: worked out in Devices.authorize.
                is Payload.DeviceApproved, is Payload.DeviceRemoved, is Payload.DeviceRestored -> Unit
            }
        }

        // A removed guest only disappears if nothing refers to it.
        val referenced = buildSet {
            expenses.values.forEach { x -> add(x.data.paidBy); addAll(x.data.split.memberIds()) }
            settlements.values.forEach { add(it.from); add(it.to) }
        }
        val everyone = linkedMapOf<String, Member>().apply {
            putAll(guests)
            putAll(members)
            auth.shared.forEach { (id, name) -> put(id, Member(id, name)) }
        }
        for ((id, g) in guests) {
            when {
                id in links -> Unit // counts as its member
                id in removedGuests && id !in referenced -> Unit
                id !in members -> members[id] = g
            }
        }
        fun resolve(id: String) = links[id]?.memberId ?: id

        val balances = mutableMapOf<String, Paise>()
        members.keys.forEach { balances[it] = 0 }
        fun add(id: String, delta: Paise) {
            val member = resolve(id)
            balances[member] = (balances[member] ?: 0) + delta
            if (member !in members) members[member] = everyone[member] ?: Member(member, "Unknown")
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
            links = links,
            everyone = everyone,
            devices = auth.owners,
            sharedDevices = auth.shared,
            ignored = auth.rejected,
            restores = auth.restores,
            proven = auth.proven,
            unclaimedGuests = auth.guests,
            approvals = auth.approvals,
            removedDevices = auth.removed,
        )
    }
}
