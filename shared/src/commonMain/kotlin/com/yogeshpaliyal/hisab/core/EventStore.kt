package com.yogeshpaliyal.hisab.core

/** authorDeviceId -> highest seq we hold from that author (all lower seqs are held too). */
typealias VersionVector = Map<String, Long>

interface EventStore {
    fun all(): List<Envelope>
    fun versionVector(): VersionVector

    /** Events the holder of [peer] doesn't have yet, ordered by (author, seq). */
    fun missingFrom(peer: VersionVector): List<Envelope>

    /**
     * Adds events it doesn't already have. Duplicates are ignored, and an event is only
     * accepted if it's the next seq for its author (no gaps). Returns the newly accepted ones.
     */
    fun append(events: List<Envelope>): List<Envelope>
}

open class InMemoryEventStore(initial: List<Envelope> = emptyList()) : EventStore {
    private val byAuthor = mutableMapOf<String, MutableList<Envelope>>()

    init {
        insert(initial)
    }

    override fun all(): List<Envelope> = byAuthor.values.flatten()

    override fun versionVector(): VersionVector = byAuthor.mapValues { it.value.size.toLong() }

    override fun missingFrom(peer: VersionVector): List<Envelope> =
        byAuthor.entries
            .sortedBy { it.key }
            .flatMap { (author, events) ->
                val have = peer[author] ?: 0L
                if (have >= events.size) emptyList() else events.subList(have.toInt(), events.size).toList()
            }

    override fun append(events: List<Envelope>): List<Envelope> {
        val accepted = insert(events)
        if (accepted.isNotEmpty()) onAccepted(accepted)
        return accepted
    }

    /** Hook for persistent stores; called with the newly accepted events, in order. */
    protected open fun onAccepted(events: List<Envelope>) {}

    private fun insert(events: List<Envelope>): List<Envelope> {
        val accepted = mutableListOf<Envelope>()
        for (e in events.sortedWith(compareBy(Envelope::author, Envelope::seq))) {
            val list = byAuthor.getOrPut(e.author) { mutableListOf() }
            when {
                e.seq <= list.size -> Unit // already have it
                e.seq == list.size + 1L -> { list += e; accepted += e }
                else -> Unit // gap: the sender will include the missing ones next time
            }
        }
        return accepted
    }
}
