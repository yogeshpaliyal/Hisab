package com.yogeshpaliyal.hisab.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.yogeshpaliyal.hisab.app.GroupInfo
import com.yogeshpaliyal.hisab.app.HisabApp
import kotlinx.coroutines.launch

private val Green = Color(0xFF1B7F5A)

@Composable
fun HisabTheme(content: @Composable () -> Unit) {
    val colors = if (isSystemInDarkTheme()) darkColorScheme(primary = Color(0xFF7FD8B0))
    else lightColorScheme(primary = Green)
    MaterialTheme(colorScheme = colors) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) { content() }
    }
}

@Composable
fun HisabRoot(app: HisabApp) = HisabTheme {
    val device by app.device.collectAsState()
    var openGroupId by remember { mutableStateOf<String?>(null) }
    val groups by app.groups.collectAsState()

    val open = groups.firstOrNull { it.groupId == openGroupId }
    when {
        device == null -> NameScreen(app.defaultName) { app.setMyName(it) }
        open != null -> GroupScreen(app, app.controller(open), onBack = { openGroupId = null })
        else -> GroupListScreen(app, groups, onOpen = { openGroupId = it.groupId })
    }
}

@Composable
private fun NameScreen(suggested: String, onDone: (String) -> Unit) {
    var name by remember { mutableStateOf("") }
    Column(
        Modifier.fillMaxSize().safeDrawingPadding().padding(24.dp),
        verticalArrangement = Arrangement.Center,
    ) {
        Text("Hisab", style = MaterialTheme.typography.displaySmall, color = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.height(8.dp))
        Text(
            "Share expenses with your roommates. Everything stays on your phones and syncs directly over your Wi-Fi. No account, no server.",
            style = MaterialTheme.typography.bodyLarge,
        )
        Spacer(Modifier.height(24.dp))
        OutlinedTextField(
            value = name,
            onValueChange = { name = it },
            label = { Text("Your name") },
            placeholder = { Text(suggested) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(16.dp))
        Button(
            onClick = { onDone(name.ifBlank { suggested }) },
            modifier = Modifier.fillMaxWidth(),
        ) { Text("Continue") }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun GroupListScreen(app: HisabApp, groups: List<GroupInfo>, onOpen: (GroupInfo) -> Unit) {
    var creating by remember { mutableStateOf(false) }
    var joining by remember { mutableStateOf(false) }

    Scaffold(topBar = { TopAppBar(title = { Text("Hisab") }) }) { padding ->
        LazyColumn(
            Modifier.fillMaxSize().padding(padding).padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
                    Button(onClick = { creating = true }, modifier = Modifier.weight(1f)) { Text("New group") }
                    OutlinedButton(onClick = { joining = true }, modifier = Modifier.weight(1f)) { Text("Join group") }
                }
            }
            if (groups.isEmpty()) item {
                Text(
                    "Make a group for your flat, then let your roommates scan its code from the Sync tab.",
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(top = 24.dp),
                )
            }
            items(groups.sortedBy { it.name.lowercase() }, key = { it.groupId }) { g ->
                Card(Modifier.fillMaxWidth().clickable { onOpen(g) }) {
                    Column(Modifier.padding(16.dp)) {
                        Text(g.name, style = MaterialTheme.typography.titleMedium)
                    }
                }
            }
        }
    }

    if (creating) {
        TextInputDialog(
            title = "New group",
            label = "Group name",
            placeholder = "Flat 302",
            confirm = "Create",
            onDismiss = { creating = false },
            onConfirm = { name -> onOpen(app.createGroup(name)); creating = false; null },
        )
    }
    if (joining) {
        val scope = rememberCoroutineScope()
        TextInputDialog(
            title = "Join group",
            label = "Invite code",
            placeholder = "hisab:…",
            confirm = "Join",
            supporting = "Ask a roommate to open the group's Sync tab and copy the code (QR scanning comes next).",
            onDismiss = { joining = false },
            onConfirmSuspend = { code ->
                app.joinGroup(code).fold(
                    onSuccess = { onOpen(it); joining = false; null },
                    onFailure = { it.message ?: "Couldn't join" },
                )
            },
            scope = scope,
        )
    }
}

/** Simple one-field dialog. Confirm handlers return an error message to show, or null when done. */
@Composable
fun TextInputDialog(
    title: String,
    label: String,
    placeholder: String,
    confirm: String,
    onDismiss: () -> Unit,
    supporting: String? = null,
    initial: String = "",
    onConfirm: ((String) -> String?)? = null,
    onConfirmSuspend: (suspend (String) -> String?)? = null,
    scope: kotlinx.coroutines.CoroutineScope? = null,
) {
    var text by remember { mutableStateOf(initial) }
    var error by remember { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                supporting?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it; error = null },
                    label = { Text(label) },
                    placeholder = { Text(placeholder) },
                    isError = error != null,
                    supportingText = error?.let { { Text(it) } },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            TextButton(onClick = {
                if (onConfirm != null) error = onConfirm(text)
                else if (onConfirmSuspend != null && scope != null) scope.launch { error = onConfirmSuspend(text) }
            }) { Text(confirm) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
fun EmptyHint(text: String) {
    Column(Modifier.fillMaxWidth().padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
