package com.yogeshpaliyal.hisab.ui

import android.content.Intent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.FileProvider
import com.yogeshpaliyal.hisab.BuildConfig
import java.io.File

private const val RELEASES = "https://github.com/yogeshpaliyal/Hisab/releases"

@Composable
actual fun rememberAppSharing(): AppSharing {
    val context = LocalContext.current
    return remember(context) {
        val link = if (BuildConfig.DEBUG) "$RELEASES/tag/latest-master" else "$RELEASES/latest"
        AppSharing(
            shareApk = {
                // The app installed on this phone is one APK (sideloaded builds have no splits):
                // copy it out so other apps can read it, then share it as a file.
                runCatching {
                    val dir = File(context.cacheDir, "shared").apply { mkdirs() }
                    val apk = File(dir, if (BuildConfig.DEBUG) "Hisab-debug.apk" else "Hisab.apk")
                    File(context.applicationInfo.sourceDir).copyTo(apk, overwrite = true)
                    val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", apk)
                    val send = Intent(Intent.ACTION_SEND).apply {
                        type = "application/vnd.android.package-archive"
                        putExtra(Intent.EXTRA_STREAM, uri)
                        putExtra(Intent.EXTRA_TEXT, "Hisab: split expenses with roommates. Install this, then I'll send you our group's invite.")
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                    context.startActivity(Intent.createChooser(send, "Share Hisab app"))
                }
            },
            shareLink = {
                val send = Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(
                        Intent.EXTRA_TEXT,
                        "Hisab: split expenses with roommates, no account, no server. Download the Android app (the .apk under Assets): $link",
                    )
                }
                context.startActivity(Intent.createChooser(send, "Share Hisab link"))
            },
            shareText = { text ->
                val send = Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_TEXT, text)
                }
                context.startActivity(Intent.createChooser(send, "Share invite"))
            },
        )
    }
}
