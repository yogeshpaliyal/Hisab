package com.yogeshpaliyal.hisab.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LargeTopAppBar
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.yogeshpaliyal.hisab.app.GroupInfo
import com.yogeshpaliyal.hisab.app.HisabApp
import com.yogeshpaliyal.hisab.core.Money
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

@Composable
fun HisabRoot(app: HisabApp) = HisabTheme {
    val updater = rememberAppUpdater()
    LaunchedEffect(updater) { updater?.check(true) }
    val device by app.device.collectAsState()
    // Reopen the last group on launch; the back arrow still leads to the list of groups.
    var openGroupId by remember { mutableStateOf(app.lastOpenedGroupId) }
    val groups by app.groups.collectAsState()
    val open = groups.firstOrNull { it.groupId == openGroupId }
    LaunchedEffect(open?.groupId) { open?.let { app.setLastOpened(it.groupId) } }
    // Tapping a "what changed" notification opens that group.
    val openRequest by app.openRequest.collectAsState()
    LaunchedEffect(openRequest) {
        openRequest?.let { openGroupId = it; app.consumeOpenRequest() }
    }
    // Sync starts with the app (on the last opened group), not only when a group screen opens.
    LaunchedEffect(device != null) { if (device != null) app.resumeSync() }

    val screen = when {
        device == null -> "name"
        open != null -> "group:${open.groupId}"
        else -> "list"
    }
    AnimatedContent(
        targetState = screen,
        transitionSpec = { (fadeIn(Motion.snappy()) + scaleIn(Motion.bouncy(), initialScale = 0.94f)) togetherWith fadeOut(Motion.snappy()) },
        label = "screen",
    ) { target ->
        when {
            target == "name" -> NameScreen(app.defaultName) { app.setMyName(it) }
            target.startsWith("group:") -> {
                val g = groups.firstOrNull { "group:${it.groupId}" == target }
                if (g != null) GroupScreen(app, app.controller(g), updater, onBack = { openGroupId = null })
            }
            else -> GroupListScreen(app, groups, updater, onOpen = { openGroupId = it.groupId })
        }
    }
    IncomingShareHandler(app, onOpenGroup = { openGroupId = it })
}

