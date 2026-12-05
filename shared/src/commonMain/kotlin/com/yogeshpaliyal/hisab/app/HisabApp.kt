package com.yogeshpaliyal.hisab.app

import com.yogeshpaliyal.hisab.sync.PROTOCOL_VERSION
import com.yogeshpaliyal.hisab.core.Devices
import kotlin.io.encoding.Base64
import com.yogeshpaliyal.hisab.core.Replica
import com.yogeshpaliyal.hisab.core.randomId
import com.yogeshpaliyal.hisab.platform.PlatformDeps
import com.yogeshpaliyal.hisab.platform.RadioListener
import com.yogeshpaliyal.hisab.platform.Radios
import com.yogeshpaliyal.hisab.storage.FileEventStore
import com.yogeshpaliyal.hisab.sync.Invites
import com.yogeshpaliyal.hisab.sync.SyncBundles
import com.yogeshpaliyal.hisab.sync.Wire
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer
import okio.FileSystem
import okio.Path.Companion.toPath
import kotlin.time.Clock
import kotlin.time.ExperimentalTime

@Serializable
data class DeviceIdentity(
    val id: String,
    val name: String,
    /** Private to this person's phones (kept in their backup): proves a restored phone is theirs. */
    val secret: String = "",
)

/** Where this device is in joining a group. */
@Serializable
enum class GroupSetup {
    /** Just joined: pick who's using this device. */
    Choose,
    /** Picked an existing person, someone added without the app, or a shared device: waiting for a member to approve the code. */
    Waiting,
    Done,
}

/** Who a device is in a group, picked after joining. */
sealed interface DeviceChoice {
    /** A new person: this phone's own identity, called [name] in this group (null = their usual name). */
    data class New(val name: String? = null) : DeviceChoice
    /** Someone already in the group (or added without the app); needs approval. */
    data class Existing(val id: String) : DeviceChoice
    /** A household device that isn't a person; needs approval. */
    data object Shared : DeviceChoice
}

@Serializable
data class GroupInfo(
    val groupId: String,
    val name: String,
    /** Group key, base64. Anyone with it can read and add to the group: share only by QR/code. */
    val key: String,
    val joinedAtMillis: Long,
    /** Set for groups made since short invite links: the secret the id and key come from (makes the short link). */
    val secret: String? = null,
    /** Who this device writes as here, when it isn't the person's own id (another device of someone, or shared). */
    val actingAs: String? = null,
    val setup: GroupSetup = GroupSetup.Done,
    /** The person's name in this group when it differs from their usual name. */
    val myName: String? = null,
)

/**
 * App-wide state: who I am on this phone, which groups I'm in, and one [GroupController]
 * per open group. Files live under `<dataDir>/hisab/`:
 *   device.json, groups.json, groups/<groupId>/events.jsonl
 */
class HisabApp(private val deps: PlatformDeps) {
    // One thread's worth of parallelism: app state is only touched from here, and all the
    // network work is suspending, so this never blocks.
    @OptIn(ExperimentalCoroutinesApi::class)
    private val appDispatcher = Dispatchers.Default.limitedParallelism(1)
    private val scope = CoroutineScope(SupervisorJob() + appDispatcher)
    private val fs = FileSystem.SYSTEM
    private val root = deps.dataDir.toPath() / "hisab"
    private val controllers = mutableMapOf<String, GroupController>()

    /**
     * This install's id, the author of the events it writes. Left out of backups on purpose:
     * a phone restored from a backup gets a new one, so it can't reuse event numbers the old
     * phone gave out after the backup. Who you are (your member id) is in device.json.
     */
    private val installId: String = readJson("install.json", String.serializer())
        ?: randomId().also { writeJson("install.json", String.serializer(), it) }

    @OptIn(ExperimentalTime::class)
    fun now(): Long = Clock.System.now().toEpochMilliseconds()

    private val _device = MutableStateFlow(
        readJson("device.json", DeviceIdentity.serializer())?.let { d ->
            // Identities from before version 5 get their secret now.
            if (d.secret.isNotEmpty()) d else d.copy(secret = deps.crypto.generateKey()).also { writeJson("device.json", DeviceIdentity.serializer(), it) }
        },
    )
    /** Null until the person has entered their name once. */
    val device: StateFlow<DeviceIdentity?> = _device

    private val _groups = MutableStateFlow(readJson("groups.json", ListSerializer(GroupInfo.serializer())) ?: emptyList())
    val groups: StateFlow<List<GroupInfo>> = _groups

    val defaultName: String get() = deps.defaultName

