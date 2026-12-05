package com.yogeshpaliyal.hisab.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import platform.UIKit.UIActivityViewController
import platform.UIKit.UIApplication

@Composable
actual fun rememberAppSharing(): AppSharing = remember {
    AppSharing(
        shareApk = null,
        shareLink = {
            val text = "Hisab: split expenses with roommates, no account, no server. https://github.com/yogeshpaliyal/Hisab"
            val sheet = UIActivityViewController(activityItems = listOf(text), applicationActivities = null)
            UIApplication.sharedApplication.keyWindow?.rootViewController?.presentViewController(sheet, animated = true, completion = null)
        },
        shareText = { text ->
            val sheet = UIActivityViewController(activityItems = listOf(text), applicationActivities = null)
            UIApplication.sharedApplication.keyWindow?.rootViewController?.presentViewController(sheet, animated = true, completion = null)
        },
    )
}