@Composable
private fun NameScreen(suggested: String, onDone: (String) -> Unit) {
    var name by remember { mutableStateOf("") }
    Box(Modifier.fillMaxSize()) {
        Column(
            Modifier.fillMaxSize().safeDrawingPadding().padding(28.dp),
            verticalArrangement = Arrangement.Bottom,
        ) {
            HisabMark(size = 96.dp)
            Spacer(Modifier.height(24.dp))
            Text("Hisab", style = MaterialTheme.typography.displayLarge, color = MaterialTheme.colorScheme.onSurface)
            Spacer(Modifier.height(12.dp))
            Text(
                "Split expenses with your roommates. Everything stays on your phones and syncs directly, over Wi-Fi or Bluetooth. No account, no server.",
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Normal),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(32.dp))
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text("What should roommates call you?") },
                placeholder = { Text(suggested) },
                singleLine = true,
                shape = MaterialTheme.shapes.large,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(16.dp))
            Button(
                onClick = { onDone(name.ifBlank { suggested }) },
                modifier = Modifier.fillMaxWidth().height(60.dp),
                shape = RoundedCornerShape(50),
            ) { Text("Get started", style = MaterialTheme.typography.titleMedium) }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun GroupListScreen(app: HisabApp, groups: List<GroupInfo>, updater: AppUpdater?, onOpen: (GroupInfo) -> Unit) {
    var creating by remember { mutableStateOf(false) }
    var joining by remember { mutableStateOf(false) }
    var importing by remember { mutableStateOf(false) }
    var renaming by remember { mutableStateOf(false) }
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    val me by app.device.collectAsState()

    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            LargeTopAppBar(
                title = { Text(me?.name?.let { "Hi, $it" } ?: "Hisab") },
                actions = {
                    IconButton(onClick = { renaming = true }) { Icon(Icons.Default.Person, "Change your name") }
                },
                scrollBehavior = scrollBehavior,
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface),
            )
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { creating = true },
                icon = { Icon(Icons.Default.Add, null) },
                text = { Text("New group") },
                shape = MaterialTheme.shapes.large,
                containerColor = MaterialTheme.colorScheme.primaryContainer,
            )
        },
    ) { padding ->
        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(top = padding.calculateTopPadding(), bottom = 120.dp),
        ) {
            item { UpdateBanner(updater) }
            item {
                Row(
                    Modifier.padding(horizontal = 16.dp, vertical = 8.dp).fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    FilledTonalButton(
                        onClick = { joining = true },
                        modifier = Modifier.weight(1f).height(56.dp),
                        shape = MaterialTheme.shapes.large,
                    ) {
                        Icon(Icons.Default.Person, null)
                        HSpace(8.dp)
                        Text("Join group")
                    }
                    OutlinedButton(
                        onClick = { importing = true },
                        modifier = Modifier.weight(1f).height(56.dp),
                        shape = MaterialTheme.shapes.large,
                    ) { Text("Import file") }
                }
            }
            if (groups.isEmpty()) {
                item {
                    EmptyState(
                        emoji = "🏠",
                        title = "No groups yet",
                        body = "Make one for your flat, then let roommates join with the code on its Sync tab.",
                    )
                }
            } else {
                item { SectionTitle("Your groups") }
            }
            val sorted = groups.sortedBy { it.name.lowercase() }
            itemsIndexed(sorted, key = { _, g -> g.groupId }) { index, g ->
                val state by app.controller(g).state.collectAsState()
                val mine = state.ledger.balances[state.myId] ?: 0L
                GroupedRow(index, sorted.size, onClick = { onOpen(g) }) {
                    Avatar(g.name, g.groupId, size = 52.dp, shape = MaterialTheme.shapes.medium)
                    TwoLines(
                        title = state.ledger.groupName ?: g.name,
                        subtitle = "${state.ledger.members.size} people · ${state.ledger.expenses.size} expenses",
                    )
                    Column(horizontalAlignment = Alignment.End) {
                        Text(
                            when {
                                mine > 0 -> "you get"
                                mine < 0 -> "you owe"
                                else -> "settled"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        if (mine != 0L) {
                            Text(
                                Money.format(if (mine < 0) -mine else mine),
                                style = MaterialTheme.typography.titleMedium,
                                color = if (mine > 0) MoneyColors.positive() else MoneyColors.negative(),
                            )
                        }
                    }
                }
            }
            item { VersionRow(updater) }
        }
    }

    if (renaming) {
        RenameMeDialog(app, onDismiss = { renaming = false })
    }
    if (importing) {
        ImportDialog(app, onDismiss = { importing = false }, onImported = { result ->
            importing = false
            app.groups.value.firstOrNull { it.groupId == result.groupId }?.let(onOpen)
        })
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
        JoinDialog(app, onDismiss = { joining = false }, onJoined = { groupId ->
            joining = false
            app.groups.value.firstOrNull { it.groupId == groupId }?.let(onOpen)
        })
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
    scope: CoroutineScope? = null,
) {
    var text by remember { mutableStateOf(initial) }
    var error by remember { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = MaterialTheme.shapes.extraLarge,
        title = { Text(title, style = MaterialTheme.typography.headlineSmall) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                supporting?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it; error = null },
                    label = { Text(label) },
                    placeholder = { Text(placeholder) },
                    isError = error != null,
                    supportingText = error?.let { { Text(it) } },
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            Button(onClick = {
                if (onConfirm != null) error = onConfirm(text)
                else if (onConfirmSuspend != null && scope != null) scope.launch { error = onConfirmSuspend(text) }
            }) { Text(confirm) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

