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
    val deviceId: String,
    val store: EventStore,
    now: () -> Long,
    private val newId: () -> String = ::randomId,
) {
    private val clock = HlcClock(deviceId, now, store.all().maxOfOrNull { it.hlc })

    fun state(): LedgerState = Ledger.project(store.all())

    fun createGroup(groupId: String, name: String, myName: String) {
        emit(Payload.GroupCreated(groupId, name))
        emit(Payload.MemberJoined(deviceId, myName))
    }

    fun setMyName(name: String) {
        emit(Payload.MemberJoined(deviceId, name))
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

    fun recordSettlement(from: String, to: String, amount: Paise, note: String = ""): String {
        require(amount > 0) { "Amount must be more than zero" }
        require(from != to) { "Pick two different people" }
        val id = newId()
        emit(Payload.SettlementRecorded(id, from, to, amount, note))
        return id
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
        val seq = (store.versionVector()[deviceId] ?: 0L) + 1
        val envelope = Envelope(newId(), deviceId, seq, clock.tick(), payload)
        check(store.append(listOf(envelope)).size == 1) { "Local event rejected" }
        return envelope
    }
}
