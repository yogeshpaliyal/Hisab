package com.yogeshpaliyal.hisab.core

import kotlin.io.encoding.Base64

/**
 * Which device (install) may write as whom, worked out from the log itself so every phone
 * agrees. This is an app-level check: it stops mix-ups and casual impersonation inside a group
 * (everyone holds the group key, so a deliberately modified app could still get around it).
 *
 * Rules, applied in HLC order:
 *  - The first device to write as a person owns that identity ("I'm new here", or the creator).
 *  - Until the person publishes a proof (their first [Payload.MemberJoined] since version 5),
 *    any device writing as them is accepted, so groups from older versions keep working.
 *  - After that, another device may write as them only once a device of any member approves
 *    its code ([Payload.DeviceApproved]), or it proves it is the person's restored phone
 *    ([Payload.DeviceRestored]).
 *  - Shared devices write as "shared:<install>", and a device taking over someone added without
 *    the app writes as that guest; both need an approval too.
 *  - A removed device ([Payload.DeviceRemoved]) can't write any more.
 * Changes that break these rules are ignored, and counted per identity so the app can say so.
 */
object Devices {
    const val SHARED_PREFIX = "shared:"

    fun sharedId(installId: String) = SHARED_PREFIX + installId
    fun isShared(id: String) = id.startsWith(SHARED_PREFIX)

    /** The 6-digit code a device shows for approval: tied to this group and this install. */
    fun codeOf(groupId: String, installId: String): String {
        val h = Sha256.hash("hisab-device:$groupId:$installId".encodeToByteArray())
        val n = ((h[0].toLong() and 0xff) shl 24) or ((h[1].toLong() and 0xff) shl 16) or
            ((h[2].toLong() and 0xff) shl 8) or (h[3].toLong() and 0xff)
        return (n % 1_000_000).toString().padStart(6, '0')
    }

    /** Step [n] of a person's restore chain in one group: revealed on the n-th restore. */
    fun restoreStep(secret: String, groupId: String, n: Int): String =
        Base64.UrlSafe.encode(Sha256.hash("hisab-restore:$secret:$groupId:$n".encodeToByteArray()))

    fun proofOf(step: String): String = Base64.UrlSafe.encode(Sha256.hash(step.encodeToByteArray()))

    class Result(
        val valid: List<Envelope>,
        /** Identity → the installs allowed to write as it. */
        val owners: Map<String, Set<String>>,
        /** Shared device id → its name. */
        val shared: Map<String, String>,
        /** Identity → how many changes were ignored because a device wasn't allowed. */
        val rejected: Map<String, Int>,
        /** Person → how many times a restored phone took over (picks the next restore step). */
        val restores: Map<String, Int>,
        /** People who published a proof: other devices need an approval to write as them. */
        val proven: Set<String>,
        /** Identities added without the app and not taken over yet. */
        val guests: Set<String>,
        /** Approvals by code (the device may not have written anything yet). */
        val approvals: Map<String, Payload.DeviceApproved>,
        /** Removed devices, as "identity|install". */
        val removed: Set<String>,
    )

    fun authorize(events: List<Envelope>): Result {
        val sorted = events.sortedBy { it.hlc }
        val groupId = sorted.firstNotNullOfOrNull { (it.payload as? Payload.GroupCreated)?.groupId } ?: ""
        val owners = mutableMapOf<String, MutableSet<String>>()
        val proofs = mutableMapOf<String, String>()
        val restores = mutableMapOf<String, Int>()
        val approvals = mutableMapOf<String, Payload.DeviceApproved>() // code → approval
        val shared = mutableMapOf<String, String>()
        val removed = mutableSetOf<String>() // "member|install"
        val rejected = mutableMapOf<String, Int>()
        val guests = mutableSetOf<String>()
        val valid = ArrayList<Envelope>(sorted.size)

        fun owns(id: String, install: String) = owners[id]?.contains(install) == true && "$id|$install" !in removed

        for (e in sorted) {
            val id = e.by
            val install = e.author
            val p = e.payload
            val ok = when {
                owns(id, install) -> true
                "$id|$install" in removed -> false
                // A restored phone proving it's the person's own.
                p is Payload.DeviceRestored && p.memberId == id && proofs[id]?.let { proofOf(p.reveal) == it } == true -> {
                    owners.getOrPut(id) { mutableSetOf() } += install
                    true
                }
                // Approved by a member: the approval names this device's code.
                approvals[codeOf(groupId, install)]?.let { a -> if (isShared(id)) a.sharedName != null else a.asId == id } == true -> {
                    owners.getOrPut(id) { mutableSetOf() } += install
                    if (isShared(id)) shared[id] = approvals[codeOf(groupId, install)]!!.sharedName!!
                    true
                }
                // Shared devices and people added without the app always need an approval.
                isShared(id) || id in guests -> false
                // Nobody has written as this person yet, or they haven't published a proof yet
                // (groups from before version 5): accept and remember.
                owners[id].isNullOrEmpty() || id !in proofs -> {
                    owners.getOrPut(id) { mutableSetOf() } += install
                    true
                }
                else -> false
            }
            if (!ok) {
                rejected[id] = (rejected[id] ?: 0) + 1
                continue
            }
            valid += e
            when (p) {
                is Payload.MemberJoined -> if (p.memberId == id && p.proof != null && id !in proofs) proofs[id] = p.proof
                is Payload.DeviceRestored -> {
                    proofs[id] = p.nextProof
                    restores[id] = (restores[id] ?: 0) + 1
                }
                // Only a person's device (not a shared one) approves or removes devices.
                is Payload.DeviceApproved -> if (!isShared(id)) approvals[p.code] = p
                is Payload.DeviceRemoved -> if (!isShared(id)) removed += "${p.memberId}|${p.installId}"
                is Payload.GuestAdded -> if (owners[p.guestId].isNullOrEmpty()) guests += p.guestId
                else -> Unit
            }
        }
        return Result(
            valid = valid,
            owners = owners.mapValues { (id, set) -> set.filterTo(mutableSetOf()) { "$id|$it" !in removed } },
            shared = shared,
            rejected = rejected,
            restores = restores,
            proven = proofs.keys,
            guests = guests.filterTo(mutableSetOf()) { owners[it].isNullOrEmpty() },
            approvals = approvals,
            removed = removed,
        )
    }
}