    /** The group that was open last, so the app reopens it on launch. */
    var lastOpenedGroupId: String? = readJson("last-group.json", String.serializer())
        private set

    fun setLastOpened(groupId: String) {
        if (groupId == lastOpenedGroupId) return
        lastOpenedGroupId = groupId
        writeJson("last-group.json", String.serializer(), groupId)
    }

    fun setMyName(name: String) {
        val trimmed = name.trim()
        require(trimmed.isNotEmpty()) { "Enter your name" }
        val updated = _device.value?.copy(name = trimmed) ?: DeviceIdentity(randomId(), trimmed, secret = deps.crypto.generateKey())
        writeJson("device.json", DeviceIdentity.serializer(), updated)
        _device.value = updated
    }

    /** Renames you here and in every group; roommates see it after their next sync. */
    suspend fun renameMe(name: String): String? {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return "Enter a name"
        if (trimmed == _device.value?.name) return null
        setMyName(trimmed)
        // Only where this phone is the person itself (not someone else's device or a shared one).
        // Groups where they picked a different name keep it.
        _groups.value.filter { it.actingAs == null && it.setup == GroupSetup.Done && it.myName == null }
            .forEach { controller(it).announceName(trimmed) }
        return null
    }

    fun createGroup(name: String): GroupInfo {
        val me = requireNotNull(_device.value) { "Set your name first" }
        // Id and key both come from 16 random bytes, so the invite link stays short.
        val secret = Base64.Default.decode(deps.crypto.generateKey()).copyOf(16)
        val invite = Invites.fromSecret(secret, name.trim().ifEmpty { "Our flat" })
        val info = GroupInfo(invite.groupId, invite.name, invite.key, now(), secret = invite.secret)
        saveGroup(info)
        val store = FileEventStore.open(eventsFile(info.groupId), fs)
        Replica(installId, store, ::now, memberId = me.id, secret = me.secret.ifEmpty { null }).createGroup(info.groupId, info.name, me.name)
        ensureBackgroundSync()
        return info
    }

    /** Joins from a scanned or pasted invite. The group's history arrives on the first sync. */
    suspend fun joinGroup(code: String): Result<GroupInfo> {
        val me = _device.value ?: return Result.failure(IllegalStateException("Set your name first"))
        val invite = Invites.decode(code) ?: return Result.failure(IllegalArgumentException("That doesn't look like a Hisab invite"))
        _groups.value.firstOrNull { it.groupId == invite.groupId }?.let { return Result.success(it) }
        // Who's using this device is asked once the group's people have arrived (first sync).
        val info = GroupInfo(invite.groupId, invite.name, invite.key, now(), secret = invite.secret, setup = GroupSetup.Choose)
        saveGroup(info)
        ensureBackgroundSync()
        return Result.success(info)
    }

    /** Changes your name in just this group (the others keep your usual name). */
    suspend fun renameMeInGroup(groupId: String, name: String): String? {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return "Enter your name"
        val info = _groups.value.firstOrNull { it.groupId == groupId } ?: return "Not in that group"
        if (info.actingAs?.let { Devices.isShared(it) } == true) return "A shared device has no name of its own in the group"
        controller(info).announceName(trimmed)?.let { return it }
        // Only remember a group name for this phone's own identity.
        if (info.actingAs == null) saveGroup(info.copy(myName = trimmed.takeIf { it != _device.value?.name }))
        return null
    }

    /** Goes back to "Who's using this device?" (picked the wrong one while waiting). */
    fun resetDeviceChoice(groupId: String) {
        val info = _groups.value.firstOrNull { it.groupId == groupId } ?: return
        if (info.setup != GroupSetup.Waiting) return
        saveGroup(info.copy(actingAs = null, setup = GroupSetup.Choose))
        controller(info).reload()
    }

    /** Answers "Who's using this device?" for a group just joined. */
    suspend fun chooseDevice(groupId: String, choice: DeviceChoice): String? {
        val me = _device.value ?: return "Set your name first"
        val info = _groups.value.firstOrNull { it.groupId == groupId } ?: return "Not in that group"
        val groupName = (choice as? DeviceChoice.New)?.name?.trim()?.takeIf { it.isNotEmpty() }
        if (choice is DeviceChoice.New && choice.name != null && groupName == null) return "Enter your name"
        val updated = when (choice) {
            is DeviceChoice.New -> info.copy(actingAs = null, setup = GroupSetup.Done, myName = groupName?.takeIf { it != me.name })
            is DeviceChoice.Existing -> info.copy(actingAs = choice.id, setup = GroupSetup.Waiting)
            DeviceChoice.Shared -> info.copy(actingAs = Devices.sharedId(installId), setup = GroupSetup.Waiting)
        }
        saveGroup(updated)
        val c = controller(updated)
        if (choice is DeviceChoice.New) c.announceName(groupName ?: me.name)?.let { return it }
        c.reload()
        return null
    }

