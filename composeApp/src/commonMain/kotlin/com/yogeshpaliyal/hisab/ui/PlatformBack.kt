package com.yogeshpaliyal.hisab.ui

import androidx.compose.runtime.Composable

/** System back on Android; iOS uses the on-screen back button (and edge swipe in a later version). */
@Composable
expect fun PlatformBackHandler(enabled: Boolean = true, onBack: () -> Unit)
