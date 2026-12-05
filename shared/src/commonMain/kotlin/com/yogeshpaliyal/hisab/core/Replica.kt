package com.yogeshpaliyal.hisab.core

import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid

@OptIn(ExperimentalUuidApi::class)
fun randomId(): String = Uuid.random().toString()

/**
 * This device's copy of one group. All local changes go through here so they get a proper
 * (author, seq, hlc); incoming events from peers go through [receive].
 *
 * Not thread-safe: callers serialize access (see GroupController's mutex).
 */
class Replica(
    /** This install's id: the author of the events it writes. */
    val deviceId: String,
    val store: EventStore,
    now: () -> Long,
    private val newId: () -> String = ::randomId,
    /** The person using it: who expenses are paid by and split with. Same as [deviceId] unless restored. */
    val memberId: String = deviceId,
) {
    private val clock = HlcClock(deviceId, now, store.all().maxOfOrNull { it.hlc })

    fun state(): LedgerState = Ledger.project(store.all())

    fun createGroup(groupId: String, name: String, myName: String) {
        emit(Payload.GroupCreated(groupId, name))
        emit(Payload.MemberJoined(memberId, myName))
    }

    /** Renames the group for everyone in it. */
    fun renameGroup(name: String) {
        val trimmed = name.trim()
        require(trimmed.isNotEmpty()) { "Enter a name" }
        val state = state()
        val id = requireNotNull(state.groupId) { "Sync with a roommate first: the group's details haven't arrived yet" }
        emit(Payload.GroupCreated(id, trimmed, state.currency))
    }

    fun setMyName(name: String) {
        emit(Payload.MemberJoined(memberId, name))
    }

    fun addExpense(data: ExpenseData): String {
        SplitCalculator.validate(data.amount, data.split)?.let { throw IllegalArgumentException(it) }
        val id = newId()
        emit(Payload.ExpenseAdded(id, data))
        return id
    }

    fun editExpense(expenseId: String, data: ExpenseData) {
        SplitCalculator.validate(data.amount, data.split)?.let { throw IllegalArgumentException(it) }
        emit(Payload.ExpenseEdited(expenseId, data))
    }

    fun deleteExpense(expenseId: String) {
        emit(Payload.ExpenseDeleted(expenseId))
    }

    fun restoreExpense(expenseId: String) {
        emit(Payload.ExpenseRestored(expenseId))
    }

    fun revertSettlement(settlementId: String) {
        emit(Payload.SettlementReverted(settlementId))
    }

    fun restoreSettlement(settlementId: String) {
        emit(Payload.SettlementRestored(settlementId))
    }

    fun recordSettlement(from: String, to: String, amount: Paise, note: String = ""): String {
        require(amount > 0) { "Amount must be more than zero" }
        require(from != to) { "Pick two different people" }
        val id = newId()
        emit(Payload.SettlementRecorded(id, from, to, amount, note))
        return id
    }

    // ---- guests: people without the app -------------------------------------------------------

    fun addGuest(name: String): String {
        val trimmed = name.trim()
        require(trimmed.isNotEmpty()) { "Enter a name" }
        val id = newId()
        emit(Payload.GuestAdded(id, trimmed))
        return id
    }

    fun renameGuest(guestId: String, name: String) {
        val trimmed = name.trim()
        require(trimmed.isNotEmpty()) { "Enter a name" }
        require(state().everyone[guestId]?.isGuest == true) { "Not a guest" }
        emit(Payload.GuestAdded(guestId, trimmed))
    }

    fun removeGuest(guestId: String) {
        val state = state()
        require(state.everyone[guestId]?.isGuest == true) { "Not a guest" }
        val used = state.expenses.any { guestId == it.data.paidBy || guestId in it.data.split.memberIds() } ||
            state.settlements.any { it.from == guestId || it.to == guestId }
        require(!used) { "They're in expenses or payments, so they can't be removed" }
        emit(Payload.GuestRemoved(guestId))
    }

    /** "That guest is me." */
    fun claimGuest(guestId: String) {
        val state = state()
        require(state.members[guestId]?.isGuest == true) { "That person isn't an unlinked guest any more" }
        require(state.linkFor(memberId) == null) { "You're already linked to someone added before you joined" }
        emit(Payload.GuestClaimed(guestId, memberId))
    }

    fun unclaimGuest(guestId: String) {
        require(guestId in state().links) { "Not linked" }
        emit(Payload.GuestUnclaimed(guestId))
    }

    /** Applies events from a peer. Returns how many were new. */
    fun receive(events: List<Envelope>): Int = receiveAll(events).size

    /** Applies events from a peer. Returns the ones that were new. */
    fun receiveAll(events: List<Envelope>): List<Envelope> {
        val accepted = store.append(events)
        accepted.forEach { clock.receive(it.hlc) }
        return accepted
    }

    private fun emit(payload: Payload): Envelope {
        val seq = (store.versionVector()[deviceId] ?: 0L) + 1
        val envelope = Envelope(newId(), deviceId, seq, clock.tick(), payload, member = memberId.takeIf { it != deviceId })
        check(store.append(listOf(envelope)).size == 1) { "Local event rejected" }
        return envelope
    }
}
