package com.yogeshpaliyal.hisab.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.yogeshpaliyal.hisab.app.HisabApp
import com.yogeshpaliyal.hisab.app.ImportResult
import kotlinx.coroutines.launch

/**
 * Import a sync file (or an invite) a roommate shared over WhatsApp etc.: choose the file,
 * or paste its text. [onImported] gets the result so the caller can open the group.
 */
@Composable
fun ImportDialog(app: HisabApp, onDismiss: () -> Unit, onImported: (ImportResult) -> Unit) {
    var text by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    fun import(content: String) {
        busy = true
        scope.launch {
            app.importShared(content).fold(
                onSuccess = { onImported(it) },
                onFailure = { error = it.message ?: "Couldn't import" },
            )
            busy = false
        }
    }

    val sharing = rememberFileSharing(onPicked = ::import)

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = MaterialTheme.shapes.extraLarge,
        title = { Text("Import updates", style = MaterialTheme.typography.headlineSmall) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    "Got a Hisab file from a roommate on WhatsApp? Choose it here, or in WhatsApp long-press the file, tap Share and pick Hisab.",
                    style = MaterialTheme.typography.bodyMedium,
                )
                sharing.pickFile?.let { pick ->
                    FilledTonalButton(
                        onClick = pick,
                        enabled = !busy,
                        modifier = Modifier.fillMaxWidth().height(52.dp),
                        shape = MaterialTheme.shapes.large,
                    ) { Text("Choose file") }
                }
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it; error = null },
                    label = { Text("…or paste the text") },
                    isError = error != null,
                    supportingText = error?.let { { Text(it) } },
                    maxLines = 3,
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            Button(onClick = { import(text) }, enabled = text.isNotBlank() && !busy) { Text("Import") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

/** Picks up files shared to Hisab from other apps and imports them, then reports what happened. */
@Composable
fun IncomingShareHandler(app: HisabApp, onOpenGroup: (String) -> Unit) {
    val incoming by app.incoming.collectAsState()
    val device by app.device.collectAsState()
    var outcome by remember { mutableStateOf<Result<ImportResult>?>(null) }

    LaunchedEffect(incoming, device) {
        val text = incoming ?: return@LaunchedEffect
        if (device == null) return@LaunchedEffect // finish the name screen first
        app.consumeIncoming()
        outcome = app.importShared(text)
    }

    outcome?.let { result ->
        ImportOutcomeDialog(
            result = result,
            onDismiss = { outcome = null },
            onOpen = { id -> outcome = null; onOpenGroup(id) },
        )
    }
}

@Composable
fun ImportOutcomeDialog(result: Result<ImportResult>, onDismiss: () -> Unit, onOpen: (String) -> Unit) {
    val ok = result.getOrNull()
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = MaterialTheme.shapes.extraLarge,
        title = {
            Text(
                if (ok == null) "Couldn't import" else if (ok.newChanges == 0 && ok.fromName == "an invite") "Joined ${ok.groupName}" else "Imported",
                style = MaterialTheme.typography.headlineSmall,
            )
        },
        text = {
            Text(
                when {
                    ok == null -> result.exceptionOrNull()?.message ?: "Something went wrong"
                    ok.fromName == "an invite" -> "Your roommates' expenses will arrive when you next sync, or when someone sends you an update file."
                    ok.newChanges == 0 -> "Nothing new from ${ok.fromName}: ${ok.groupName} already had everything in this file."
                    ok.newChanges == 1 -> "1 new change from ${ok.fromName} added to ${ok.groupName}."
                    else -> "${ok.newChanges} new changes from ${ok.fromName} added to ${ok.groupName}."
                },
            )
        },
        confirmButton = {
            if (ok != null) Button(onClick = { onOpen(ok.groupId) }) { Text("Open group") }
            else Button(onClick = onDismiss) { Text("OK") }
        },
        dismissButton = { if (ok != null) TextButton(onClick = onDismiss) { Text("Close") } },
    )
}

/** Join a roommate's group: scan the QR on their Sync tab, or paste the invite code. */
@Composable
fun JoinDialog(app: HisabApp, onDismiss: () -> Unit, onJoined: (groupId: String) -> Unit) {
    var code by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    fun join(text: String) {
        busy = true
        scope.launch {
            app.importShared(text).fold(
                onSuccess = { onJoined(it.groupId) },
                onFailure = { error = it.message ?: "Couldn't join" },
            )
            busy = false
        }
    }

    val scan = rememberQrScanner(onScanned = ::join, onError = { error = it })

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = MaterialTheme.shapes.extraLarge,
        title = { Text("Join a group", style = MaterialTheme.typography.headlineSmall) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    "On a roommate's phone, open the group and go to Sync. Scan the QR code there, or paste the invite code they sent you.",
                    style = MaterialTheme.typography.bodyMedium,
                )
                if (scan != null) {
                    Button(
                        onClick = scan,
                        enabled = !busy,
                        modifier = Modifier.fillMaxWidth().height(56.dp),
                        shape = MaterialTheme.shapes.large,
                    ) {
                        Icon(Icons.Default.Search, null)
                        Spacer(Modifier.width(8.dp))
                        Text("Scan QR code", style = MaterialTheme.typography.titleMedium)
                    }
                }
                OutlinedTextField(
                    value = code,
                    onValueChange = { code = it; error = null },
                    label = { Text(if (scan != null) "…or paste the invite code" else "Invite code") },
                    placeholder = { Text("hisab:…") },
                    isError = error != null,
                    supportingText = error?.let { { Text(it) } },
                    maxLines = 3,
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            FilledTonalButton(onClick = { join(code) }, enabled = code.isNotBlank() && !busy) { Text("Join") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

/** Change your own name; it's sent to every group you're in. */
@Composable
fun RenameMeDialog(app: HisabApp, onDismiss: () -> Unit) {
    val scope = rememberCoroutineScope()
    TextInputDialog(
        title = "Your name",
        label = "What roommates call you",
        placeholder = app.defaultName,
        confirm = "Save",
        initial = app.device.value?.name.orEmpty(),
        supporting = "Your usual name, used in all your groups except where you picked a different one. Others see it after their next sync.",
        onDismiss = onDismiss,
        onConfirmSuspend = { name -> app.renameMe(name).also { if (it == null) onDismiss() } },
        scope = scope,
    )
}
