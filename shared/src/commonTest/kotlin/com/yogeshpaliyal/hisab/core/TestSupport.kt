package com.yogeshpaliyal.hisab.core

import com.yogeshpaliyal.hisab.sync.SyncMessage
import com.yogeshpaliyal.hisab.sync.SyncSession

const val GROUP = "group-1"

/** A fake wall clock each test can move by hand (and set wrong on purpose). */
class FakeClock(var millis: Long = 1_000_000L) {
    fun now(): Long = millis
}

private var idCounter = 0
fun testIds(prefix: String): () -> String = { "$prefix-${++idCounter}" }

fun device(id: String, clock: FakeClock = FakeClock()): Replica =
    Replica(id, InMemoryEventStore(), clock::now, testIds(id))

/** Runs a full sync between two replicas, passing messages in memory like a socket would. */
fun syncInMemory(a: Replica, b: Replica): Pair<SyncSession, SyncSession> {
    val sa = SyncSession(a, GROUP, a.deviceId)
    val sb = SyncSession(b, GROUP, b.deviceId)
    val toB = ArrayDeque<SyncMessage>(listOf(sa.start()))
    val toA = ArrayDeque<SyncMessage>(listOf(sb.start()))
    var guard = 0
    while ((toA.isNotEmpty() || toB.isNotEmpty()) && guard++ < 10_000) {
        toB.removeFirstOrNull()?.let { toA += sb.onMessage(it) }
        toA.removeFirstOrNull()?.let { toB += sa.onMessage(it) }
    }
    check(sa.isFinished && sb.isFinished) { "sync did not finish" }
    return sa to sb
}

fun equal(vararg members: String) = Split.Equal(members.toList())

fun expense(desc: String, rupees: Long, paidBy: String, split: Split, at: Long = 0) =
    ExpenseData(desc, rupees * 100, paidBy, split, at)
