package com.yogeshpaliyal.hisab.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.yogeshpaliyal.hisab.app.GroupController
import com.yogeshpaliyal.hisab.app.GroupUiState
import com.yogeshpaliyal.hisab.app.HisabApp
import com.yogeshpaliyal.hisab.app.ImportResult
import com.yogeshpaliyal.hisab.app.PeerStatus
import com.yogeshpaliyal.hisab.core.Expense
import com.yogeshpaliyal.hisab.core.Money
import com.yogeshpaliyal.hisab.core.SettleUp
import com.yogeshpaliyal.hisab.platform.Radios
import io.github.alexzhirkevich.qrose.rememberQrCodePainter
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private enum class GroupTab(val label: String) { Expenses("Expenses"), Balances("Balances"), Sync("Sync") }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GroupScreen(app: HisabApp, controller: GroupController, updater: AppUpdater?, onSettings: () -> Unit, onBack: () -> Unit) {
    val state by controller.state.collectAsState()
    val radios by app.radios.collectAsState()
    val radioActions = rememberRadioActions()
    var tab by remember { mutableStateOf(GroupTab.Expenses) }
    var editing by remember { mutableStateOf<Expense?>(null) }
    var adding by remember { mutableStateOf(false) }
    var reporting by remember { mutableStateOf(false) }
    var renaming by remember { mutableStateOf(false) }
    var menuOpen by remember { mutableStateOf(false) }
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val sharing = rememberFileSharing(onPicked = {})

    // A clock for "synced 2 min ago" labels.
    var now by remember { mutableLongStateOf(app.now()) }
    LaunchedEffect(Unit) { while (true) { now = app.now(); delay(15_000) } }

    // Sync this group while it's open; afterwards it keeps going in the background where allowed.
    DisposableEffect(controller) {
        app.openedGroupScreen(controller.info)
        onDispose { app.leftGroupScreen(controller) }
    }
    PlatformBackHandler(onBack = onBack)
    // Changes from roommates that arrive while you're looking at the group.
    LaunchedEffect(controller) {
        controller.liveChanges.collect { lines ->
            snackbar.showSnackbar(if (lines.size == 1) lines.single() else "${lines.first()} (+${lines.size - 1} more)")
        }
    }
    val nearbyPermission = rememberNearbyPermission(onGranted = { controller.restartNearby() })

    val shareUpdates: () -> Unit = {
        scope.launch { sharing.share(controller.exportFileName(), controller.exportBundle()) }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(state.ledger.groupName ?: state.info.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
                },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") }
                },
                actions = {
                    IconButton(onClick = shareUpdates) { Icon(Icons.Default.Share, "Send updates") }
                    IconButton(onClick = { controller.syncNow() }) { Icon(Icons.Default.Refresh, "Sync now") }
                    Box {
                        IconButton(onClick = { menuOpen = true }) { Icon(Icons.Default.MoreVert, "More") }
                        DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                            DropdownMenuItem(
                                text = { Text("Report") },
                                onClick = { menuOpen = false; reporting = true },
                            )
                            DropdownMenuItem(
                                text = { Text("Your name") },
                                onClick = { menuOpen = false; renaming = true },
                            )
                            if (updater != null) {
                                DropdownMenuItem(
                                    text = { Text("Check for updates") },
                                    onClick = { menuOpen = false; updater.check(false); tab = GroupTab.Expenses },
                                )
                            }
                            DropdownMenuItem(
                                text = { Text("Settings") },
                                onClick = { menuOpen = false; onSettings() },
                            )
                            DropdownMenuItem(
                                text = { Text("All groups") },
                                onClick = { menuOpen = false; onBack() },
                            )
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface),
            )
        },
        floatingActionButton = {
            if (tab == GroupTab.Expenses) {
                ExtendedFloatingActionButton(
                    onClick = { adding = true },
                    icon = { Icon(Icons.Default.Add, null) },
                    text = { Text("Add expense") },
                    shape = MaterialTheme.shapes.large,
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                )
            }
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(top = padding.calculateTopPadding())) {
            PillSwitcher(
                options = GroupTab.entries,
                selected = tab,
                label = { it.label },
                onSelect = { tab = it },
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp).fillMaxWidth(),
            )
            AnimatedContent(
                targetState = tab,
                transitionSpec = {
                    (fadeIn(Motion.snappy()) + slideInVertically(Motion.bouncy()) { it / 12 }) togetherWith fadeOut(Motion.snappy())
                },
                label = "tab",
            ) { t ->
                when (t) {
                    GroupTab.Expenses -> ExpensesTab(state, now, updater, radios, radioActions, onOpen = { editing = it })
                    GroupTab.Balances -> BalancesTab(state, onReport = { reporting = true }, onRenameMe = { renaming = true }) { from, to, amount ->
                        scope.launch {
                            val error = controller.recordPayment(from, to, amount)
                            snackbar.showSnackbar(error ?: "Payment recorded")
                        }
                    }
                    GroupTab.Sync -> SyncTab(app, state, now, controller, nearbyPermission, radios, radioActions, onShare = shareUpdates)
                }
            }
        }
    }

    if (renaming) {
        RenameMeDialog(app, onDismiss = { renaming = false })
    }
    if (reporting) {
        ReportSheet(state, nowMillis = app.now(), onDismiss = { reporting = false })
    }
    if (adding || editing != null) {
        ExpenseEditor(
            ledger = state.ledger,
            myId = state.myId,
            existing = editing,
            now = app.now(),
            onDismiss = { adding = false; editing = null },
            onSave = { data ->
                val target = editing
                if (target == null) controller.addExpense(data) else controller.editExpense(target.id, data)
            },
            onDelete = editing?.let { e -> suspend { controller.deleteExpense(e.id) } },
            onRestore = editing?.let { e -> suspend { controller.restoreExpense(e.id) } },
        )
    }
}

