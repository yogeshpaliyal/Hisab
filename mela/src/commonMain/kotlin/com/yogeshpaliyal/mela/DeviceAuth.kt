package com.yogeshpaliyal.mela

import kotlin.io.encoding.Base64

/** A member approved the device showing [code] to write as [asId], or as a shared device named [sharedName]. */
data class Approval(val code: String, val asId: String, val sharedName: String? = null)

/** A device (install) of [memberId] was removed. */
data class Removal(val installId: String, val memberId: String)

/** A restored phone took back [memberId] by revealing [reveal]; [nextProof] is for next time. */
data class Restore(val memberId: String, val reveal: String, val nextProof: String)

/**
 * How [DeviceAuth] reads the app's own events: which ones create the group, publish a
 * person's proof, approve, remove or restore devices, or add someone without the app.
 * Return null for events that aren't that kind.
 */
interface DeviceEvents<P> {
    fun groupCreated(p: P): String?
    /** The proof hash a person publishes about themselves (with the id it's for). */
    fun proof(p: P): Pair<String, String>?
    fun approval(p: P): Approval?
    fun removal(p: P): Removal?
    fun restore(p: P): Restore?
    /** Someone added by others, without the app (needs an approval to be taken over). */
    fun guestAdded(p: P): String?
}

/**
 * Which device (install) may write as whom, worked out from the log itself so every phone
 * agrees. This is an app-level check: it stops mix-ups and casual impersonation inside a group
 * (everyone holds the group key, so a deliberately modified app could still get around it).
 *
 * Rules, applied in HLC order:
 *  - The first device to write as a person owns that identity ("I'm new here", or the creator).
 *  - Until the person publishes a proof (see [DeviceEvents.proof]),
 *    any device writing as them is accepted, so groups from older versions keep working.
 *  - After that, another device may write as them only once a device of any member approves
 *    its code ([DeviceEvents.approval]), or it proves it is the person's restored phone
 *    ([DeviceEvents.restore]).
 *  - Shared devices write as "shared:<install>", and a device taking over someone added without
 *    the app writes as that guest; both need an approval too.
 *  - A removed device ([DeviceEvents.removal]) can't write any more.
 * Changes that break these rules are ignored, and counted per identity so the app can say so.
 */
class DeviceAuth<P>(
    /** Salts codes and restore steps; keep it fixed forever. */
    private val namespace: String,
    private val events: DeviceEvents<P>,
) {
    val SHARED_PREFIX = "shared:"

    fun sharedId(installId: String) = SHARED_PREFIX + installId
    fun isShared(id: String) = id.startsWith(SHARED_PREFIX)

    /** The 6-digit code a device shows for approval: tied to this group and this install. */
    fun codeOf(groupId: String, installId: String): String {
        val h = Sha256.hash("$namespace-device:$groupId:$installId".encodeToByteArray())
        val n = ((h[0].toLong() and 0xff) shl 24) or ((h[1].toLong() and 0xff) shl 16) or
            ((h[2].toLong() and 0xff) shl 8) or (h[3].toLong() and 0xff)
        return (n % 1_000_000).toString().padStart(6, '0')
    }

    /** Step [n] of a person's restore chain in one group: revealed on the n-th restore. */
    fun restoreStep(secret: String, groupId: String, n: Int): String =
        Base64.UrlSafe.encode(Sha256.hash("$namespace-restore:$secret:$groupId:$n".encodeToByteArray()))

    fun proofOf(step: String): String = Base64.UrlSafe.encode(Sha256.hash(step.encodeToByteArray()))

    class Result<P>(
        val valid: List<Envelope<P>>,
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
        val approvals: Map<String, Approval>,
        /** Removed devices, as "identity|install". */
        val removed: Set<String>,
    )

    fun authorize(all: List<Envelope<P>>): Result<P> {
        val sorted = all.sortedBy { it.hlc }
        val groupId = sorted.firstNotNullOfOrNull { events.groupCreated(it.payload) } ?: ""
        val owners = mutableMapOf<String, MutableSet<String>>()
        val proofs = mutableMapOf<String, String>()
        val restores = mutableMapOf<String, Int>()
        val approvals = mutableMapOf<String, Approval>() // code → approval
        val shared = mutableMapOf<String, String>()
        val removed = mutableSetOf<String>() // "member|install"
        val rejected = mutableMapOf<String, Int>()
        val guests = mutableSetOf<String>()
        val valid = ArrayList<Envelope<P>>(sorted.size)

        fun owns(id: String, install: String) = owners[id]?.contains(install) == true && "$id|$install" !in removed

        for (e in sorted) {
            val id = e.by
            val install = e.author
            val p = e.payload
            val ok = when {
                owns(id, install) -> true
                "$id|$install" in removed -> false
                // A restored phone proving it's the person's own.
                events.restore(p)?.let { r -> r.memberId == id && proofs[id]?.let { proofOf(r.reveal) == it } == true } == true -> {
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
            events.proof(p)?.let { (who, proof) -> if (who == id && id !in proofs) proofs[id] = proof }
            events.restore(p)?.let { r ->
                proofs[id] = r.nextProof
                restores[id] = (restores[id] ?: 0) + 1
            }
            // Only a person's device (not a shared one) approves or removes devices.
            if (!isShared(id)) {
                events.approval(p)?.let { approvals[it.code] = it }
                events.removal(p)?.let { removed += "${it.memberId}|${it.installId}" }
            }
            events.guestAdded(p)?.let { g -> if (owners[g].isNullOrEmpty()) guests += g }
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
