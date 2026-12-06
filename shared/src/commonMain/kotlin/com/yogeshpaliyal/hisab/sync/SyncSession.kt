package com.yogeshpaliyal.hisab.sync

import com.yogeshpaliyal.hisab.core.Payload
import com.yogeshpaliyal.hisab.core.Replica

/**
 * 2: soft delete (expense_restored). 3: payment revert (settlement_reverted/_restored).
 * 4: people without the app (guest_added/_removed/_claimed/_unclaimed).
 * 5: device approval (device_approved/_removed/_restored, member_joined proof).
 * Older apps can't read newer events, so they're told to update instead.
 */
const val PROTOCOL_VERSION = 5

/** One sync exchange for a Hisab group (Mela's session, with Hisab's events and version). */
typealias SyncSession = com.yogeshpaliyal.mela.SyncSession<Payload>

typealias SyncMessage = com.yogeshpaliyal.mela.SyncMessage

fun SyncSession(replica: Replica, groupId: String, myName: String, batchSize: Int = 200): SyncSession =
    com.yogeshpaliyal.mela.SyncSession(replica.log, Payload.serializer(), groupId, myName, PROTOCOL_VERSION, "Hisab", batchSize)
