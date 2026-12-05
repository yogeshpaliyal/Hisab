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
    fun newKey(): String
    fun cipher(keyBase64: String): GroupCipher
}

data class Peer(val serviceName: String, val host: String, val port: Int)

interface PeerListener {
    fun onPeerFound(peer: Peer)
    fun onPeerLost(serviceName: String)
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

class PlatformDeps(
    /** App-private folder where Hisab keeps its files. */
    val dataDir: String,
    /** Suggested name for this person, e.g. the phone's name. */
    val defaultName: String,
    val crypto: CryptoProvider,
    val discovery: PeerDiscovery,
)
