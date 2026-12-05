package com.yogeshpaliyal.hisab.sync

import com.yogeshpaliyal.hisab.core.Envelope
import com.yogeshpaliyal.hisab.core.Replica
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * 2: soft delete (expense_restored). 3: payment revert (settlement_reverted/_restored).
 * 4: people without the app (guest_added/_removed/_claimed/_unclaimed).
 * 5: device approval (device_approved/_removed/_restored, member_joined proof).
 * Older apps can't read newer events, so they're told to update instead.
 */
const val PROTOCOL_VERSION = 5

@Serializable
sealed interface SyncMessage {
    /** First message from both sides: who I am and what I already have. */
    @Serializable
    @SerialName("hello")
    data class Hello(
        val protocol: Int,
        val groupId: String,
        val deviceId: String,
        val displayName: String,
        val have: Map<String, Long>,
        /** The person behind this install (differs from [deviceId] after a restore). */
        val memberId: String? = null,
    ) : SyncMessage

    /** A batch of events the peer was missing. [last] marks the final batch. */
    @Serializable
    @SerialName("events")
    data class Events(val events: List<Envelope>, val last: Boolean) : SyncMessage

    @Serializable
    @SerialName("reject")
    data class Reject(val reason: String) : SyncMessage
}

/**
 * One sync exchange with one peer, independent of transport (TCP, Nearby, in-memory tests).
 *
 * Both sides are symmetric:
 *   1. send [start] (Hello with my version vector)
 *   2. on peer's Hello -> send every event the peer is missing, in batches
 *   3. on peer's Events -> store them
 *   Done when we've sent our last batch and received theirs.
 *
 * Events authored by *other* devices are sent too, which is how A's changes reach C via B.
 */
class SyncSession(
    private val replica: Replica,
    private val groupId: String,
    private val myName: String,
    private val batchSize: Int = 200,
) {
    var peerDeviceId: String? = null; private set

    /** The peer's member id (who they are in the group). */
    var peerMemberId: String? = null; private set
    var peerName: String? = null; private set
    /** The other app's sync version, from its hello (also when it differs from ours). */
    var peerProtocol: Int? = null; private set
    var receivedCount: Int = 0; private set

    /** The events this session brought in that weren't here before. */
    val received: MutableList<Envelope> = mutableListOf()
    var sentCount: Int = 0; private set
    var error: String? = null; private set

    private var sentAll = false
    private var gotAll = false

    val isFinished: Boolean get() = error != null || (sentAll && gotAll)

    fun start(): SyncMessage = SyncMessage.Hello(
        protocol = PROTOCOL_VERSION,
        groupId = groupId,
        deviceId = replica.deviceId,
        displayName = myName,
        have = replica.store.versionVector(),
        memberId = replica.memberId,
    )

    fun onMessage(message: SyncMessage): List<SyncMessage> = when (message) {
        is SyncMessage.Hello -> onHello(message)
        is SyncMessage.Events -> {
            check(peerDeviceId != null) { "Events before hello" }
            val accepted = replica.receiveAll(message.events)
            received += accepted
            receivedCount += accepted.size
            if (message.last) gotAll = true
            emptyList()
        }
        is SyncMessage.Reject -> {
            error = message.reason
            emptyList()
        }
    }

    private fun onHello(hello: SyncMessage.Hello): List<SyncMessage> {
        // Known even when the versions differ, so the app can say who needs to update.
        peerProtocol = hello.protocol
        if (hello.groupId == groupId) {
            peerName = hello.displayName
            peerMemberId = hello.memberId ?: hello.deviceId
        }
        val reason = when {
            hello.protocol != PROTOCOL_VERSION -> "Different app versions (protocol ${hello.protocol} vs $PROTOCOL_VERSION). Update Hisab on both phones."
            hello.groupId != groupId -> "Different group"
            hello.deviceId == replica.deviceId -> "Connected to myself"
            else -> null
        }
        if (reason != null) {
            error = reason
            return listOf(SyncMessage.Reject(reason))
        }
        peerDeviceId = hello.deviceId
        peerMemberId = hello.memberId ?: hello.deviceId
        peerName = hello.displayName

        val missing = replica.store.missingFrom(hello.have)
        sentCount = missing.size
        sentAll = true
        if (missing.isEmpty()) return listOf(SyncMessage.Events(emptyList(), last = true))
        val batches = missing.chunked(batchSize)
        return batches.mapIndexed { i, batch -> SyncMessage.Events(batch, last = i == batches.lastIndex) }
    }
}
