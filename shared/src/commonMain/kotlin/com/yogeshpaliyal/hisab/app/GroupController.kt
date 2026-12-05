package com.yogeshpaliyal.hisab.app

import com.yogeshpaliyal.hisab.core.ExpenseData
import com.yogeshpaliyal.hisab.core.LedgerState
import com.yogeshpaliyal.hisab.core.Paise
import com.yogeshpaliyal.hisab.core.Replica
import com.yogeshpaliyal.hisab.platform.GroupCipher
import com.yogeshpaliyal.hisab.platform.Peer
import com.yogeshpaliyal.hisab.platform.PeerDiscovery
import com.yogeshpaliyal.hisab.platform.PeerListener
import com.yogeshpaliyal.hisab.storage.FileEventStore
import com.yogeshpaliyal.hisab.sync.GroupInvite
import com.yogeshpaliyal.hisab.sync.Invites
import com.yogeshpaliyal.hisab.sync.LanSyncServer
import com.yogeshpaliyal.hisab.sync.LanTransport
import com.yogeshpaliyal.hisab.sync.SyncSession
import io.ktor.network.sockets.Socket
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

data class PeerStatus(
    val serviceName: String,
    val deviceId: String?,
    val name: String?,
    val lastSyncedAtMillis: Long?,
    val lastResult: String,
)

data class GroupUiState(
    val info: GroupInfo,
    val myId: String,
    val ledger: LedgerState,
    val inviteCode: String,
    val syncOn: Boolean = false,
    val peers: List<PeerStatus> = emptyList(),
)

/**
 * Runs on a single-threaded scope (see HisabApp), so the maps below need no locking;
 * [lock] only guards the replica across suspension points during a sync.
 *
 * Everything for one open group: local edits, and syncing with roommates on the same Wi-Fi.
 *
 * While sync is on, this phone listens on a TCP port, advertises it over mDNS, and looks for
 * other phones advertising the same group. Only the phone with the smaller id dials, so two
 * phones don't connect to each other twice; "Sync now" dials everyone regardless.
 */
