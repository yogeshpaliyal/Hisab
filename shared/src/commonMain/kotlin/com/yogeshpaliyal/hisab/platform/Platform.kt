package com.yogeshpaliyal.hisab.platform

import com.yogeshpaliyal.mela.CryptoProvider
import com.yogeshpaliyal.mela.NearbyTransport
import com.yogeshpaliyal.mela.PeerDiscovery

/**
 * Things only the OS can do. Sync parts (crypto, discovery, Nearby) are Mela's interfaces:
 * Android uses Mela's own versions; iOS implements them in Swift (iosApp/) and passes them in.
 */

/** Hisab's names on the network (same for debug and release builds so they sync together). */
object HisabSync {
    /** mDNS / Bonjour service type; iOS lists it in Info.plist (NSBonjourServices). */
    const val SERVICE_TYPE = "_hisab._tcp"

    /** Google Nearby Connections service id. */
    const val SERVICE_ID = "com.yogeshpaliyal.hisab.sync"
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
