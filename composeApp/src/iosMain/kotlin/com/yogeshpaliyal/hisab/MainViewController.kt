package com.yogeshpaliyal.hisab

import androidx.compose.ui.window.ComposeUIViewController
import com.yogeshpaliyal.hisab.app.HisabApp
import com.yogeshpaliyal.hisab.platform.PlatformDeps
import com.yogeshpaliyal.hisab.ui.HisabRoot
import platform.UIKit.UIViewController

/** What the Swift side handed over, for iOS-only UI pieces (QR scanning). */
internal object IosHost {
    var deps: PlatformDeps? = null
    var app: HisabApp? = null
    var pendingOpenGroup: String? = null
}

/** Called from Swift (iosApp/ContentView.swift) with the iOS implementations of [PlatformDeps]. */
fun MainViewController(deps: PlatformDeps): UIViewController {
    IosHost.deps = deps
    val instance = IosHost.app ?: HisabApp(deps).also { IosHost.app = it }
    IosHost.pendingOpenGroup?.let { instance.requestOpen(it); IosHost.pendingOpenGroup = null }
    return ComposeUIViewController { HisabRoot(instance) }
}

/** A .hisab file or text opened with Hisab (Files, WhatsApp "Open in…"). Called from Swift. */
fun offerSharedText(text: String) {
    IosHost.app?.offerShared(text)
}

/** The app came to the front or went to the background. Called from Swift (scene phase). */
fun setAppForeground(on: Boolean) {
    IosHost.app?.setForeground(on)
}

/** A "what changed" notification was tapped: open its group (even on a cold start). Called from Swift. */
fun openGroupFromNotification(groupId: String) {
    val app = IosHost.app
    if (app != null) app.requestOpen(groupId) else IosHost.pendingOpenGroup = groupId
}

/** iOS woke Hisab in the background for a short sync. Called from Swift (IosBackgroundSync). */
fun backgroundSyncPass() {
    IosHost.app?.backgroundSyncPass()
}
