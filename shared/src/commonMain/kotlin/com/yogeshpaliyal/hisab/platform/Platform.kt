package com.yogeshpaliyal.hisab.platform

/**
 * Things only the OS can do. Android implements these in Kotlin (composeApp/androidMain);
 * iOS implements them in Swift (iosApp/) and passes them in, which keeps the iOS side on
 * Apple's own APIs (CryptoKit, Bonjour) without Kotlin/Native interop code.
 */

/** Encrypts sync traffic with the group's shared key (AES-256-GCM on both platforms). */
interface GroupCipher {
    /** Returns base64 of nonce + ciphertext + tag. */
    fun seal(plain: String): String

    /** Returns null if the data wasn't sealed with this key or was tampered with. */
    fun open(sealed: String): String?
}

interface CryptoProvider {
    /** A new random 256-bit key, base64. */
    fun generateKey(): String
    fun cipher(keyBase64: String): GroupCipher
}

data class Peer(val serviceName: String, val host: String, val port: Int)

interface PeerListener {
    fun onPeerFound(peer: Peer)
    fun onPeerLost(serviceName: String)

    /** Discovery or advertising failed; shown on the Sync tab. */
    fun onError(message: String)
}

/** mDNS / Bonjour (service type [SERVICE_TYPE]); Android NsdManager and iOS NetService interoperate. */
interface PeerDiscovery {
    fun advertise(serviceName: String, port: Int)
    fun stopAdvertising()
    fun browse(listener: PeerListener)
    fun stopBrowsing()

    companion object {
        const val SERVICE_TYPE = "_hisab._tcp"
    }
}

/**
 * Google Nearby Connections: finds and connects to phones over Bluetooth, BLE and Wi-Fi
 * Direct, so roommates can sync without sharing a Wi-Fi network. Carries text messages
 * of up to ~30 KB each (bigger ones are split by the shared code, see Chunks).
 */
interface NearbyTransport {
    /** Advertise as [endpointName] and discover others with the same [serviceId]. */
    fun start(serviceId: String, endpointName: String, listener: NearbyListener)
    fun stop()
    fun connect(endpointId: String)
    fun send(endpointId: String, message: String)
    fun disconnect(endpointId: String)

    companion object {
        /** Same for debug and release builds so they can sync with each other. */
        const val SERVICE_ID = "com.yogeshpaliyal.hisab.sync"
    }
}

interface NearbyListener {
    fun onEndpointFound(endpointId: String, endpointName: String)
    fun onEndpointLost(endpointId: String)

    /** Connection is up on both sides; messages can flow. */
    fun onConnected(endpointId: String, endpointName: String)
    fun onConnectionFailed(endpointId: String, message: String)
    fun onDisconnected(endpointId: String)
    fun onMessage(endpointId: String, message: String)
    fun onError(message: String)
}

/**
 * Keeps sync running while the app isn't on screen (Android: a foreground service with a
 * silent notification). Null where the OS doesn't allow it (iOS): there, sync runs while
 * Hisab is open.
 */
interface BackgroundSync {
    fun start()
    fun stop()
}

/** Shows "what roommates changed" after a sync, one notification per group. */
interface ChangeNotifier {
    /** [lines] are all changes not seen yet, oldest first; replaces the group's earlier notification. */
    fun show(groupId: String, groupName: String, lines: List<String>)
    fun clear(groupId: String)
}

/** Whether the radios sync needs are on. Unknown platforms report everything on. */
data class Radios(val wifiEnabled: Boolean, val wifiConnected: Boolean, val bluetoothOn: Boolean) {
    companion object {
        val AllOn = Radios(wifiEnabled = true, wifiConnected = true, bluetoothOn = true)
    }
}

interface RadioListener {
    fun onChanged(radios: Radios)
}

/** Watches Wi-Fi and Bluetooth being turned on and off, so sync can restart by itself. */
interface RadioMonitor {
    fun current(): Radios
    fun watch(listener: RadioListener)
}

interface QrScanListener {
    fun onScanned(text: String)
    fun onFailed(message: String)
}

/** A QR code scanner the platform shows itself (iOS: VisionKit). Android scans from Compose. */
interface QrScanner {
    fun scan(listener: QrScanListener)
}

class PlatformDeps(
    /** App-private folder where Hisab keeps its files. */
    val dataDir: String,
    /** Suggested name for this person, e.g. the phone's name. */
    val defaultName: String,
    val crypto: CryptoProvider,
    val discovery: PeerDiscovery,
    /** Null where Nearby Connections isn't available (iOS for now). */
    val nearby: NearbyTransport?,
    val background: BackgroundSync?,
    /** Null where not supported yet (iOS). */
    val notifier: ChangeNotifier?,
    /** Null where not supported: everything is assumed on. */
    val radios: RadioMonitor?,
    /** Null where the UI scans by itself (Android). */
    val qrScanner: QrScanner?,
)
