package com.yogeshpaliyal.hisab.ui

import androidx.compose.runtime.Composable

/** Send Hisab itself to a friend: the installed app as an APK file, or a download link. */
class AppSharing(
    /** Null where the app can't be shared as a file (iOS). */
    val shareApk: (() -> Unit)?,
    val shareLink: () -> Unit,
    /** Share any text (an invite link) with the system share sheet. */
    val shareText: (String) -> Unit,
)

@Composable
expect fun rememberAppSharing(): AppSharing
