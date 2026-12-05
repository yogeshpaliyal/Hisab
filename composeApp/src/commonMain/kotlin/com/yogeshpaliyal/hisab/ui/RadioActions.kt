package com.yogeshpaliyal.hisab.ui

import androidx.compose.runtime.Composable

/** Ask the system to turn a radio on. Null where apps can't (iOS: the person uses Control Centre). */
class RadioActions(val turnOnBluetooth: () -> Unit, val openWifi: () -> Unit)

@Composable
expect fun rememberRadioActions(): RadioActions?
