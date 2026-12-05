package com.yogeshpaliyal.hisab.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import com.yogeshpaliyal.hisab.hasNearbyPermissions
import com.yogeshpaliyal.hisab.nearbyPermissions

@Composable
actual fun rememberNearbyPermission(onGranted: () -> Unit): NearbyPermissionState {
    val context = LocalContext.current
    var granted by remember { mutableStateOf(hasNearbyPermissions(context)) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        granted = hasNearbyPermissions(context)
        if (granted) onGranted()
    }
    val request = { launcher.launch(nearbyPermissions().toTypedArray()) }
    LaunchedEffect(Unit) { if (!granted) request() }
    return NearbyPermissionState(granted, request)
}
