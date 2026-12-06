package com.yogeshpaliyal.mela

/**
 * Things only the OS can do. Mela ships Android versions (com.yogeshpaliyal.mela.android);
 * on iOS an app can implement them in Swift (CryptoKit, Bonjour) and pass them in.
 */

/** Encrypts sync traffic with the group's shared key (AES-256-GCM). */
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

    /** Discovery or advertising failed. */
    fun onError(message: String)
}

/** mDNS / Bonjour on the local network (Android NsdManager and iOS NetService interoperate). */
interface PeerDiscovery {
    fun advertise(serviceName: String, port: Int)
    fun stopAdvertising()
    fun browse(listener: PeerListener)
    fun stopBrowsing()
}

/**
 * Google Nearby Connections: finds and connects to phones over Bluetooth, BLE and Wi-Fi
 * Direct, with no shared Wi-Fi needed. Carries text messages of up to ~30 KB each (longer
 * ones are split with [Chunks]).
 */
interface NearbyTransport {
    /** Advertise as [endpointName] and discover others with the same [serviceId]. */
    fun start(serviceId: String, endpointName: String, listener: NearbyListener)
    fun stop()
    fun connect(endpointId: String)
    fun send(endpointId: String, message: String)
    fun disconnect(endpointId: String)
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