/** Big card at the top: where I stand in this group. */
@Composable
private fun BalanceHero(state: GroupUiState) {
    val mine = state.ledger.balances[state.myId] ?: 0L
    val (container, content) = when {
        mine > 0 -> MaterialTheme.colorScheme.primaryContainer to MaterialTheme.colorScheme.onPrimaryContainer
        mine < 0 -> MaterialTheme.colorScheme.errorContainer to MaterialTheme.colorScheme.onErrorContainer
        else -> MaterialTheme.colorScheme.secondaryContainer to MaterialTheme.colorScheme.onSecondaryContainer
    }
    Surface(
        color = container,
        contentColor = content,
        shape = MaterialTheme.shapes.extraLarge,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp).animateContentSize(Motion.bouncy()),
    ) {
        Column(Modifier.padding(24.dp)) {
            Text(
                when {
                    mine > 0 -> "You get back"
                    mine < 0 -> "You owe"
                    else -> "You're all settled"
                },
                style = MaterialTheme.typography.titleMedium,
            )
            if (mine != 0L) {
                Text(Money.format(if (mine < 0) -mine else mine), style = MaterialTheme.typography.displayMedium)
            } else {
                Text("🎉", style = MaterialTheme.typography.displaySmall)
            }
            Spacer(Modifier.height(8.dp))
            Text(
                "Group spent ${Money.format(state.ledger.totalSpent)} · ${state.ledger.members.size} people",
                style = MaterialTheme.typography.bodyMedium,
            )
        }
    }
}

