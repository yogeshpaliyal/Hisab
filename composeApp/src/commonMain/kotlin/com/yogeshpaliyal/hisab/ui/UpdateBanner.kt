package com.yogeshpaliyal.hisab.ui

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/** The "What's new" bullets from GitHub release notes, as short lines. */
private fun highlights(notes: String): List<String> =
    notes.lines().map { it.trim() }.filter { it.startsWith("- ") }.map { it.removePrefix("- ") }.take(4)

/** Shows an available update and its progress; nothing when there's no update. */
@Composable
fun UpdateBanner(updater: AppUpdater?, modifier: Modifier = Modifier) {
    updater ?: return
    val state by updater.state.collectAsState()
    val title: String
    val body: String?
    var progress: Float? = null
    var primary: Pair<String, () -> Unit>? = null
    var secondary: Pair<String, () -> Unit>? = null
    when (val s = state) {
        is UpdateState.Available -> {
            title = "Update available · ${s.info.version}"
            body = highlights(s.info.notes).joinToString("\n") { "• $it" }.ifEmpty { null }
            primary = "Update" to updater.update
            secondary = "Later" to updater.dismiss
        }
        is UpdateState.Downloading -> {
            title = "Downloading ${s.info.version}…"
            body = null
            progress = s.progress
        }
        is UpdateState.NeedsPermission -> {
            title = "One step to update"
            body = "Allow Hisab to install updates (Install unknown apps), then come back and tap Update."
            primary = "Update" to updater.update
            secondary = "Later" to updater.dismiss
        }
        is UpdateState.Installing -> {
            title = "Installing ${s.info.version}"
            body = "Confirm on Android's screen. Hisab restarts as the new version; your data stays."
            secondary = "Not seeing it?" to updater.installOtherWay
        }
        is UpdateState.ReadyToInstall -> {
            title = "Ready to install ${s.info.version}"
            body = "Tap Install and confirm. Hisab restarts as the new version; your data stays."
            primary = "Install" to updater.update
            secondary = "Other way" to updater.installOtherWay
        }
        is UpdateState.Checking -> {
            title = "Checking for updates…"
            body = null
        }
        is UpdateState.UpToDate -> {
            title = "You're up to date"
            body = "Hisab ${updater.currentVersion} is the newest version."
            secondary = "OK" to updater.dismiss
        }
        is UpdateState.Failed -> {
            title = "Update"
            body = s.message
            secondary = "OK" to updater.dismiss
        }
        else -> return
    }
    Surface(
        color = MaterialTheme.colorScheme.tertiaryContainer,
        contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
        shape = MaterialTheme.shapes.extraLarge,
        modifier = modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp).animateContentSize(Motion.bouncy()),
    ) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            body?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
            progress?.let { p -> LinearProgressIndicator(progress = { p }, modifier = Modifier.fillMaxWidth()) }
            if (primary != null || secondary != null) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
                    secondary?.let { (label, action) -> TextButton(onClick = action) { Text(label) } }
                    primary?.let { (label, action) -> Button(onClick = action, shape = MaterialTheme.shapes.large) { Text(label) } }
                }
            }
        }
    }
}

/** "Hisab 0.1.0 · Check for updates", at the bottom of the groups list. */
@Composable
fun VersionRow(updater: AppUpdater?) {
    updater ?: return
    val state by updater.state.collectAsState()
    Column(Modifier.fillMaxWidth().padding(top = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            "Hisab ${updater.currentVersion}" + when (state) {
                UpdateState.Checking -> " · checking…"
                UpdateState.UpToDate -> " · up to date"
                else -> ""
            },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        TextButton(onClick = { updater.check(false) }) { Text("Check for updates") }
    }
}
