package com.yogeshpaliyal.hisab

import android.content.Context
import android.os.Build
import android.provider.Settings
import com.yogeshpaliyal.hisab.platform.PlatformDeps
import com.yogeshpaliyal.hisab.platform.HisabSync
import com.yogeshpaliyal.mela.android.AesGcmCrypto
import com.yogeshpaliyal.mela.android.NearbyConnectionsTransport
import com.yogeshpaliyal.mela.android.NsdDiscovery

fun androidPlatformDeps(context: Context): PlatformDeps {
    val app = context.applicationContext
    val deviceName = Settings.Global.getString(app.contentResolver, Settings.Global.DEVICE_NAME)
        ?: Build.MODEL
    return PlatformDeps(
        dataDir = app.filesDir.absolutePath,
        defaultName = deviceName,
        crypto = AesGcmCrypto,
        discovery = NsdDiscovery(app, HisabSync.SERVICE_TYPE),
        nearby = NearbyConnectionsTransport(app),
        background = AndroidBackgroundSync(app),
        notifier = AndroidChangeNotifier(app),
        radios = AndroidRadios(app),
        qrScanner = null, // Android scans with Google's code scanner, from Compose
    )
}
