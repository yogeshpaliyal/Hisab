package com.yogeshpaliyal.hisab.ui

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import com.yogeshpaliyal.hisab.app.HisabApp

private const val REPO_URL = "https://github.com/yogeshpaliyal/Hisab"

/** Settings: your name, background sync, updates, importing a shared file, and about. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(app: HisabApp, updater: AppUpdater?, onBack: () -> Unit, onHowItWorks: () -> Unit = {}) {
    val me by app.device.collectAsState()
    val background by app.backgroundSync.collectAsState()
    val updateState = updater?.state?.collectAsState()?.value
    val uri = LocalUriHandler.current
    val supportsWallpaper = dynamicColorScheme(false) != null
    val appSharing = rememberAppSharing()
    val notifications = rememberNotificationAccess()
    var renaming by remember { mutableStateOf(false) }
    var importing by remember { mutableStateOf(false) }
    PlatformBackHandler(onBack = onBack)

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Settings") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface),
            )
        },
    ) { padding ->
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(top = padding.calculateTopPadding(), bottom = padding.calculateBottomPadding())) {
            item { SectionTitle("You") }
            item {
                GroupedRow(0, 1, onClick = { renaming = true }) {
                    Avatar(me?.name.orEmpty(), me?.id.orEmpty())
                    TwoLines(me?.name ?: "", "Your name · tap to change. Roommates see it after their next sync.")
                }
            }

            if (supportsWallpaper) {
                item { SectionTitle("Look") }
                item {
                    val wallpaper by app.wallpaperColors.collectAsState()
                    GroupedRow(0, 1, onClick = { app.setWallpaperColors(!wallpaper) }) {
                        TwoLines(
                            "Match wallpaper colours",
                            if (wallpaper) "Using your phone's Material You colours." else "Using Hisab's green, with the clearest contrast.",
                        )
                        Switch(checked = wallpaper, onCheckedChange = { app.setWallpaperColors(it) })
                    }
                }
            }

            if (notifications != null) {
                item { SectionTitle("Notifications") }
                item {
                    GroupedRow(0, 1, onClick = notifications.fix) {
                        TwoLines(
                            "Changes from roommates",
                            if (notifications.enabled) "On: you're told when roommates add, edit or delete expenses."
                            else "Off: tap to turn on, or you won't hear about roommates' changes.",
                        )
                        Switch(checked = notifications.enabled, onCheckedChange = { notifications.fix() })
                    }
                }
            }

            if (app.supportsBackgroundSync) {
                item { SectionTitle("Sync") }
                item {
                    GroupedRow(0, 1, onClick = { app.setBackgroundSync(!background) }) {
                        TwoLines(
                            "Keep syncing in the background",
                            if (background) "Your last opened group syncs even when Hisab is closed, with a silent notification."
                            else "Syncs only while Hisab is open.",
                        )
                        Switch(checked = background, onCheckedChange = { app.setBackgroundSync(it) })
                    }
                }
            }

            if (updater != null) {
                item { SectionTitle("Updates") }
                item { UpdateBanner(updater) }
                item {
                    GroupedRow(0, 1, onClick = { updater.check(false) }) {
                        TwoLines(
                            "Check for updates",
                            "Hisab ${updater.currentVersion}" + when (updateState) {
                                UpdateState.Checking -> " · checking…"
                                UpdateState.UpToDate -> " · up to date"
                                else -> ""
                            },
                        )
                    }
                }
            }

            item { SectionTitle("Data") }
            item {
                GroupedRow(0, 1, onClick = { importing = true }) {
                    TwoLines("Import an update file", "A .hisab file a roommate sent you, or an invite code.")
                }
            }

            item { SectionTitle("Share Hisab") }
            appSharing.shareApk?.let { shareApk ->
                item {
                    GroupedRow(0, 2, onClick = shareApk) {
                        TwoLines("Send the app", "Share this app as an APK file on WhatsApp, Nearby Share, Bluetooth…")
                    }
                }
            }
            item {
                GroupedRow(if (appSharing.shareApk != null) 1 else 0, if (appSharing.shareApk != null) 2 else 1, onClick = appSharing.shareLink) {
                    TwoLines("Send a download link", "A link to the latest Hisab on GitHub.")
                }
            }

            item { SectionTitle("About") }
            item {
                GroupedRow(0, 3, onClick = onHowItWorks) {
                    TwoLines("How Hisab works", "The four-page intro, with pictures.")
                }
            }
            item {
                GroupedRow(1, 3, onClick = { uri.openUri("$REPO_URL/blob/main/PRIVACY.md") }) {
                    TwoLines("Privacy", "No account, no server, no analytics. Read the policy.")
                }
            }
            item {
                GroupedRow(2, 3, onClick = { uri.openUri(REPO_URL) }) {
                    TwoLines("Source code", "Hisab is open source on GitHub.")
                }
            }
        }
    }

    if (renaming) RenameMeDialog(app, onDismiss = { renaming = false })
    if (importing) {
        ImportDialog(app, onDismiss = { importing = false }, onImported = { importing = false })
    }
}
