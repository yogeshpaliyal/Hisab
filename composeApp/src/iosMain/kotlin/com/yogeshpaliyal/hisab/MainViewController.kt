package com.yogeshpaliyal.hisab

import androidx.compose.ui.window.ComposeUIViewController
import com.yogeshpaliyal.hisab.app.HisabApp
import com.yogeshpaliyal.hisab.platform.PlatformDeps
import com.yogeshpaliyal.hisab.ui.HisabRoot
import platform.UIKit.UIViewController

private var app: HisabApp? = null

/** Called from Swift (iosApp/ContentView.swift) with the iOS implementations of [PlatformDeps]. */
fun MainViewController(deps: PlatformDeps): UIViewController {
    val instance = app ?: HisabApp(deps).also { app = it }
    return ComposeUIViewController { HisabRoot(instance) }
}
