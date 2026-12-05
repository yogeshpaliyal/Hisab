package com.yogeshpaliyal.hisab.ui

import androidx.compose.runtime.Composable

/**
 * Starts a QR scan and returns the scanned text through [onScanned]. Returns null where
 * scanning isn't available (iOS for now), so the UI shows paste only.
 */
@Composable
expect fun rememberQrScanner(onScanned: (String) -> Unit, onError: (String) -> Unit): (() -> Unit)?
