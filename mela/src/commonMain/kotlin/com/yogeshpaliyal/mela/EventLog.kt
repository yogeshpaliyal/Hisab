package com.yogeshpaliyal.mela

/**
 * This device's copy of one group's log: writes local events with a proper (author, seq, hlc)
 * and merges events from peers. Apps build their state by folding [EventStore.all] (sorted by
 * [Envelope.hlc]) and wrap this with their own actions.
 *
 * Not thread-safe: callers serialize access (for example with a Mutex).
 */
class EventLog<P>(
    /** This install's id: the author of the events it writes. */
    val deviceId: String,
    val store: EventStore<P>,
    now: () -> Long,
    private val newId: () -> String = ::randomId,
    /** Who this device writes as (the person); same as [deviceId] unless restored or approved. */
    var memberId: String = deviceId,
) {
    private val clock = HlcClock(deviceId, now, store.all().maxOfOrNull { it.hlc })

    /** Writes a local event and returns it. */
    fun write(payload: P): Envelope<P> {
        val seq = (store.versionVector()[deviceId] ?: 0L) + 1
        val envelope = Envelope(newId(), deviceId, seq, clock.tick(), payload, member = memberId.takeIf { it != deviceId })
        check(store.append(listOf(envelope)).size == 1) { "Local event rejected" }
        return envelope
    }

    /** Merges events from a peer or a file. Returns the ones that were new. */
    fun receiveAll(events: List<Envelope<P>>): List<Envelope<P>> {
        val accepted = store.append(events)
        accepted.forEach { clock.receive(it.hlc) }
        return accepted
    }
}