@Composable
private fun ExpensesTab(
    state: GroupUiState,
    now: Long,
    updater: AppUpdater?,
    radios: Radios,
    radioActions: RadioActions?,
    onOpen: (Expense) -> Unit,
) {
    val ledger = state.ledger
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 120.dp)) {
        item { UpdateBanner(updater) }
        if (state.syncOn && !radios.bluetoothOn && !radios.wifiConnected) {
            item { RadiosOffBanner(radioActions) }
        }
        item { BalanceHero(state) }
        ledger.problems.forEach { problem ->
            item {
                Text(problem, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(horizontal = 28.dp, vertical = 4.dp))
            }
        }
        if (ledger.expenses.isEmpty()) {
            item {
                EmptyState(
                    emoji = "🧾",
                    title = "No expenses yet",
                    body = "Tap Add expense for the first bill. Rent, groceries, Wi-Fi, chai…",
                )
            }
        } else {
            item { SectionTitle("Expenses") }
        }
        itemsIndexed(ledger.expenses, key = { _, e -> e.id }) { index, e ->
            val who = if (e.data.paidBy == state.myId) "You" else ledger.nameOf(e.data.paidBy)
            fun name(id: String) = if (id == state.myId) "you" else ledger.nameOf(id)
            val subtitle = when {
                e.isDeleted -> "Deleted by ${name(e.deletedBy!!)} ${e.deletedAt?.let { timeAgo(it.wallMillis, now) }.orEmpty()} · tap to restore"
                e.isEdited -> "$who paid · edited by ${name(e.lastEditedBy)} ${timeAgo(e.lastEditedAt.wallMillis, now)}"
                else -> "$who paid · ${timeAgo(e.data.spentAtMillis, now)}"
            }
            val strike = if (e.isDeleted) TextDecoration.LineThrough else TextDecoration.None
            val muted = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.75f)
            GroupedRow(index, ledger.expenses.size, modifier = Modifier.animateItem(), onClick = { onOpen(e) }) {
                Avatar(e.data.description, e.id, shape = MaterialTheme.shapes.small)
                Column(Modifier.weight(1f)) {
                    Text(
                        e.data.description,
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = FontWeight.Medium,
                        textDecoration = strike,
                        color = if (e.isDeleted) muted else MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (e.isDeleted) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Text(
                    Money.format(e.data.amount),
                    style = MaterialTheme.typography.titleMedium,
                    textDecoration = strike,
                    color = if (e.isDeleted) muted else MaterialTheme.colorScheme.onSurface,
                )
            }
        }
    }
}

