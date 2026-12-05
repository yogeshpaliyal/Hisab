package com.yogeshpaliyal.hisab.ui

import android.bluetooth.BluetoothAdapter
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext

@Composable
actual fun rememberRadioActions(): RadioActions? {
    val context = LocalContext.current
    return remember(context) {
        fun open(intent: Intent, fallback: Intent) {
            runCatching { context.startActivity(intent) }.onFailure { runCatching { context.startActivity(fallback) } }
        }
        RadioActions(
            // Shows Android's "Allow Hisab to turn on Bluetooth?" prompt.
            turnOnBluetooth = { open(Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE), Intent(Settings.ACTION_BLUETOOTH_SETTINGS)) },
            // Apps can't switch Wi-Fi on themselves (Android 10+): open the Wi-Fi panel.
            openWifi = {
                val panel = if (Build.VERSION.SDK_INT >= 29) Intent(Settings.Panel.ACTION_WIFI) else Intent(Settings.ACTION_WIFI_SETTINGS)
                open(panel, Intent(Settings.ACTION_WIFI_SETTINGS))
            },
        )
    }
}
