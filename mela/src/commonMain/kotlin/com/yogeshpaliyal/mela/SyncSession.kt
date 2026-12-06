package com.yogeshpaliyal.mela

import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement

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

    /** A batch of events the peer was missing (encoded envelopes). [last] marks the final batch. */
    @Serializable
    @SerialName("events")
    data class Events(val events: List<JsonElement>, val last: Boolean) : SyncMessage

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
class SyncSession<P>(
    private val log: EventLog<P>,
    /** Serializer of the app's event type. */
    payload: KSerializer<P>,
    private val groupId: String,
    private val myName: String,
    /** The app's sync version: both sides must match (bump it when you add event types). */
    private val protocol: Int,
    /** Shown in the "different versions" message, e.g. "Update Hisab on both phones". */
    private val appName: String,
    private val batchSize: Int = 200,
) {
    private val envelopes = Envelope.serializer(payload)

    var peerDeviceId: String? = null; private set

    /** The peer's member id (who they are in the group). */
    var peerMemberId: String? = null; private set
    var peerName: String? = null; private set
    /** The other app's sync version, from its hello (also when it differs from ours). */
    var peerProtocol: Int? = null; private set
    var receivedCount: Int = 0; private set

    /** The events this session brought in that weren't here before. */
    val received: MutableList<Envelope<P>> = mutableListOf()
    var sentCount: Int = 0; private set
    var error: String? = null; private set

    private var sentAll = false
    private var gotAll = false

    val isFinished: Boolean get() = error != null || (sentAll && gotAll)

    fun start(): SyncMessage = SyncMessage.Hello(
        protocol = protocol,
        groupId = groupId,
        deviceId = log.deviceId,
        displayName = myName,
        have = log.store.versionVector(),
        memberId = log.memberId,
    )

    fun onMessage(message: SyncMessage): List<SyncMessage> = when (message) {
        is SyncMessage.Hello -> onHello(message)
        is SyncMessage.Events -> {
            check(peerDeviceId != null) { "Events before hello" }
            val accepted = log.receiveAll(message.events.map { MelaJson.json.decodeFromJsonElement(envelopes, it) })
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
            hello.protocol != protocol -> "Different app versions (protocol ${hello.protocol} vs $protocol). Update $appName on both phones."
            hello.groupId != groupId -> "Different group"
            hello.deviceId == log.deviceId -> "Connected to myself"
            else -> null
        }
        if (reason != null) {
            error = reason
            return listOf(SyncMessage.Reject(reason))
        }
        peerDeviceId = hello.deviceId
        peerMemberId = hello.memberId ?: hello.deviceId
        peerName = hello.displayName

        val missing = log.store.missingFrom(hello.have)
        sentCount = missing.size
        sentAll = true
        if (missing.isEmpty()) return listOf(SyncMessage.Events(emptyList(), last = true))
        val batches = missing.chunked(batchSize)
        return batches.mapIndexed { i, batch ->
            SyncMessage.Events(batch.map { MelaJson.json.encodeToJsonElement(envelopes, it) }, last = i == batches.lastIndex)
        }
    }
}
