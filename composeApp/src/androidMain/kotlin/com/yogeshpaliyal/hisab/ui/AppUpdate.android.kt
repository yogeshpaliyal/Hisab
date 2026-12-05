package com.yogeshpaliyal.hisab.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import com.yogeshpaliyal.hisab.Updater

@Composable
actual fun rememberAppUpdater(): AppUpdater? {
    val context = LocalContext.current.applicationContext
    return remember(context) {
        val updater = Updater.get(context)
        AppUpdater(
            currentVersion = updater.currentVersion,
            state = updater.state,
            check = { quiet -> updater.check(quiet) },
            update = { updater.update() },
            installOtherWay = { updater.installOtherWay() },
            dismiss = { updater.dismiss() },
        )
    }
}