@Composable
private fun BalancesTab(
    state: GroupUiState,
    onReport: () -> Unit,
    onRenameMe: () -> Unit,
    onRecordPayment: (String, String, Long) -> Unit,
) {
    val ledger = state.ledger
    val suggestions = remember(ledger) { SettleUp.suggest(ledger.balances) }
    var confirmPaid by remember { mutableStateOf<com.yogeshpaliyal.hisab.core.Transfer?>(null) }
    val members = ledger.members.values.sortedBy { it.name.lowercase() }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 48.dp)) {
        item {
            FilledTonalButton(
                onClick = onReport,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp).fillMaxWidth().height(56.dp),
                shape = MaterialTheme.shapes.large,
            ) {
                Icon(Icons.Default.DateRange, null)
                HSpace(8.dp)
                Text("Report: who spent how much")
            }
        }
        item { SectionTitle("Settle up") }
        if (suggestions.isEmpty()) {
            item { EmptyState("🤝", "Everyone is settled", "Nobody owes anybody. Nice.") }
        }
        itemsIndexed(suggestions, key = { _, t -> "${t.from}-${t.to}" }) { _, t ->
            Surface(
                color = MaterialTheme.colorScheme.tertiaryContainer,
                contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
                shape = MaterialTheme.shapes.large,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
            ) {
                Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Avatar(ledger.nameOf(t.from), t.from, size = 40.dp)
                    Text("  →  ", style = MaterialTheme.typography.titleMedium)
                    Avatar(ledger.nameOf(t.to), t.to, size = 40.dp)
                    Column(Modifier.weight(1f).padding(start = 12.dp)) {
                        Text(
                            "${ledger.nameOf(t.from)} pays ${ledger.nameOf(t.to)}",
                            style = MaterialTheme.typography.bodyMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(Money.format(t.amount), style = MaterialTheme.typography.titleLarge)
                    }
                    FilledTonalButton(onClick = { confirmPaid = t }) { Text("Paid") }
                }
            }
        }
        item { SectionTitle("Everyone") }
        itemsIndexed(members, key = { _, m -> m.id }) { index, m ->
            val bal = ledger.balances[m.id] ?: 0
            val isMe = m.id == state.myId
            GroupedRow(index, members.size, onClick = if (isMe) onRenameMe else null) {
                Avatar(m.name, m.id)
                TwoLines(if (isMe) "${m.name} (you)" else m.name, if (isMe) "Tap to change your name" else null)
                Text(
                    when {
                        bal > 0 -> "gets ${Money.format(bal)}"
                        bal < 0 -> "owes ${Money.format(-bal)}"
                        else -> "settled"
                    },
                    color = when {
                        bal > 0 -> MoneyColors.positive()
                        bal < 0 -> MoneyColors.negative()
                        else -> MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                )
            }
        }
        if (ledger.settlements.isNotEmpty()) {
            item { SectionTitle("Payments") }
            itemsIndexed(ledger.settlements, key = { _, s -> s.id }) { index, s ->
                GroupedRow(index, ledger.settlements.size) {
                    TwoLines("${ledger.nameOf(s.from)} paid ${ledger.nameOf(s.to)}", null)
                    Text(Money.format(s.amount), style = MaterialTheme.typography.titleSmall)
                }
            }
        }
    }
    confirmPaid?.let { t ->
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { confirmPaid = null },
            shape = MaterialTheme.shapes.extraLarge,
            title = { Text("Record this payment?") },
            text = {
                Text(
                    "${ledger.nameOf(t.from)} paid ${ledger.nameOf(t.to)} ${Money.format(t.amount)} outside the app " +
                        "(cash or UPI). Balances update for everyone in the group.",
                )
            },
            confirmButton = {
                Button(onClick = { confirmPaid = null; onRecordPayment(t.from, t.to, t.amount) }) { Text("Record payment") }
            },
            dismissButton = { TextButton(onClick = { confirmPaid = null }) { Text("Cancel") } },
        )
    }
}

private fun toneOf(text: String, on: Boolean): StatusTone = when {
    !on || text == "Off" || text.startsWith("Not available") -> StatusTone.Off
    text.contains("fail", ignoreCase = true) || text.contains("Needs", ignoreCase = true) ||
        text.contains("couldn't", ignoreCase = true) || text.contains("MISSING") -> StatusTone.Problem
    else -> StatusTone.Working
}

