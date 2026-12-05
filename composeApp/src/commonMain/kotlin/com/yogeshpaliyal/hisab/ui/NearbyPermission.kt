package com.yogeshpaliyal.hisab.ui

import androidx.compose.runtime.Composable

/**
 * Asks for the Bluetooth / nearby-devices permissions Nearby sync needs, once, when a group
 * opens. Returns a function the Sync tab's "Allow" button can call to ask again.
 * [onGranted] runs when the person grants them, so sync can restart with Nearby on.
 */
@Composable
expect fun rememberNearbyPermission(onGranted: () -> Unit): NearbyPermissionState

class NearbyPermissionState(val granted: Boolean, val request: () -> Unit)