    // ---- app versions --------------------------------------------------------------------------

    private val _newerVersionSeen = MutableStateFlow(
        (readJson("newer-protocol.json", Int.serializer()) ?: 0).takeIf { it > PROTOCOL_VERSION },
    )

    /**
     * The newest sync version seen on another phone or in a file, if newer than this app's:
     * this app needs an update to keep syncing. Remembered until the app is updated.
     */
    val newerVersionSeen: StateFlow<Int?> = _newerVersionSeen

    fun sawNewerVersion(protocol: Int) {
        if (protocol <= PROTOCOL_VERSION || protocol <= (_newerVersionSeen.value ?: 0)) return
        _newerVersionSeen.value = protocol
        writeJson("newer-protocol.json", Int.serializer(), protocol)
    }

    // ---- which group is syncing --------------------------------------------------------------

    private val _backgroundSync = MutableStateFlow(readJson("background-sync.json", Boolean.serializer()) ?: true)

    /** Keep syncing when Hisab isn't on screen. On by default where the platform allows it. */
    val backgroundSync: StateFlow<Boolean> = _backgroundSync
    val supportsBackgroundSync: Boolean get() = deps.background != null

    private val _syncingGroup = MutableStateFlow<GroupInfo?>(null)

    /** The group syncing right now: the open one, or else the last one opened. */
    val syncingGroup: StateFlow<GroupInfo?> = _syncingGroup
    private var syncing: GroupController? = null

    fun setBackgroundSync(on: Boolean) {
        writeJson("background-sync.json", Boolean.serializer(), on)
        _backgroundSync.value = on
        if (on) ensureBackgroundSync() else deps.background?.stop()
    }

    /** Starts the background service if it's on and there's something to sync. */
    fun ensureBackgroundSync() {
        if (_backgroundSync.value && _device.value != null && _groups.value.isNotEmpty()) deps.background?.start()
    }

    private var inForeground = false
    private var viewingGroupId: String? = null

    /** The app came to the front or went away (Android: activity start/stop). */
    fun setForeground(on: Boolean) {
        inForeground = on
        if (on) viewingGroupId?.let { id -> _groups.value.firstOrNull { it.groupId == id }?.let { controller(it).markSeen() } }
    }

    private val _openRequest = MutableStateFlow<String?>(null)

    /** A group to open, e.g. from tapping its notification. The UI opens it and calls [consumeOpenRequest]. */
    val openRequest: StateFlow<String?> = _openRequest

    fun requestOpen(groupId: String) {
        _openRequest.value = groupId
    }

    fun consumeOpenRequest() {
        _openRequest.value = null
    }

    /** A group screen is showing [info]: sync it and clear its "what changed" notification. */
    fun openedGroupScreen(info: GroupInfo) {
        viewingGroupId = info.groupId
        syncGroup(info)
        controller(info).markSeen()
        controller(info).retryNearbyIfFailed()
    }

    /** Syncs [info] (one group at a time: phones meet on the group both have open or last opened). */
    fun syncGroup(info: GroupInfo) {
        val c = controller(info)
        if (syncing !== c) {
            syncing?.stopSync()
            syncing = c
            _syncingGroup.value = info
        }
        c.startSync()
    }

    /** At launch and from the background service: sync the last opened group, or the only one. */
    fun resumeSync() {
        val all = _groups.value
        val group = all.firstOrNull { it.groupId == lastOpenedGroupId } ?: all.singleOrNull() ?: return
        syncGroup(group)
    }

    /**
     * A short sync while the app is woken in the background (iOS Background App Refresh):
     * restart discovery for the last opened group, since a suspended app's listeners are stale,
     * and sync with whoever is found. Changes that arrive notify, as the app isn't in front.
     */
    fun backgroundSyncPass() {
        resumeSync()
        syncing?.networkChanged()
    }

    /** The group screen closed: keep syncing in the background if allowed, else stop. */
    fun leftGroupScreen(controller: GroupController) {
        if (viewingGroupId == controller.info.groupId) viewingGroupId = null
        if (_backgroundSync.value && deps.background != null) return
        controller.stopSync()
        if (syncing === controller) {
            syncing = null
            _syncingGroup.value = null
        }
    }

