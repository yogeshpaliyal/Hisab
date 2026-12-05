package com.yogeshpaliyal.hisab.core

import kotlinx.serialization.Serializable

/**
 * Hybrid logical clock timestamp. Gives every event a total order that:
 *  - roughly follows wall-clock time, and
 *  - always respects causality (an edit made after seeing an event sorts after that event),
 *    even if a phone's clock is wrong.
 * [node] (the device id) breaks ties so two devices never produce equal timestamps.
 */
@Serializable
data class Hlc(val wallMillis: Long, val counter: Int, val node: String) : Comparable<Hlc> {
    override fun compareTo(other: Hlc): Int =
        compareValuesBy(this, other, Hlc::wallMillis, Hlc::counter, Hlc::node)
}

class HlcClock(
    private val node: String,
    private val now: () -> Long,
    start: Hlc? = null,
) {
    private var last: Hlc = start?.copy(node = node) ?: Hlc(0, 0, node)

    /** Timestamp for a new local event. */
    fun tick(): Hlc {
        val physical = now()
        last = if (physical > last.wallMillis) Hlc(physical, 0, node)
        else Hlc(last.wallMillis, last.counter + 1, node)
        return last
    }

    /** Merge a timestamp seen on an incoming event so later local events sort after it. */
    fun receive(remote: Hlc) {
        val physical = now()
        val wall = maxOf(physical, last.wallMillis, remote.wallMillis)
        val counter = when {
            wall == last.wallMillis && wall == remote.wallMillis -> maxOf(last.counter, remote.counter) + 1
            wall == last.wallMillis -> last.counter + 1
            wall == remote.wallMillis -> remote.counter + 1
            else -> 0
        }
        last = Hlc(wall, counter, node)
    }
}
