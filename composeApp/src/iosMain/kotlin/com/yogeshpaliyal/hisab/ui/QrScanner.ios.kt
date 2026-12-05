package com.yogeshpaliyal.hisab.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import com.yogeshpaliyal.hisab.IosHost
import com.yogeshpaliyal.hisab.platform.QrScanListener

/** Scans with the Swift-side VisionKit scanner (iosApp/QrScannerIOS.swift). */
@Composable
actual fun rememberQrScanner(onScanned: (String) -> Unit, onError: (String) -> Unit): (() -> Unit)? {
    val scanner = IosHost.deps?.qrScanner ?: return null
    val scanned by rememberUpdatedState(onScanned)
    val failed by rememberUpdatedState(onError)
    return remember(scanner) {
        {
            scanner.scan(object : QrScanListener {
                override fun onScanned(text: String) = scanned(text)
                override fun onFailed(message: String) = failed(message)
            })
        }
    }
}
