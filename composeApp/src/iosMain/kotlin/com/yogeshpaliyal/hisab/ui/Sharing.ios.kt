package com.yogeshpaliyal.hisab.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import platform.UIKit.UIActivityViewController
import platform.UIKit.UIApplication

/** iOS: shares the file contents as text through the system share sheet; import is by pasting. */
@Composable
actual fun rememberFileSharing(onPicked: (String) -> Unit): FileSharing = remember {
    FileSharing(
        share = { _, content ->
            val sheet = UIActivityViewController(activityItems = listOf(content), applicationActivities = null)
            UIApplication.sharedApplication.keyWindow?.rootViewController?.presentViewController(sheet, animated = true, completion = null)
        },
        pickFile = null,
    )
}
