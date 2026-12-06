package com.yogeshpaliyal.hisab.ui

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import com.yogeshpaliyal.mela.android.hasNearbyPermissions
import com.yogeshpaliyal.mela.android.nearbyPermissions

@Composable
actual fun rememberNearbyPermission(onGranted: () -> Unit): NearbyPermissionState {
    val context = LocalContext.current
    var granted by remember { mutableStateOf(hasNearbyPermissions(context)) }
    var askedByTap by remember { mutableStateOf(false) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        granted = hasNearbyPermissions(context)
        if (granted) {
            onGranted()
        } else if (askedByTap) {
            // Denied twice: Android no longer shows the prompt, so open Hisab's settings page.
            context.startActivity(
                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
        }
        askedByTap = false
    }
    LaunchedEffect(Unit) {
        if (!granted) launcher.launch(nearbyPermissions().toTypedArray())
    }
    return NearbyPermissionState(granted) {
        askedByTap = true
        launcher.launch(nearbyPermissions().toTypedArray())
    }
}