class GroupController internal constructor(
    private val scope: CoroutineScope,
    private val dispatcher: CoroutineDispatcher,
    val info: GroupInfo,
    private val me: () -> DeviceIdentity,
    store: FileEventStore,
    private val cipher: GroupCipher,
    private val discovery: PeerDiscovery,
    private val now: () -> Long,
) {
    private val lock = Mutex()
    private val replica = Replica(me().id, store, now)
    private val myShortId = me().id.take(8)
    private val servicePrefix = "hisab-${info.groupId.take(8)}-"

    private val peers = mutableMapOf<String, Peer>()
    private val status = mutableMapOf<String, PeerStatus>()
    private val server = LanSyncServer(scope) { socket -> runSession(socket, serviceName = null) }
    private var periodicJob: Job? = null

    private val _state = MutableStateFlow(
        GroupUiState(
            info = info,
            myId = me().id,
            ledger = replica.state(),
            inviteCode = Invites.encode(GroupInvite(groupId = info.groupId, name = info.name, key = info.key)),
        ),
    )
    val state: StateFlow<GroupUiState> = _state

    // ---- local changes -------------------------------------------------------------------

    /** Returns an error message, or null on success. */
    suspend fun addExpense(data: ExpenseData): String? = change { replica.addExpense(data) }
    suspend fun editExpense(id: String, data: ExpenseData): String? = change { replica.editExpense(id, data) }
    suspend fun deleteExpense(id: String): String? = change { replica.deleteExpense(id) }
    suspend fun recordPayment(from: String, to: String, amount: Paise): String? =
        change { replica.recordSettlement(from, to, amount) }
    suspend fun announceName(name: String): String? = change { replica.setMyName(name) }

    private suspend fun change(block: () -> Unit): String? = withContext(dispatcher) {
        val error = lock.withLock {
            try { block(); null } catch (e: IllegalArgumentException) { e.message ?: "Invalid" }
        }
        if (error == null) {
            refresh()
            if (_state.value.syncOn) scope.launch { syncWithAll(onlyIfInitiator = false) }
        }
        error
    }

    private suspend fun refresh() {
        val ledger = lock.withLock { replica.state() }
        _state.update { it.copy(ledger = ledger, peers = status.values.sortedBy { p -> p.name ?: p.serviceName }) }
    }

    // ---- sync ------------------------------------------------------------------------------

    fun startSync() {
        if (_state.value.syncOn) return
        _state.update { it.copy(syncOn = true) }
        scope.launch {
            refresh()
            val port = server.start()
            discovery.advertise(servicePrefix + myShortId, port)
            discovery.browse(object : PeerListener {
                // Called on platform threads: hop onto our single-threaded scope.
                override fun onPeerFound(peer: Peer) {
                    if (!peer.serviceName.startsWith(servicePrefix)) return
                    if (peerShortId(peer.serviceName) == myShortId) return
                    scope.launch {
                        peers[peer.serviceName] = peer
                        status.getOrPut(peer.serviceName) { PeerStatus(peer.serviceName, null, null, null, "Found") }
                        refresh()
                        syncWith(peer, onlyIfInitiator = true)
                    }
                }

                override fun onPeerLost(serviceName: String) {
                    scope.launch { peers.remove(serviceName) }
                }
            })
        }
        periodicJob = scope.launch {
            while (isActive) {
                delay(20_000)
                syncWithAll(onlyIfInitiator = true)
            }
        }
    }

    fun stopSync() {
        if (!_state.value.syncOn) return
        _state.update { it.copy(syncOn = false) }
        periodicJob?.cancel()
        periodicJob = null
        scope.launch {
            discovery.stopBrowsing()
            discovery.stopAdvertising()
            server.stop()
            peers.clear()
        }
    }

    /** "Sync now": dial every phone we can see. */
    fun syncNow() {
        if (!_state.value.syncOn) startSync()
        scope.launch { syncWithAll(onlyIfInitiator = false) }
    }

    private suspend fun syncWithAll(onlyIfInitiator: Boolean) {
        peers.values.toList().forEach { syncWith(it, onlyIfInitiator) }
    }

    private suspend fun syncWith(peer: Peer, onlyIfInitiator: Boolean) {
        if (onlyIfInitiator && myShortId > peerShortId(peer.serviceName)) return
        val socket = try {
            LanTransport.connect(peer.host, peer.port)
        } catch (e: Throwable) {
            setStatus(peer.serviceName) { it.copy(lastResult = "Couldn't connect") }
            return
        }
        runSession(socket, peer.serviceName)
    }

    private suspend fun runSession(socket: Socket, serviceName: String?) {
        val session = SyncSession(replica, info.groupId, myName = me().name)
        val result = try {
            LanTransport.run(socket, session, cipher, lock)
            when (session.receivedCount) {
                0 -> "Up to date"
                1 -> "Got 1 change"
                else -> "Got ${session.receivedCount} changes"
            }
        } catch (e: Throwable) {
            e.message ?: "Sync failed"
        }
        val key = serviceName
            ?: status.values.firstOrNull { it.deviceId == session.peerDeviceId }?.serviceName
            ?: session.peerDeviceId?.let { servicePrefix + it.take(8) }
            ?: return refresh()
        setStatus(key) {
            it.copy(
                deviceId = session.peerDeviceId ?: it.deviceId,
                name = session.peerName ?: it.name,
                lastSyncedAtMillis = if (session.isFinished && session.error == null) now() else it.lastSyncedAtMillis,
                lastResult = result,
            )
        }
    }

    private suspend fun setStatus(serviceName: String, change: (PeerStatus) -> PeerStatus) {
        val old = status[serviceName] ?: PeerStatus(serviceName, null, null, null, "")
        status[serviceName] = change(old)
        refresh()
    }

    private fun peerShortId(serviceName: String): String =
        serviceName.removePrefix(servicePrefix).take(8)
}
