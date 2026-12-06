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
import androidx.compose.foundation.layout.navigationBarsPadding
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
import androidx.compose.material.icons.filled.Settings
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
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.key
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
fun HisabRoot(app: HisabApp) {
    val wallpaper by app.wallpaperColors.collectAsState()
    HisabTheme(wallpaperColors = wallpaper) { HisabScreens(app) }
}

@Composable
private fun HisabScreens(app: HisabApp) {
    rememberNotificationAccess() // asks for the notification permission once, if needed
    val updater = rememberAppUpdater()
    LaunchedEffect(updater) { updater?.check(true) }
    val device by app.device.collectAsState()
    // Reopen the last group on launch; the back arrow still leads to the list of groups.
    var openGroupId by remember { mutableStateOf(app.lastOpenedGroupId) }
    var settingsOpen by remember { mutableStateOf(false) }
    // First launch shows how Hisab works before asking for a name; Settings can show it again.
    var introSeen by remember { mutableStateOf(false) }
    var introAgain by remember { mutableStateOf(false) }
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
        device == null && !introSeen -> "intro"
        introAgain -> "intro-again"
        device == null -> "name"
        settingsOpen -> "settings"
        open != null -> "group:${open.groupId}"
        else -> "list"
    }
    AnimatedContent(
        targetState = screen,
        transitionSpec = { (fadeIn(Motion.snappy()) + scaleIn(Motion.bouncy(), initialScale = 0.94f)) togetherWith fadeOut(Motion.snappy()) },
        label = "screen",
    ) { target ->
        when {
            target == "intro" -> IntroScreen("Get started") { introSeen = true }
            target == "intro-again" -> IntroScreen("Done") { introAgain = false }
            target == "name" -> NameScreen(app.defaultName) { app.setMyName(it) }
            target == "settings" -> SettingsScreen(app, updater, onBack = { settingsOpen = false }, onHowItWorks = { introAgain = true })
            target.startsWith("group:") -> {
                val g = groups.firstOrNull { "group:${it.groupId}" == target }
                if (g != null) GroupScreen(app, app.controller(g), updater, onSettings = { settingsOpen = true }, onBack = { openGroupId = null })
            }
            else -> GroupListScreen(app, groups, updater, onSettings = { settingsOpen = true }, onOpen = { openGroupId = it.groupId })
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
private fun GroupListScreen(
    app: HisabApp,
    groups: List<GroupInfo>,
    updater: AppUpdater?,
    onSettings: () -> Unit,
    onOpen: (GroupInfo) -> Unit,
) {
    var creating by remember { mutableStateOf(false) }
    var joining by remember { mutableStateOf(false) }
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    val me by app.device.collectAsState()

    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            LargeTopAppBar(
                title = { Text(me?.name?.let { "Hi, $it" } ?: "Hisab") },
                actions = {
                    // The group that's syncing (the last one opened): spins while a sync runs.
                    val syncingGroup by app.syncingGroup.collectAsState()
                    syncingGroup?.let { g ->
                        val controller = app.controller(g)
                        val gs by controller.state.collectAsState()
                        SyncButton(syncing = gs.syncingNow, onClick = { controller.syncNow() })
                    }
                    IconButton(onClick = onSettings) { Icon(Icons.Default.Settings, "Settings") }
                },
                scrollBehavior = scrollBehavior,
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface),
            )
        },
        bottomBar = {
            // Join and New group, always in thumb reach.
            Surface(color = MaterialTheme.colorScheme.surfaceContainer) {
                Row(
                    Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 16.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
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
                    Button(
                        onClick = { creating = true },
                        modifier = Modifier.weight(1f).height(56.dp),
                        shape = MaterialTheme.shapes.large,
                    ) {
                        Icon(Icons.Default.Add, null)
                        HSpace(8.dp)
                        Text("New group")
                    }
                }
            }
        },
    ) { padding ->
        // Pull down to sync the group that's syncing (the last one opened).
        val syncingGroup by app.syncingGroup.collectAsState()
        val syncingNow = syncingGroup?.let { g -> app.controller(g).state.collectAsState().value.syncingNow } ?: false
        SyncPullBox(
            syncing = syncingNow,
            onSync = { syncingGroup?.let { app.controller(it).syncNow() } ?: app.resumeSync() },
            modifier = Modifier.fillMaxSize().padding(top = padding.calculateTopPadding()),
        ) {
            LazyColumn(
                Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = padding.calculateBottomPadding() + 16.dp),
            ) {
                item { UpdateBanner(updater) }
                if (groups.isNotEmpty()) item { MoneySummary(app, groups) }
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
                            subtitle = "${state.ledger.members.size} people · ${state.ledger.expenses.count { !it.isDeleted }} expenses",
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


/** Where I stand across all my groups: what I get back, what I owe, and the net. */
@Composable
private fun MoneySummary(app: HisabApp, groups: List<GroupInfo>) {
    val mine = groups.map { g ->
        key(g.groupId) {
            val state by app.controller(g).state.collectAsState()
            state.ledger.balances[state.myId] ?: 0L
        }
    }
    val getBack = mine.filter { it > 0 }.sum()
    val owe = -mine.filter { it < 0 }.sum()
    val net = getBack - owe
    val (container, content) = when {
        net > 0 -> MaterialTheme.colorScheme.primaryContainer to MaterialTheme.colorScheme.onPrimaryContainer
        net < 0 -> MaterialTheme.colorScheme.errorContainer to MaterialTheme.colorScheme.onErrorContainer
        else -> MaterialTheme.colorScheme.secondaryContainer to MaterialTheme.colorScheme.onSecondaryContainer
    }
    Surface(
        color = container,
        contentColor = content,
        shape = MaterialTheme.shapes.extraLarge,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
    ) {
        Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                when {
                    net > 0 -> "Overall, you get back"
                    net < 0 -> "Overall, you owe"
                    else -> "You're all settled"
                },
                style = MaterialTheme.typography.titleMedium,
            )
            if (net != 0L) Text(Money.format(if (net < 0) -net else net), style = MaterialTheme.typography.displayMedium)
            if (groups.size > 1 || (getBack > 0 && owe > 0)) {
                Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                    Column {
                        Text("You get", style = MaterialTheme.typography.labelMedium)
                        Text(Money.format(getBack), style = MaterialTheme.typography.titleMedium)
                    }
                    Column {
                        Text("You owe", style = MaterialTheme.typography.labelMedium)
                        Text(Money.format(owe), style = MaterialTheme.typography.titleMedium)
                    }
                    Column {
                        Text("Groups", style = MaterialTheme.typography.labelMedium)
                        Text("${groups.size}", style = MaterialTheme.typography.titleMedium)
                    }
                }
            }
        }
    }
}
