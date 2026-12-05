package com.yogeshpaliyal.hisab

import android.Manifest
import android.content.Context
import android.os.Build
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.nearby.Nearby
import com.google.android.gms.nearby.connection.AdvertisingOptions
import com.google.android.gms.nearby.connection.ConnectionInfo
import com.google.android.gms.nearby.connection.ConnectionLifecycleCallback
import com.google.android.gms.nearby.connection.ConnectionResolution
import com.google.android.gms.nearby.connection.DiscoveredEndpointInfo
import com.google.android.gms.nearby.connection.DiscoveryOptions
import com.google.android.gms.nearby.connection.EndpointDiscoveryCallback
import com.google.android.gms.nearby.connection.Payload
import com.google.android.gms.nearby.connection.PayloadCallback
import com.google.android.gms.nearby.connection.PayloadTransferUpdate
import com.google.android.gms.nearby.connection.Strategy
import com.yogeshpaliyal.hisab.platform.NearbyListener
import com.yogeshpaliyal.hisab.platform.NearbyTransport

/**
 * Runtime permissions Nearby Connections needs on this Android version. play-services-nearby
 * 19.3 also checks location on Android 12+ (it fails with MISSING_PERMISSION_ACCESS_COARSE_LOCATION
 * otherwise), so location is asked for everywhere. Hisab never reads the location itself.
 */
fun nearbyPermissions(): List<String> = when {
    Build.VERSION.SDK_INT >= 33 -> listOf(
        Manifest.permission.BLUETOOTH_ADVERTISE,
        Manifest.permission.BLUETOOTH_CONNECT,
        Manifest.permission.BLUETOOTH_SCAN,
        Manifest.permission.NEARBY_WIFI_DEVICES,
        Manifest.permission.ACCESS_COARSE_LOCATION,
        Manifest.permission.ACCESS_FINE_LOCATION,
        // Asked together, for the background-sync notification. Optional: sync runs without it.
        Manifest.permission.POST_NOTIFICATIONS,
    )
    Build.VERSION.SDK_INT >= 31 -> listOf(
        Manifest.permission.BLUETOOTH_ADVERTISE,
        Manifest.permission.BLUETOOTH_CONNECT,
        Manifest.permission.BLUETOOTH_SCAN,
        Manifest.permission.ACCESS_COARSE_LOCATION,
        Manifest.permission.ACCESS_FINE_LOCATION,
    )
    else -> listOf(Manifest.permission.ACCESS_COARSE_LOCATION, Manifest.permission.ACCESS_FINE_LOCATION)
}

/** Fine location is asked for but optional: "Approximate" is enough for Nearby. */
fun hasNearbyPermissions(context: Context): Boolean =
    nearbyPermissions().filter { it != Manifest.permission.ACCESS_FINE_LOCATION && it != Manifest.permission.POST_NOTIFICATIONS }.all { context.checkSelfPermission(it) == android.content.pm.PackageManager.PERMISSION_GRANTED }

/**
 * Google Nearby Connections with the P2P_CLUSTER strategy (any phone can connect to any
 * other). Connections are accepted automatically: there is no PIN to compare because every
 * message is sealed with the group key, so a stranger who connects can't read or add anything.
 * Callbacks arrive on the main thread; the shared code hops to its own thread.
 */
class NearbyConnectionsTransport(context: Context) : NearbyTransport {
    private val appContext = context.applicationContext
    private val client = Nearby.getConnectionsClient(appContext)
    private var listener: NearbyListener? = null
    private var localName = ""
    private val remoteNames = mutableMapOf<String, String>()

    private val payloads = object : PayloadCallback() {
        override fun onPayloadReceived(endpointId: String, payload: Payload) {
            payload.asBytes()?.let { listener?.onMessage(endpointId, it.decodeToString()) }
        }

        override fun onPayloadTransferUpdate(endpointId: String, update: PayloadTransferUpdate) {}
    }

    private val connections = object : ConnectionLifecycleCallback() {
        override fun onConnectionInitiated(endpointId: String, info: ConnectionInfo) {
            remoteNames[endpointId] = info.endpointName
            client.acceptConnection(endpointId, payloads)
                .addOnFailureListener { listener?.onConnectionFailed(endpointId, describe(it)) }
        }

        override fun onConnectionResult(endpointId: String, result: ConnectionResolution) {
            if (result.status.isSuccess) {
                listener?.onConnected(endpointId, remoteNames[endpointId].orEmpty())
            } else {
                listener?.onConnectionFailed(endpointId, result.status.statusMessage ?: "code ${result.status.statusCode}")
            }
        }

        override fun onDisconnected(endpointId: String) {
            remoteNames.remove(endpointId)
            listener?.onDisconnected(endpointId)
        }
    }

    private val discovery = object : EndpointDiscoveryCallback() {
        override fun onEndpointFound(endpointId: String, info: DiscoveredEndpointInfo) {
            listener?.onEndpointFound(endpointId, info.endpointName)
        }

        override fun onEndpointLost(endpointId: String) {
            listener?.onEndpointLost(endpointId)
        }
    }

    override fun start(serviceId: String, endpointName: String, listener: NearbyListener) {
        stop()
        this.listener = listener
        localName = endpointName
        if (!hasNearbyPermissions(appContext)) {
            listener.onError("Needs the Nearby devices and Location permissions (location is never read)")
            return
        }
        client.startAdvertising(
            endpointName, serviceId, connections,
            AdvertisingOptions.Builder().setStrategy(Strategy.P2P_CLUSTER).build(),
        ).addOnFailureListener { listener.onError("Nearby advertising failed: ${describe(it)}") }
        client.startDiscovery(
            serviceId, discovery,
            DiscoveryOptions.Builder().setStrategy(Strategy.P2P_CLUSTER).build(),
        ).addOnFailureListener { listener.onError("Nearby discovery failed: ${describe(it)}") }
    }

    override fun stop() {
        client.stopAdvertising()
        client.stopDiscovery()
        client.stopAllEndpoints()
        remoteNames.clear()
        listener = null
    }

    override fun connect(endpointId: String) {
        client.requestConnection(localName, endpointId, connections)
            .addOnFailureListener { listener?.onConnectionFailed(endpointId, describe(it)) }
    }

    override fun send(endpointId: String, message: String) {
        client.sendPayload(endpointId, Payload.fromBytes(message.encodeToByteArray()))
            .addOnFailureListener { listener?.onError("Nearby send failed: ${describe(it)}") }
    }

    override fun disconnect(endpointId: String) {
        client.disconnectFromEndpoint(endpointId)
    }

    /** ApiException messages look like "8034: MISSING_PERMISSION_…", which is useful as is. */
    private fun describe(e: Exception): String =
        (e as? ApiException)?.message ?: e.message ?: e::class.simpleName.orEmpty()
}
