package com.yogeshpaliyal.hisab.ui

import androidx.compose.runtime.Composable
import kotlinx.coroutines.flow.StateFlow

/** A newer version that can be installed from inside the app. */
data class UpdateInfo(val version: String, val notes: String, val sizeBytes: Long)

sealed interface UpdateState {
    data object Idle : UpdateState
    data object Checking : UpdateState
    data object UpToDate : UpdateState
    data class Available(val info: UpdateInfo) : UpdateState
    data class Downloading(val info: UpdateInfo, val progress: Float) : UpdateState
    /** Android needs "Install unknown apps" allowed for Hisab first. */
    data class NeedsPermission(val info: UpdateInfo) : UpdateState
    data class Installing(val info: UpdateInfo) : UpdateState
    data class Failed(val message: String) : UpdateState
}

class AppUpdater(
    val currentVersion: String,
    val state: StateFlow<UpdateState>,
    /** Check now; [quiet] skips if checked recently and stays silent if up to date. */
    val check: (quiet: Boolean) -> Unit,
    /** Download and install the available version. */
    val update: () -> Unit,
    val dismiss: () -> Unit,
)

/** Null where the app updates through its store (iOS). */
@Composable
expect fun rememberAppUpdater(): AppUpdater?
