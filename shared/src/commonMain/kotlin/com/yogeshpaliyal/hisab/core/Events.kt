package com.yogeshpaliyal.hisab.core

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * One immutable entry in a group's log. Events are never changed or removed;
 * edits and deletes are new events.
 *
 * (author, seq) is unique and gap-free per author: an install's events are numbered 1, 2, 3…
 * The author is the install, not the person: a phone restored from a backup gets a new
 * author id (while keeping the person's member id), so it can never reuse a number that
 * the old phone already gave out after the backup was taken.
 * That is what makes the version vector ("I have A up to 5, B up to 2") enough to know
 * exactly which events a peer is missing.
 */
@Serializable
data class Envelope(
    val id: String,
    /** The install that wrote it; numbers its events 1, 2, 3… */
    val author: String,
    val seq: Long,
    val hlc: Hlc,
    val payload: Payload,
    /** The person (member id) it's from, when that differs from [author] (e.g. after a restore). */
    val member: String? = null,
) {
    /** Who made this change, as a group member. */
    val by: String get() = member ?: author
}

@Serializable
sealed interface Payload {
    /**
     * Creates the group; sent again with the same id to rename it (the latest name wins).
     * Reusing this event keeps renames readable by older app versions, which just keep the
     * first name.
     */
    @Serializable
    @SerialName("group_created")
    data class GroupCreated(val groupId: String, val name: String, val currency: String = "INR") : Payload

    /**
     * Also used to rename: the latest MemberJoined for a memberId wins.
     * [proof] (since version 5) is the hash a restored phone of this person can later prove
     * with (see [DeviceRestored]); only the person's own phone sends it.
     */
    @Serializable
    @SerialName("member_joined")
    data class MemberJoined(val memberId: String, val name: String, val proof: String? = null) : Payload

    @Serializable
    @SerialName("expense_added")
    data class ExpenseAdded(val expenseId: String, val expense: ExpenseData) : Payload

    /** Full replacement of the expense; the latest edit (by HLC) wins. */
    @Serializable
    @SerialName("expense_edited")
    data class ExpenseEdited(val expenseId: String, val expense: ExpenseData) : Payload

    /**
     * Soft delete: the expense stays (shown crossed out) but stops counting. Edits made to a
     * deleted expense don't bring it back; only [ExpenseRestored] does. Between a delete and a
     * restore of the same expense, the later one (by HLC) wins.
     */
    @Serializable
    @SerialName("expense_deleted")
    data class ExpenseDeleted(val expenseId: String) : Payload

    @Serializable
    @SerialName("expense_restored")
    data class ExpenseRestored(val expenseId: String) : Payload

    /** "from paid to" outside the app (cash/UPI), recorded so balances move. */
    @Serializable
    @SerialName("settlement_recorded")
    data class SettlementRecorded(
        val settlementId: String,
        val from: String,
        val to: String,
        val amount: Paise,
        val note: String = "",
    ) : Payload

    /** A payment recorded by mistake: it stays listed (crossed out) and stops counting. */
    @Serializable
    @SerialName("settlement_reverted")
    data class SettlementReverted(val settlementId: String) : Payload

    /** Undoes [SettlementReverted]; between the two, the later (by HLC) wins. */
    @Serializable
    @SerialName("settlement_restored")
    data class SettlementRestored(val settlementId: String) : Payload

    /**
     * Someone without the app, added by a member ("guest"). The id is random, like a member id,
     * so phones adding guests offline never clash. Sent again with the same id to rename.
     */
    @Serializable
    @SerialName("guest_added")
    data class GuestAdded(val guestId: String, val name: String) : Payload

    /** Hides a guest that nothing refers to (a guest with expenses or payments stays). */
    @Serializable
    @SerialName("guest_removed")
    data class GuestRemoved(val guestId: String) : Payload

    /**
     * "That guest is me": everything recorded for [guestId] now counts as [memberId]'s.
     * The first claim (by HLC) of an unclaimed guest wins; a member links at most one guest.
     */
    @Serializable
    @SerialName("guest_claimed")
    data class GuestClaimed(val guestId: String, val memberId: String) : Payload

    /** Undoes a wrong [GuestClaimed]: the guest is separate again. */
    @Serializable
    @SerialName("guest_unclaimed")
    data class GuestUnclaimed(val guestId: String) : Payload

    /**
     * A member approved another device: the device showing [code] may now write as [asId]
     * (an existing member, or a guest it turns into), or, with [sharedName], as a shared
     * household device that isn't a person.
     */
    @Serializable
    @SerialName("device_approved")
    data class DeviceApproved(val code: String, val asId: String, val sharedName: String? = null) : Payload

    /** A device (install) of [memberId] is removed: what it writes from now on is ignored. */
    @Serializable
    @SerialName("device_removed")
    data class DeviceRemoved(val installId: String, val memberId: String) : Payload

    /**
     * A phone restored from the person's own backup takes over [memberId]: [reveal] matches the
     * hash the person published, and [nextProof] is the hash for the next restore.
     */
    @Serializable
    @SerialName("device_restored")
    data class DeviceRestored(val memberId: String, val reveal: String, val nextProof: String) : Payload
}

@Serializable
data class ExpenseData(
    val description: String,
    val amount: Paise,
    val paidBy: String,
    val split: Split,
    val spentAtMillis: Long,
)