@Composable
private fun SyncTab(
    app: HisabApp,
    state: GroupUiState,
    now: Long,
    controller: GroupController,
    nearbyPermission: NearbyPermissionState,
    radios: Radios,
    radioActions: RadioActions?,
    onShare: () -> Unit,
) {
    val clipboard = LocalClipboardManager.current
    val appSharing = rememberAppSharing()
    var copied by remember { mutableStateOf(false) }
    var importing by remember { mutableStateOf(false) }
    var importOutcome by remember { mutableStateOf<Result<ImportResult>?>(null) }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 48.dp)) {
        // Live sync status
        item {
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                shape = MaterialTheme.shapes.extraLarge,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
            ) {
                Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("Sync nearby", style = MaterialTheme.typography.titleLarge)
                            Text(
                                "Phones in this group sync while the group is open: on the same Wi-Fi, or over Bluetooth.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Switch(checked = state.syncOn, onCheckedChange = { if (it) controller.startSync() else controller.stopSync() })
                    }
                    if (app.supportsBackgroundSync) {
                        val background by app.backgroundSync.collectAsState()
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text("Keep syncing in the background", style = MaterialTheme.typography.titleSmall)
                                Text(
                                    if (background) "Syncs this group even when Hisab is closed, with a silent notification."
                                    else "Syncs only while Hisab is open.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Switch(checked = background, onCheckedChange = { app.setBackgroundSync(it) })
                        }
                    }
                    if (state.syncOn && !radios.wifiConnected) {
                        StatusLine(
                            "Wi-Fi",
                            if (!radios.wifiEnabled) "Wi-Fi is off. Turn it on to sync with phones at home."
                            else "Not connected to a Wi-Fi network.",
                            StatusTone.Problem,
                        )
                        radioActions?.let { FilledTonalButton(onClick = it.openWifi, shape = MaterialTheme.shapes.large) { Text("Wi-Fi settings") } }
                    } else {
                        StatusLine("Wi-Fi", state.wifiStatus, toneOf(state.wifiStatus, state.syncOn))
                    }
                    if (state.syncOn && !radios.bluetoothOn) {
                        StatusLine("Nearby (Bluetooth)", "Bluetooth is off. Turn it on to sync with phones nearby.", StatusTone.Problem)
                        radioActions?.let { FilledTonalButton(onClick = it.turnOnBluetooth, shape = MaterialTheme.shapes.large) { Text("Turn on Bluetooth") } }
                    } else {
                        StatusLine("Nearby (Bluetooth)", state.nearbyStatus, toneOf(state.nearbyStatus, state.syncOn))
                    }
                    if (!nearbyPermission.granted || state.nearbyStatus.contains("MISSING_PERMISSION")) {
                        FilledTonalButton(onClick = nearbyPermission.request, shape = MaterialTheme.shapes.large) {
                            Text("Allow nearby devices and location")
                        }
                    }
                    Button(
                        onClick = { controller.syncNow() },
                        modifier = Modifier.fillMaxWidth().height(56.dp),
                        shape = RoundedCornerShape(50),
                    ) { Text("Sync now", style = MaterialTheme.typography.titleMedium) }
                }
            }
        }

        // Roommates: everyone in the group, who's nearby now, last sync
        val others = roommates(state)
        item { SectionTitle("Roommates") }
        if (others.isEmpty()) {
            item {
                Text(
                    "Nobody else yet. Invite a roommate with the code below.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 28.dp),
                )
            }
        }
        itemsIndexed(others, key = { _, r -> r.key }) { index, r ->
            val p = r.peer
            val reach = p?.viaNow?.joinToString(" + ") { it.label }
            val last = p?.lastSyncedAtMillis?.let { "synced ${timeAgo(it, now)}" } ?: "not synced yet"
            val line1 = if (p?.nearbyNow == true) "Nearby now · $reach · $last"
            else if (p?.lastSyncedAtMillis != null) "Not nearby · last $last" else "Not nearby · $last"
            GroupedRow(index, others.size) {
                Box {
                    Avatar(r.name, r.key)
                    if (p?.nearbyNow == true) {
                        Box(
                            Modifier.align(Alignment.BottomEnd).size(14.dp)
                                .background(MaterialTheme.colorScheme.surfaceContainerLow, RoundedCornerShape(7.dp))
                                .padding(2.dp)
                                .background(MoneyColors.positive(), RoundedCornerShape(5.dp)),
                        )
                    }
                }
                TwoLines(r.name, if (p != null && p.lastResult.isNotEmpty() && p.lastResult != "Found") "$line1\n${p.lastResult}" else line1)
            }
        }

        // Far away: share over WhatsApp
        item { SectionTitle("Roommate away?") }
        item {
            Surface(
                color = MaterialTheme.colorScheme.secondaryContainer,
                contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                shape = MaterialTheme.shapes.extraLarge,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            ) {
                Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        "Send your updates as a small encrypted file on WhatsApp or any app. Tapping it on their phone opens Hisab and merges it in. Only people in this group can open it, and importing it twice does no harm.",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = onShare, modifier = Modifier.weight(1f).height(52.dp), shape = MaterialTheme.shapes.large) {
                            Icon(Icons.Default.Share, null)
                            HSpace(8.dp)
                            Text("Send")
                        }
                        OutlinedButton(
                            onClick = { importing = true },
                            modifier = Modifier.weight(1f).height(52.dp),
                            shape = MaterialTheme.shapes.large,
                        ) { Text("Import") }
                    }
                }
            }
        }

        // Invite
        item { SectionTitle("Invite a roommate") }
        item {
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                shape = MaterialTheme.shapes.extraLarge,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            ) {
                Column(Modifier.padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(Modifier.size(200.dp).background(Color.White, MaterialTheme.shapes.large).padding(14.dp)) {
                        Image(rememberQrCodePainter(state.inviteCode), contentDescription = "Invite QR code", Modifier.fillMaxSize())
                    }
                    Spacer(Modifier.height(12.dp))
                    Text(
                        "Anyone with this code can see and add expenses in this group. Share it only with roommates.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(12.dp))
                    FilledTonalButton(
                        onClick = { clipboard.setText(AnnotatedString(state.inviteCode)); copied = true },
                        shape = MaterialTheme.shapes.large,
                    ) { Text(if (copied) "Copied ✓" else "Copy invite code") }
                    Spacer(Modifier.height(16.dp))
                    Text(
                        "Roommate doesn't have Hisab yet? Send them the app first.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        appSharing.shareApk?.let { shareApk ->
                            OutlinedButton(onClick = shareApk, shape = MaterialTheme.shapes.large) { Text("Send the app") }
                        }
                        OutlinedButton(onClick = appSharing.shareLink, shape = MaterialTheme.shapes.large) { Text("Send link") }
                    }
                }
            }
        }
    }

    if (importing) {
        ImportDialog(app, onDismiss = { importing = false }, onImported = { importing = false; importOutcome = Result.success(it) })
    }
    importOutcome?.let { r ->
        ImportOutcomeDialog(r, onDismiss = { importOutcome = null }, onOpen = { importOutcome = null })
    }
}

