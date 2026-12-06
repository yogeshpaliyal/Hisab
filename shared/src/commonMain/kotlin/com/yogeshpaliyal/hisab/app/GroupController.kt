package com.yogeshpaliyal.hisab.app

import com.yogeshpaliyal.hisab.platform.HisabSync
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.int
import com.yogeshpaliyal.hisab.core.Changes
import com.yogeshpaliyal.hisab.core.Envelope
import com.yogeshpaliyal.hisab.core.ExpenseData
import com.yogeshpaliyal.hisab.core.LedgerState
import com.yogeshpaliyal.hisab.core.Devices
import com.yogeshpaliyal.hisab.core.Paise
import com.yogeshpaliyal.hisab.core.Replica
import com.yogeshpaliyal.hisab.platform.ChangeNotifier
import com.yogeshpaliyal.mela.GroupCipher
import com.yogeshpaliyal.mela.NearbyListener
import com.yogeshpaliyal.mela.NearbyTransport
import com.yogeshpaliyal.mela.Peer
import com.yogeshpaliyal.mela.PeerDiscovery
import com.yogeshpaliyal.mela.PeerListener
import com.yogeshpaliyal.hisab.storage.FileEventStore
import com.yogeshpaliyal.mela.Chunks
import com.yogeshpaliyal.hisab.sync.GroupInvite
import com.yogeshpaliyal.hisab.sync.Invites
import com.yogeshpaliyal.mela.LanSyncServer
import com.yogeshpaliyal.mela.LanTransport
import com.yogeshpaliyal.mela.MessageChannel
import com.yogeshpaliyal.hisab.sync.PROTOCOL_VERSION
import com.yogeshpaliyal.hisab.sync.SyncBundle
import com.yogeshpaliyal.hisab.sync.SyncBundles
import com.yogeshpaliyal.hisab.sync.SyncBundleSerializer
import com.yogeshpaliyal.mela.SyncRunner
import com.yogeshpaliyal.hisab.sync.SyncSession
import com.yogeshpaliyal.hisab.sync.Wire
import io.ktor.network.sockets.Socket
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** What an import did, for the confirmation message. */
data class ImportResult(val groupId: String, val groupName: String, val fromName: String, val newChanges: Int)

enum class Via(val label: String) { Wifi("Wi-Fi"), Nearby("Nearby") }

data class PeerStatus(
    /** First 8 chars of the peer's device id; the same on Wi-Fi and Nearby. */
    val shortId: String,
    val deviceId: String?,
    val name: String?,
    val lastSyncedAtMillis: Long?,
    val lastResult: String,
    val seenVia: Set<Via>,
    /** How the phone can be reached right now; empty = not nearby. */
    val viaNow: Set<Via> = emptySet(),
    /** Their Hisab is older than this one, so they can't sync until they update. */
    val outdated: Boolean = false,
) {
    val nearbyNow: Boolean get() = viaNow.isNotEmpty()
}

data class GroupUiState(
    val info: GroupInfo,
    val myId: String,
    val ledger: LedgerState,
    val inviteCode: String,
    /** Short tappable link with the same invite (for WhatsApp etc. and the QR code). */
    val inviteLink: String,
    val syncOn: Boolean = false,
    val peers: List<PeerStatus> = emptyList(),
    /** One-line diagnostics per transport, shown on the Sync tab. */
    val wifiStatus: String = "Off",
    val nearbyStatus: String = "Off",
    /** A sync with some phone is in progress right now (for the spinning sync icon). */
    val syncingNow: Boolean = false,
    /** This phone can sync over Nearby (Bluetooth); false on iPhone for now. */
    val nearbySupported: Boolean = true,
    /** Set-up step on this device: choose who it is, wait for approval, or done. */
    val setup: GroupSetup = GroupSetup.Done,
    /** This device may add and edit (set up and, if needed, approved). */
    val canWrite: Boolean = true,
    /** This device is a shared household device, not a person. */
    val isSharedDevice: Boolean = false,
    /** The 6-digit code another member types to approve this device. */
    val myCode: String? = null,
)

