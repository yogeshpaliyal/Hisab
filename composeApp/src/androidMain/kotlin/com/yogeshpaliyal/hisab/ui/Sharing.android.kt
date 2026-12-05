package com.yogeshpaliyal.hisab.ui

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.FileProvider
import com.yogeshpaliyal.hisab.HISAB_MIME
import java.io.File

@Composable
actual fun rememberFileSharing(onPicked: (String) -> Unit): FileSharing {
    val context = LocalContext.current
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            context.contentResolver.openInputStream(uri)?.use { onPicked(it.readBytes().decodeToString()) }
        }
    }
    return remember(context) {
        FileSharing(
            share = { fileName, content ->
                val dir = File(context.cacheDir, "shared").apply { mkdirs() }
                val file = File(dir, fileName).apply { writeText(content) }
                val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", file)
                val send = Intent(Intent.ACTION_SEND).apply {
                    // Hisab's own type: WhatsApp sends it as a document (not a huge text
                    // message), and tapping it on the other phone opens Hisab directly.
                    type = HISAB_MIME
                    putExtra(Intent.EXTRA_STREAM, uri)
                    putExtra(Intent.EXTRA_SUBJECT, fileName)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                context.startActivity(Intent.createChooser(send, "Send Hisab updates").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            },
            pickFile = { picker.launch(arrayOf("*/*")) },
        )
    }
}
