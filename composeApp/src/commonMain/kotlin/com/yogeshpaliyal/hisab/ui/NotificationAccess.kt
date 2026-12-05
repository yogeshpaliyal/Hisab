package com.yogeshpaliyal.hisab.ui

import androidx.compose.runtime.Composable

/** Whether Hisab may show notifications, and a way to fix it. Null where not applicable (iOS). */
class NotificationAccess(val enabled: Boolean, val fix: () -> Unit)

@Composable
expect fun rememberNotificationAccess(): NotificationAccess?
