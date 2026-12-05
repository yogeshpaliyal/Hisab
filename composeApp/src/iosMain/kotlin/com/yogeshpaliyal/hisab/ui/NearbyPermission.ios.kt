package com.yogeshpaliyal.hisab.ui

import androidx.compose.runtime.Composable

/** Nearby Connections isn't wired up on iOS yet; Wi-Fi (Bonjour) sync is used there. */
@Composable
actual fun rememberNearbyPermission(onGranted: () -> Unit): NearbyPermissionState =
    NearbyPermissionState(granted = true, request = {})
