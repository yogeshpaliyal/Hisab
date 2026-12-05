package com.yogeshpaliyal.hisab.ui

import androidx.compose.runtime.Composable

/** Not on iOS yet: join by pasting the invite code (the iOS Camera app can read the QR too). */
@Composable
actual fun rememberQrScanner(onScanned: (String) -> Unit, onError: (String) -> Unit): (() -> Unit)? = null
