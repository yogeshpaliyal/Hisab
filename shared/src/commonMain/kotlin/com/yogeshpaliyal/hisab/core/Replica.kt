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
    /**
     * Who this device writes as in this group: the person using it, an approved identity, or a
     * shared device ([Devices.sharedId]). Same as [deviceId] unless restored or approved.
     */
    var memberId: String = deviceId,
    /** The person's own identity secret, only when [memberId] is this person's own id (proves restores). */
    var secret: String? = null,
) {
    private val clock = HlcClock(deviceId, now, store.all().maxOfOrNull { it.hlc })

    fun state(): LedgerState = Ledger.project(store.all())

    fun createGroup(groupId: String, name: String, myName: String) {
        emit(Payload.GroupCreated(groupId, name))
        emit(Payload.MemberJoined(memberId, myName, proof = proofFor(groupId, 0)))
    }

    /** The proof hash for this person's next restore in this group (null without the secret). */
    private fun proofFor(groupId: String?, restores: Int): String? {
        val s = secret ?: return null
        if (groupId == null || Devices.isShared(memberId)) return null
        return Devices.proofOf(Devices.restoreStep(s, groupId, restores))
    }

    /** Whether this device may write here yet (approved, or its own new identity). */
    fun canWrite(): Boolean = state().canWrite(memberId, deviceId)

    /** This device's approval code in this group. */
    fun myCode(): String? = state().groupId?.let { Devices.codeOf(it, deviceId) }

    /**
     * After restoring from the person's own backup: take back their identity on this new
     * install by revealing the next step of their restore chain. Returns false if not possible.
     */
    fun restoreIdentity(): Boolean {
        val s = secret ?: return false
        val state = state()
        val groupId = state.groupId ?: return false
        if (state.canWrite(memberId, deviceId) || memberId !in state.proven) return false
        val n = state.restores[memberId] ?: 0
        emitUnchecked(
            Payload.DeviceRestored(
                memberId,
                reveal = Devices.restoreStep(s, groupId, n),
                nextProof = Devices.proofOf(Devices.restoreStep(s, groupId, n + 1)),
            ),
        )
        return state().canWrite(memberId, deviceId)
    }

    /** Lets the device showing [code] write as [asId] (a member or a guest), or as a shared device. */
    fun approveDevice(code: String, asId: String?, sharedName: String?) {
        require(!Devices.isShared(memberId)) { "Approve from a person's phone, not a shared device" }
        val digits = code.filter { it.isDigit() }
        require(digits.length == 6) { "Enter the 6-digit code shown on the new device" }
        val state = state()
        if (sharedName == null) {
            require(asId != null && (asId in state.members)) { "Pick who the device belongs to" }
        } else {
            require(sharedName.isNotBlank()) { "Name the shared device, like \"Kitchen tablet\"" }
        }
        emit(Payload.DeviceApproved(digits, asId ?: "shared", sharedName?.trim()))
    }

    /** Stops [installId] writing as [memberId] (a lost phone, a device that changed hands). */
    fun removeDevice(installId: String, memberId: String) {
        require(state().devices[memberId]?.contains(installId) == true) { "That device isn't approved" }
        emit(Payload.DeviceRemoved(installId, memberId))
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
        val state = state()
        emit(Payload.MemberJoined(memberId, name, proof = proofFor(state.groupId, state.restores[memberId] ?: 0)))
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
        state().members.let { m -> require(from in m && to in m) { "Pick who paid and who received" } }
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
        // Writing before this device may would just be ignored by every phone.
        if (payload !is Payload.GroupCreated || state().groupId != null) {
            require(state().canWrite(memberId, deviceId)) { "This device isn't approved yet. Ask a member to approve its code." }
        }
        return emitUnchecked(payload)
    }

    private fun emitUnchecked(payload: Payload): Envelope {
        val seq = (store.versionVector()[deviceId] ?: 0L) + 1
        val envelope = Envelope(newId(), deviceId, seq, clock.tick(), payload, member = memberId.takeIf { it != deviceId })
        check(store.append(listOf(envelope)).size == 1) { "Local event rejected" }
        return envelope
    }
}
