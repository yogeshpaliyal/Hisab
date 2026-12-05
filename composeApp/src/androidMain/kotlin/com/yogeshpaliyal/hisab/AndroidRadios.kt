package com.yogeshpaliyal.hisab

import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.wifi.WifiManager
import androidx.core.content.ContextCompat
import com.yogeshpaliyal.hisab.platform.RadioListener
import com.yogeshpaliyal.hisab.platform.RadioMonitor
import com.yogeshpaliyal.hisab.platform.Radios

/**
 * Bluetooth on/off, Wi-Fi on/off and "connected to a Wi-Fi network", reported whenever any of
 * them changes, so sync can restart by itself when a radio comes back.
 */
class AndroidRadios(context: Context) : RadioMonitor {
    private val context = context.applicationContext
    private val connectivity = this.context.getSystemService(ConnectivityManager::class.java)
    private val wifi = this.context.getSystemService(WifiManager::class.java)
    private val bluetooth = this.context.getSystemService(BluetoothManager::class.java)?.adapter

    override fun current(): Radios {
        val wifiConnected = runCatching {
            connectivity.allNetworks.any { connectivity.getNetworkCapabilities(it)?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true }
        }.getOrDefault(true)
        return Radios(
            wifiEnabled = runCatching { wifi.isWifiEnabled }.getOrDefault(true),
            wifiConnected = wifiConnected,
            bluetoothOn = runCatching { bluetooth?.isEnabled == true }.getOrDefault(true),
        )
    }

    override fun watch(listener: RadioListener) {
        val report = { listener.onChanged(current()) }
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(c: Context, i: Intent) = report()
        }
        val filter = IntentFilter().apply {
            addAction(BluetoothAdapter.ACTION_STATE_CHANGED)
            addAction(WifiManager.WIFI_STATE_CHANGED_ACTION)
        }
        ContextCompat.registerReceiver(context, receiver, filter, ContextCompat.RECEIVER_EXPORTED)
        runCatching {
            connectivity.registerNetworkCallback(
                NetworkRequest.Builder().addTransportType(NetworkCapabilities.TRANSPORT_WIFI).build(),
                object : ConnectivityManager.NetworkCallback() {
                    override fun onAvailable(network: Network) = report()
                    override fun onLost(network: Network) = report()
                },
            )
        }
    }
}