/** A roommate row on the Sync tab: a group member, a phone we found, or both. */
private data class Roommate(val key: String, val name: String, val peer: PeerStatus?)

/**
 * Everyone in the group except me, matched with the phones seen nearby (a phone's short id
 * is the start of its owner's member id, so names show before the first sync). Phones not
 * yet in the member list show as "New phone". Nearby ones first.
 */
private fun roommates(state: GroupUiState): List<Roommate> {
    val peers = state.peers.associateBy { it.shortId }
    val members = state.ledger.members.values.filter { it.id != state.myId }
    val known = members.map { m ->
        val peer = peers[m.id.take(8)]
        Roommate(m.id, m.name, peer)
    }
    val memberShortIds = members.map { it.id.take(8) }.toSet()
    val strangers = state.peers.filter { it.shortId !in memberShortIds }
        .map { Roommate(it.shortId, it.name ?: "New phone (syncing…)", it) }
    return (known + strangers).sortedWith(
        compareByDescending<Roommate> { it.peer?.nearbyNow == true }.thenBy { it.name.lowercase() },
    )
}

/** Both radios off: nothing can sync until one is back. Sync restarts by itself when it is. */
@Composable
private fun RadiosOffBanner(actions: RadioActions?) {
    Surface(
        color = MaterialTheme.colorScheme.errorContainer,
        contentColor = MaterialTheme.colorScheme.onErrorContainer,
        shape = MaterialTheme.shapes.extraLarge,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
    ) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Sync is paused", style = MaterialTheme.typography.titleMedium)
            Text(
                "Bluetooth and Wi-Fi are off, so Hisab can't reach your roommates' phones. Turn either on and sync starts again by itself.",
                style = MaterialTheme.typography.bodyMedium,
            )
            if (actions != null) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = actions.turnOnBluetooth, shape = MaterialTheme.shapes.large) { Text("Turn on Bluetooth") }
                    OutlinedButton(onClick = actions.openWifi, shape = MaterialTheme.shapes.large) { Text("Wi-Fi") }
                }
            }
        }
    }
}
