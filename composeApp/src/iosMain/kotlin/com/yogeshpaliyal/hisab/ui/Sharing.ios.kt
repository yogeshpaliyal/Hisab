package com.yogeshpaliyal.hisab.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import kotlinx.cinterop.ExperimentalForeignApi
import platform.Foundation.NSString
import platform.Foundation.NSTemporaryDirectory
import platform.Foundation.NSURL
import platform.Foundation.NSUTF8StringEncoding
import platform.Foundation.writeToFile
import platform.UIKit.UIActivityViewController
import platform.UIKit.UIApplication

/**
 * iOS: shares the sync update as a .hisab file (Hisab registers that file type, so tapping it
 * in WhatsApp or Files offers "Open in Hisab"); falls back to text. Import is by opening the
 * file with Hisab, or pasting.
 */
@OptIn(ExperimentalForeignApi::class)
@Composable
actual fun rememberFileSharing(onPicked: (String) -> Unit): FileSharing = remember {
    FileSharing(
        share = { fileName, content ->
            val path = NSTemporaryDirectory() + fileName
            @Suppress("CAST_NEVER_SUCCEEDS")
            val written = (content as NSString).writeToFile(path, atomically = true, encoding = NSUTF8StringEncoding, error = null)
            val item: Any = if (written) NSURL.fileURLWithPath(path) else content
            val sheet = UIActivityViewController(activityItems = listOf(item), applicationActivities = null)
            UIApplication.sharedApplication.keyWindow?.rootViewController?.presentViewController(sheet, animated = true, completion = null)
        },
        pickFile = null,
    )
}
