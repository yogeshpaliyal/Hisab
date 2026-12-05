package com.yogeshpaliyal.hisab.ui

import androidx.compose.runtime.Composable

/**
 * Sending a sync file to someone far away (WhatsApp, Telegram, email…) and picking a
 * received one. [pickFile] is null where picking isn't supported yet; pasting still works.
 */
class FileSharing(
    val share: (fileName: String, content: String) -> Unit,
    val pickFile: (() -> Unit)?,
)

@Composable
expect fun rememberFileSharing(onPicked: (String) -> Unit): FileSharing