    /** Stops all syncing (the background service is shutting down and nothing is on screen). */
    fun stopSync() {
        syncing?.stopSync()
        syncing = null
        _syncingGroup.value = null
    }

    private val _incoming = MutableStateFlow<String?>(null)

    /** A sync file or invite handed to the app from outside (share sheet, "Open with"), waiting for the UI. */
    val incoming: StateFlow<String?> = _incoming

    fun offerShared(text: String) {
        _incoming.value = text
    }

    fun consumeIncoming() {
        _incoming.value = null
    }

    /**
     * Imports something shared from another phone: a sync file ("hisab-sync1:…") for a group
     * this phone is in, or an invite code ("hisab:…"), which joins the group.
     */
    suspend fun importShared(text: String): Result<ImportResult> {
        val parsed = SyncBundles.parse(text)
        if (parsed == null) {
            if (Invites.decode(text) != null) {
                return joinGroup(text).map { ImportResult(it.groupId, it.name, "an invite", 0) }
            }
            return Result.failure(IllegalArgumentException("That isn't a Hisab file"))
        }
        val (groupId, sealed) = parsed
        val info = _groups.value.firstOrNull { it.groupId == groupId }
            ?: return Result.failure(IllegalStateException("You're not in this group yet. Join it with the invite code first, then import the file."))
        return controller(info).importSealed(sealed)
    }

    fun controller(info: GroupInfo): GroupController = controllers.getOrPut(info.groupId) {
        GroupController(
            scope = scope,
            dispatcher = appDispatcher,
            installId = installId,
            info = info,
            me = { requireNotNull(_device.value) },
            store = FileEventStore.open(eventsFile(info.groupId), fs),
            cipher = deps.crypto.cipher(info.key),
            discovery = deps.discovery,
            nearby = deps.nearby,
            notifier = deps.notifier,
            isShowing = { inForeground && viewingGroupId == info.groupId },
            now = ::now,
            onNewerVersion = ::sawNewerVersion,
            current = { _groups.value.firstOrNull { it.groupId == info.groupId } ?: info },
            onSetupDone = {
                _groups.value.firstOrNull { it.groupId == info.groupId }?.let { saveGroup(it.copy(setup = GroupSetup.Done)) }
            },
        )
    }

    private fun saveGroup(info: GroupInfo) {
        val updated = _groups.value.filter { it.groupId != info.groupId } + info
        writeJson("groups.json", ListSerializer(GroupInfo.serializer()), updated)
        _groups.value = updated
    }

    private fun eventsFile(groupId: String) = root / "groups" / groupId / "events.jsonl"

    private fun <T> readJson(name: String, serializer: KSerializer<T>): T? {
        val file = root / name
        if (!fs.exists(file)) return null
        return runCatching { Wire.json.decodeFromString(serializer, fs.read(file) { readUtf8() }) }.getOrNull()
    }

    private fun <T> writeJson(name: String, serializer: KSerializer<T>, value: T) {
        fs.createDirectories(root)
        val tmp = root / "$name.tmp"
        fs.write(tmp) { writeUtf8(Wire.json.encodeToString(serializer, value)) }
        fs.atomicMove(tmp, root / name)
    }

    // ---- look ---------------------------------------------------------------------------------

    private val _wallpaperColors = MutableStateFlow(readJson("wallpaper-colors.json", Boolean.serializer()) ?: false)

    /** Use the phone's Material You colours instead of Hisab's green. Off by default. */
    val wallpaperColors: StateFlow<Boolean> = _wallpaperColors

    fun setWallpaperColors(on: Boolean) {
        writeJson("wallpaper-colors.json", Boolean.serializer(), on)
        _wallpaperColors.value = on
    }

    // ---- radios ---------------------------------------------------------------------------------

    private val _radios = MutableStateFlow(deps.radios?.current() ?: Radios.AllOn)

    /** Wi-Fi / Bluetooth state, for the "turn it on" prompts. */
    val radios: StateFlow<Radios> = _radios

    init {
        deps.radios?.watch(object : RadioListener {
            override fun onChanged(radios: Radios) {
                scope.launch {
                    val old = _radios.value
                    _radios.value = radios
                    val cameBack = (radios.wifiConnected && !old.wifiConnected) ||
                        (radios.wifiEnabled && !old.wifiEnabled) ||
                        (radios.bluetoothOn && !old.bluetoothOn)
                    if (cameBack) syncing?.networkChanged()
                }
            }
        })
    }
}