/**
 * Everything for one open group: local edits, and syncing with roommates' phones.
 *
 * Two ways to reach a phone, both used at once while sync is on:
 *  - Wi-Fi: listen on a TCP port and advertise it over mDNS (needs the same network).
 *  - Nearby: Google Nearby Connections over Bluetooth / Wi-Fi Direct (no shared network needed).
 * Both run the same [SyncSession]; syncing twice with the same phone is harmless.
 *
 * Only the phone with the smaller id dials automatically, so two phones don't connect to
 * each other twice; "Sync now" dials everyone.
 *
 * Runs on a single-threaded scope (see HisabApp), so the maps below need no locking;
 * [lock] only guards the replica across suspension points during a sync.
 */
class GroupController internal constructor(
    private val scope: CoroutineScope,
    private val dispatcher: CoroutineDispatcher,
    /** This install (event author); [me] is the person. */
    private val installId: String,
    val info: GroupInfo,
    private val me: () -> DeviceIdentity,
    store: FileEventStore,
    private val cipher: GroupCipher,
    private val discovery: PeerDiscovery,
    private val nearby: NearbyTransport?,
    private val notifier: ChangeNotifier?,
    /** True while this group is on screen with the app in front: no notification needed then. */
    private val isShowing: () -> Boolean,
    private val now: () -> Long,
    /** A peer or a file had a newer sync version: this app needs updating. */
    private val onNewerVersion: (protocol: Int) -> Unit = {},
    /** This group's current settings on this device (who it writes as, set-up step). */
    private val current: () -> GroupInfo = { info },
    /** The device finished setting up in this group (approved, or chose to be new). */
    private val onSetupDone: () -> Unit = {},
) {
    private val lock = Mutex()
    private val replica = Replica(installId, store, now, memberId = me().id)

    /** Who this device writes as here: the person's own id, an approved identity, or a shared device. */
    private fun actingAs(): String = current().actingAs ?: me().id

    private fun syncIdentity() {
        replica.memberId = actingAs()
        // Only the person's own phone holds their secret (proves a restore of it later).
        replica.secret = if (current().actingAs == null) me().secret.takeIf { it.isNotEmpty() } else null
    }

    // Advertised as "hisab-<group 8>-<member 8><install 4>": the member part names the person
    // (so the UI can show who it is before syncing), the install part tells two phones of the
    // same person apart (old and restored), and the whole suffix decides who dials whom.
    private val namePrefix = "hisab-${info.groupId.take(8)}-"
    private val mySuffix = me().id.take(8) + installId.take(4)
    private val myEndpointName = namePrefix + mySuffix

    private val wifiPeers = mutableMapOf<String, Peer>() // by member short id
    private val nearbyEndpoints = mutableMapOf<String, String>() // endpointId -> endpoint name
    private var nearbyFailed = false
    private var nearbyFailedAt = 0L
    private val nearbyLinks = mutableMapOf<String, NearbyLink>() // endpointId -> open link
    private val nearbyDialing = mutableSetOf<String>()
    private val status = mutableMapOf<String, PeerStatus>() // by shortId

    /** Roommates' changes not seen yet, for the notification. */
    private val unseen = mutableListOf<String>()

    private val _liveChanges = MutableSharedFlow<List<String>>(extraBufferCapacity = 16)

    /** Roommates' changes that arrived while this group is on screen (shown as a message). */
    val liveChanges: SharedFlow<List<String>> = _liveChanges

    private val server = LanSyncServer(scope) { socket -> runWifiSession(socket, shortId = null) }
    private var periodicJob: Job? = null

    private val _state = MutableStateFlow(
        GroupUiState(
            info = info,
            myId = info.actingAs ?: me().id,
            ledger = replica.state(),
            inviteCode = Invites.encode(GroupInvite(groupId = info.groupId, name = info.name, key = info.key)),
            inviteLink = Invites.link(GroupInvite(groupId = info.groupId, name = info.name, key = info.key, secret = info.secret)),
            nearbyStatus = if (nearby == null) "Not available on this device yet" else "Off",
            nearbySupported = nearby != null,
        ),
    )
    val state: StateFlow<GroupUiState> = _state

    // ---- local changes -------------------------------------------------------------------

    /** Returns an error message, or null on success. */
    suspend fun addExpense(data: ExpenseData): String? = change { replica.addExpense(data) }
    suspend fun editExpense(id: String, data: ExpenseData): String? = change { replica.editExpense(id, data) }
    suspend fun deleteExpense(id: String): String? = change { replica.deleteExpense(id) }
    suspend fun restoreExpense(id: String): String? = change { replica.restoreExpense(id) }
    /** Records a payment; returns its id (for Undo), or the error. */
    suspend fun recordPayment(from: String, to: String, amount: Paise): Result<String> {
        var id: String? = null
        val error = change { id = replica.recordSettlement(from, to, amount) }
        return if (error == null && id != null) Result.success(id!!) else Result.failure(IllegalArgumentException(error ?: "Couldn't record"))
    }
    suspend fun revertPayment(id: String): String? = change { replica.revertSettlement(id) }
    suspend fun restorePayment(id: String): String? = change { replica.restoreSettlement(id) }
    suspend fun announceName(name: String): String? = change { replica.setMyName(name) }
    suspend fun renameGroup(name: String): String? = change { replica.renameGroup(name) }

    // People without the app ("guests"), and linking one to yourself.
    suspend fun addGuest(name: String): String? = change { replica.addGuest(name) }
    suspend fun renameGuest(id: String, name: String): String? = change { replica.renameGuest(id, name) }
    suspend fun removeGuest(id: String): String? = change { replica.removeGuest(id) }
    suspend fun unclaimGuest(id: String): String? = change { replica.unclaimGuest(id) }

    // ---- share / import (for roommates who aren't nearby) --------------------------------------

    /** The whole group, encrypted with its key, as text to save in a file and share. */
    suspend fun exportBundle(): String = withContext(dispatcher) {
        val events = lock.withLock { replica.store.all() }
        val bundle = SyncBundle(info.groupId, me().id, me().name, now(), events, protocol = PROTOCOL_VERSION)
        SyncBundles.encode(info.groupId, cipher.seal(Wire.json.encodeToString(SyncBundleSerializer, bundle)))
    }

    /** A file name like "Hisab-Flat-302-Asha.hisab". */
    fun exportFileName(): String {
        fun clean(s: String) = s.filter { it.isLetterOrDigit() || it == ' ' || it == '-' }.trim().replace(' ', '-').take(30)
        return "Hisab-${clean(_state.value.ledger.groupName ?: info.name)}-${clean(me().name)}.hisab"
    }

    /** Merges a shared bundle's sealed payload. Returns how many changes were new. */
    internal suspend fun importSealed(sealed: String): Result<ImportResult> = withContext(dispatcher) {
        val plain = cipher.open(sealed)
            ?: return@withContext Result.failure(IllegalArgumentException("This file is for this group but couldn't be opened. Was it changed?"))
        val bundle = runCatching { Wire.json.decodeFromString(SyncBundleSerializer, plain) }.getOrElse {
            // Most likely it has kinds of changes this version doesn't know yet.
            val theirs = runCatching { Wire.json.parseToJsonElement(plain).jsonObject["protocol"]?.jsonPrimitive?.int }.getOrNull()
            onNewerVersion(maxOf(theirs ?: 0, PROTOCOL_VERSION + 1))
            return@withContext Result.failure(IllegalArgumentException("This file is from a newer version of Hisab. Update Hisab, then open it again."))
        }
        if (bundle.protocol > PROTOCOL_VERSION) onNewerVersion(bundle.protocol)
        if (bundle.groupId != info.groupId) return@withContext Result.failure(IllegalArgumentException("Wrong group"))
        val added = lock.withLock { replica.receive(bundle.events) }
        refresh()
        if (added > 0 && _state.value.syncOn) scope.launch { syncWithAll(onlyIfInitiator = false) }
        Result.success(ImportResult(info.groupId, _state.value.ledger.groupName ?: info.name, bundle.fromName, added))
    }

    private suspend fun change(block: () -> Unit): String? = withContext(dispatcher) {
        val error = lock.withLock {
            syncIdentity()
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
        val reachable = wifiPeers.keys.associateWith { setOf(Via.Wifi) }.toMutableMap()
        nearbyEndpoints.values.mapNotNull(::shortIdOf).forEach { id -> reachable[id] = (reachable[id] ?: emptySet()) + Via.Nearby }
        val peers = status.values.map { it.copy(viaNow = reachable[it.shortId] ?: emptySet()) }
        val info = current()
        val me = actingAs()
        var setup = info.setup
        var wrote = false
        if (setup == GroupSetup.Waiting && ledger.canWrite(me, installId)) {
            // Approved: when taking over someone added without the app, become them for real.
            if (ledger.members[me]?.isGuest == true) {
                lock.withLock { syncIdentity(); runCatching { replica.setMyName(ledger.members[me]!!.name) } }
                wrote = true
            }
            setup = GroupSetup.Done
            onSetupDone()
        } else if (setup == GroupSetup.Done && ledger.groupId != null && info.actingAs == null) {
            if (!ledger.canWrite(me, installId)) {
                // A phone restored from my own backup takes my identity back with its proof.
                wrote = lock.withLock { syncIdentity(); replica.restoreIdentity() }
            } else if (me in ledger.members && me !in ledger.proven && me().secret.isNotEmpty()) {
                // Groups from before version 5: protect my identity from now on.
                lock.withLock { syncIdentity(); runCatching { replica.setMyName(ledger.members[me]!!.name) } }
                wrote = true
            }
        }
        val fresh = if (wrote) lock.withLock { replica.state() } else ledger
        _state.update {
            it.copy(
                ledger = fresh,
                peers = peers.sortedBy { p -> p.name ?: p.shortId },
                myId = me,
                setup = setup,
                canWrite = setup == GroupSetup.Done && fresh.canWrite(me, installId),
                isSharedDevice = Devices.isShared(me),
                myCode = fresh.groupId?.let { gid -> Devices.codeOf(gid, installId) },
            )
        }
    }

    /** Re-reads this device's settings for the group (after choosing who it is). */
    fun reload() {
        scope.launch { refresh() }
    }

    // Devices: approve another device's code, or remove one.
    suspend fun approveDevice(code: String, asId: String?, sharedName: String?): String? =
        change { replica.approveDevice(code, asId, sharedName) }
    suspend fun removeDevice(installId: String, memberId: String): String? = change { replica.removeDevice(installId, memberId) }

    /** This device's own install id (to mark "this device" in lists). */
    val thisInstall: String get() = installId

    // ---- start / stop ---------------------------------------------------------------------

    fun startSync() {
        if (_state.value.syncOn) return
        _state.update { it.copy(syncOn = true) }
        scope.launch {
            refresh()
            startWifi()
            startNearby()
        }
        periodicJob = scope.launch {
            while (isActive) {
                delay(20_000)
                syncWithAll(onlyIfInitiator = true)
                // Nearby failed (e.g. a permission was missing when it started): try again now and then.
                if (nearbyFailed && now() - nearbyFailedAt > 60_000) restartNearbyNow()
            }
        }
    }

    fun stopSync() {
        if (!_state.value.syncOn) return
        _state.update { it.copy(syncOn = false, wifiStatus = "Off", nearbyStatus = if (nearby == null) it.nearbyStatus else "Off") }
        periodicJob?.cancel()
        periodicJob = null
        scope.launch {
            discovery.stopBrowsing()
            discovery.stopAdvertising()
            server.stop()
            wifiPeers.clear()
            nearby?.stop()
            nearbyEndpoints.clear()
            nearbyLinks.values.forEach { it.close() }
            nearbyLinks.clear()
            nearbyDialing.clear()
            refresh()
        }
    }

    /** Call after the person grants Bluetooth / nearby-devices permissions. */
    fun restartNearby() {
        if (!_state.value.syncOn || nearby == null) return
        scope.launch { restartNearbyNow() }
    }

    /**
     * Wi-Fi or Bluetooth came back on (or the Wi-Fi network changed): announce and look again
     * on both, since mDNS registrations and Nearby discovery don't survive a radio restart.
     */
    fun networkChanged() {
        if (!_state.value.syncOn) return
        scope.launch {
            discovery.stopBrowsing()
            discovery.stopAdvertising()
            wifiPeers.clear()
            startWifi()
            restartNearbyNow()
            refresh()
            delay(3_000)
            syncWithAll(onlyIfInitiator = false)
        }
    }

    /** The group was opened: if Nearby had failed, try it again (permissions may be granted now). */
    fun retryNearbyIfFailed() {
        if (nearbyFailed) restartNearby()
    }

    private fun restartNearbyNow() {
        val transport = nearby ?: return
        transport.stop()
        nearbyEndpoints.clear()
        nearbyLinks.clear()
        nearbyDialing.clear()
        startNearby()
    }

    /** "Sync now": dial every phone we can see, on every transport. */
    fun syncNow() {
        if (!_state.value.syncOn) startSync()
        scope.launch { syncWithAll(onlyIfInitiator = false) }
    }

    private suspend fun syncWithAll(onlyIfInitiator: Boolean) {
        wifiPeers.values.toList().forEach { syncOverWifi(it, onlyIfInitiator) }
        nearbyEndpoints.toList().forEach { (endpointId, name) -> dialNearby(endpointId, name, onlyIfInitiator) }
    }

    /** The peer's suffix (member + install), or null if it isn't a phone of this group or is this phone. */
    private fun suffixOf(name: String): String? {
        if (!name.startsWith(namePrefix)) return null
        val suffix = name.removePrefix(namePrefix).take(12)
        return suffix.takeIf { it.length >= 8 && !name.removePrefix(namePrefix).startsWith(mySuffix) }
    }

    /** The member short id (first 8 of the member id) a peer advertises. */
    private fun shortIdOf(name: String): String? = suffixOf(name)?.take(8)

    private fun shouldDial(peerName: String, onlyIfInitiator: Boolean): Boolean {
        val peer = suffixOf(peerName) ?: return false
        return !onlyIfInitiator || mySuffix < peer
    }

    // ---- Wi-Fi (mDNS + TCP) -------------------------------------------------------------------

    private suspend fun startWifi() {
        val port = try {
            server.start()
        } catch (e: Throwable) {
            setWifiStatus("Couldn't open a port: ${e.message}")
            return
        }
        setWifiStatus("Looking on this Wi-Fi (port $port)")
        discovery.advertise(myEndpointName, port)
        discovery.browse(object : PeerListener {
            // Called on platform threads: hop onto our single-threaded scope.
            override fun onPeerFound(peer: Peer) {
                val shortId = shortIdOf(peer.serviceName) ?: return
                scope.launch {
                    wifiPeers[shortId] = peer
                    seen(shortId, Via.Wifi)
                    syncOverWifi(peer, onlyIfInitiator = true)
                }
            }

            override fun onPeerLost(serviceName: String) {
                val shortId = shortIdOf(serviceName) ?: return
                scope.launch { wifiPeers.remove(shortId); refresh() }
            }

            override fun onError(message: String) {
                scope.launch { setWifiStatus(message) }
            }
        })
    }

    private suspend fun syncOverWifi(peer: Peer, onlyIfInitiator: Boolean) {
        val shortId = shortIdOf(peer.serviceName) ?: return
        if (!shouldDial(peer.serviceName, onlyIfInitiator)) return
        val socket = try {
            LanTransport.connect(peer.host, peer.port)
        } catch (e: Throwable) {
            setStatus(shortId) { it.copy(lastResult = "Wi-Fi: couldn't connect to ${peer.host}") }
            return
        }
        runWifiSession(socket, shortId)
    }

    private var activeSessions = 0

    /** Marks a sync as running for the spinning icon while [block] runs. */
    private suspend fun <T> syncing(block: suspend () -> T): T {
        activeSessions++
        _state.update { it.copy(syncingNow = true) }
        try {
            return block()
        } finally {
            activeSessions--
            if (activeSessions == 0) _state.update { it.copy(syncingNow = false) }
        }
    }

    private suspend fun runWifiSession(socket: Socket, shortId: String?) = syncing { runWifiSessionNow(socket, shortId) }

    private suspend fun runWifiSessionNow(socket: Socket, shortId: String?) {
        val before = lock.withLock { replica.state() }
        val session = SyncSession(replica, info.groupId, myName = me().name)
        val outcome = runCatching { LanTransport.run(socket, session, cipher, lock) }
        recordResult(session, shortId, Via.Wifi, outcome.exceptionOrNull())
        announce(session.received, before)
    }

    private suspend fun setWifiStatus(text: String) = _state.update { it.copy(wifiStatus = text) }

    // ---- Nearby Connections ------------------------------------------------------------------

    private fun startNearby() {
        val transport = nearby ?: return
        nearbyFailed = false
        _state.update { it.copy(nearbyStatus = "Looking for phones over Bluetooth / Wi-Fi Direct") }
        transport.start(HisabSync.SERVICE_ID, myEndpointName, object : NearbyListener {
            override fun onEndpointFound(endpointId: String, endpointName: String) {
                val shortId = shortIdOf(endpointName) ?: return
                scope.launch {
                    nearbyEndpoints[endpointId] = endpointName
                    seen(shortId, Via.Nearby)
                    dialNearby(endpointId, endpointName, onlyIfInitiator = true)
                }
            }

            override fun onEndpointLost(endpointId: String) {
                scope.launch { nearbyEndpoints.remove(endpointId); refresh() }
            }

            override fun onConnected(endpointId: String, endpointName: String) {
                scope.launch { runNearbySession(endpointId, shortIdOf(endpointName)) }
            }

            override fun onConnectionFailed(endpointId: String, message: String) {
                scope.launch {
                    nearbyDialing.remove(endpointId)
                    nearbyEndpoints[endpointId]?.let(::shortIdOf)?.let { s -> setStatus(s) { it.copy(lastResult = "Nearby: $message") } }
                }
            }

            override fun onDisconnected(endpointId: String) {
                scope.launch {
                    nearbyDialing.remove(endpointId)
                    nearbyLinks.remove(endpointId)?.close()
                }
            }

            override fun onMessage(endpointId: String, message: String) {
                scope.launch { nearbyLinks[endpointId]?.deliver(message) }
            }

            override fun onError(message: String) {
                scope.launch {
                    if (message.contains("failed", ignoreCase = true) || message.contains("Needs", ignoreCase = true)) {
                        nearbyFailed = true
                        nearbyFailedAt = now()
                    }
                    _state.update { it.copy(nearbyStatus = message) }
                }
            }
        })
    }

    private fun dialNearby(endpointId: String, endpointName: String, onlyIfInitiator: Boolean) {
        val transport = nearby ?: return
        if (!shouldDial(endpointName, onlyIfInitiator)) return
        if (endpointId in nearbyDialing || endpointId in nearbyLinks) return
        nearbyDialing += endpointId
        transport.connect(endpointId)
    }

    private suspend fun runNearbySession(endpointId: String, shortId: String?) = syncing { runNearbySessionNow(endpointId, shortId) }

    private suspend fun runNearbySessionNow(endpointId: String, shortId: String?) {
        val transport = nearby ?: return
        if (shortId == null) {
            transport.disconnect(endpointId) // not one of ours
            return
        }
        val dialedByMe = nearbyDialing.remove(endpointId)
        val link = NearbyLink(transport, endpointId)
        nearbyLinks[endpointId] = link
        val before = lock.withLock { replica.state() }
        val session = SyncSession(replica, info.groupId, myName = me().name)
        val outcome = runCatching { SyncRunner.run(link, session, cipher, lock) }
        recordResult(session, shortId, Via.Nearby, outcome.exceptionOrNull())
        announce(session.received, before)
        if (dialedByMe) {
            delay(1_500) // let the last payload land before hanging up
            transport.disconnect(endpointId)
        }
        nearbyLinks.remove(endpointId)
    }

    /** Text messages over a Nearby connection, reassembling chunked payloads. */
    private class NearbyLink(private val transport: NearbyTransport, private val endpointId: String) : MessageChannel {
        private val inbox = Channel<String>(Channel.UNLIMITED)
        private val assembler = Chunks.Assembler()

        fun deliver(piece: String) {
            assembler.add(piece)?.let { inbox.trySend(it) }
        }

        fun close() {
            inbox.close()
        }

        override suspend fun send(message: String) {
            Chunks.split(message).forEach { transport.send(endpointId, it) }
        }

        override suspend fun receive(): String? = inbox.receiveCatching().getOrNull()
    }

    // ---- "what changed" notifications ------------------------------------------------------------

    private suspend fun announce(received: List<Envelope>, before: LedgerState) {
        if (received.isEmpty()) return
        val after = lock.withLock { replica.state() }
        val lines = Changes.describe(received, before, after, myId = actingAs())
        if (lines.isEmpty()) return
        if (isShowing()) {
            _liveChanges.tryEmit(lines)
            return
        }
        unseen += lines
        notifier?.show(info.groupId, after.groupName ?: info.name, unseen.toList())
    }

    /** The group is on screen: the changes are visible, so drop the notification. */
    fun markSeen() {
        scope.launch {
            unseen.clear()
            notifier?.clear(info.groupId)
        }
    }

    // ---- peer status ---------------------------------------------------------------------------

    private suspend fun seen(shortId: String, via: Via) {
        setStatus(shortId) { it.copy(seenVia = it.seenVia + via) }
    }

    private suspend fun recordResult(session: SyncSession, knownShortId: String?, via: Via, error: Throwable?) {
        val shortId = knownShortId ?: session.peerMemberId?.take(8) ?: return refresh()
        val ok = error == null && session.isFinished && session.error == null
        val theirs = session.peerProtocol
        if (theirs != null && theirs > PROTOCOL_VERSION) onNewerVersion(theirs)
        val outdated = theirs != null && theirs < PROTOCOL_VERSION
        val result = when {
            theirs != null && theirs > PROTOCOL_VERSION -> "Has a newer Hisab: update yours to sync"
            outdated -> "Has an older Hisab: they need to update to sync"
            !ok -> "${via.label}: ${error?.message ?: session.error ?: "sync failed"}"
            session.receivedCount == 0 -> "Up to date (${via.label})"
            session.receivedCount == 1 -> "Got 1 change (${via.label})"
            else -> "Got ${session.receivedCount} changes (${via.label})"
        }
        setStatus(shortId) {
            it.copy(
                deviceId = session.peerMemberId ?: it.deviceId,
                name = session.peerName ?: it.name,
                lastSyncedAtMillis = if (ok) now() else it.lastSyncedAtMillis,
                lastResult = result,
                seenVia = it.seenVia + via,
                outdated = outdated,
            )
        }
    }

    private suspend fun setStatus(shortId: String, change: (PeerStatus) -> PeerStatus) {
        val old = status[shortId] ?: PeerStatus(shortId, null, null, null, "Found", emptySet())
        status[shortId] = change(old)
        refresh()
    }
}
