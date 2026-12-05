@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package com.yogeshpaliyal.hisab.ui

import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.OutlinedTextField
import androidx.compose.foundation.layout.FlowRow
import com.yogeshpaliyal.hisab.app.GroupSetup
import com.yogeshpaliyal.hisab.app.DeviceChoice
import com.yogeshpaliyal.hisab.core.memberIds
import com.yogeshpaliyal.hisab.core.LedgerState
import com.yogeshpaliyal.hisab.core.Member
import androidx.compose.foundation.horizontalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.material.icons.filled.Close
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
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
    val newerVersionSeen by app.newerVersionSeen.collectAsState()
    val uriHandler = LocalUriHandler.current
    val groupAppSharing = rememberAppSharing()
    // Tabs are pages: swipe left/right, or tap the pill switcher.
    val pager = rememberPagerState(pageCount = { GroupTab.entries.size })
    val tab = GroupTab.entries[pager.targetPage]
    var editing by remember { mutableStateOf<Expense?>(null) }
    var adding by remember { mutableStateOf(false) }
    var reporting by remember { mutableStateOf(false) }
    var renaming by remember { mutableStateOf(false) }
    var joinSheetOpen by remember(state.info.groupId) { mutableStateOf(true) }
    var menuOpen by remember { mutableStateOf(false) }
    var renamingGroup by remember { mutableStateOf(false) }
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
                    SyncButton(syncing = state.syncingNow, onClick = { controller.syncNow() })
                    Box {
                        IconButton(onClick = { menuOpen = true }) { Icon(Icons.Default.MoreVert, "More") }
                        DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                            DropdownMenuItem(
                                text = { Text("Rename group") },
                                onClick = { menuOpen = false; renamingGroup = true },
                            )
                            DropdownMenuItem(
                                text = { Text("Report") },
                                onClick = { menuOpen = false; reporting = true },
                            )
                            DropdownMenuItem(
                                text = { Text("Your name in this group") },
                                onClick = { menuOpen = false; renaming = true },
                            )
                            if (updater != null) {
                                DropdownMenuItem(
                                    text = { Text("Check for updates") },
                                    onClick = { menuOpen = false; updater.check(false); scope.launch { pager.animateScrollToPage(GroupTab.Expenses.ordinal) } },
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
            if (tab == GroupTab.Expenses && state.canWrite) {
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
                onSelect = { scope.launch { pager.animateScrollToPage(it.ordinal) } },
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp).fillMaxWidth(),
            )
            // Why sync can't work right now, with the fix one tap away (the Sync tab has the details).
            if (tab != GroupTab.Sync || newerVersionSeen != null) {
                SyncIssueStrip(
                    issue = syncIssue(state, radios, nearbyPermission.granted, newerVersionSeen != null),
                    radioActions = radioActions,
                    onAllowNearby = nearbyPermission.request,
                    onTurnOnSync = { controller.startSync() },
                    onUpdate = {
                        if (updater != null) {
                            updater.check(false)
                            scope.launch { pager.animateScrollToPage(GroupTab.Expenses.ordinal) }
                        } else {
                            uriHandler.openUri("https://github.com/yogeshpaliyal/Hisab/releases/latest")
                        }
                    },
                    onRemind = {
                        groupAppSharing.shareText(
                            "Please update Hisab so our phones can sync again. Get the latest version here: https://github.com/yogeshpaliyal/Hisab/releases/latest",
                        )
                    },
                    onDetails = { scope.launch { pager.animateScrollToPage(GroupTab.Sync.ordinal) } },
                )
            }
            if (state.setup == GroupSetup.Choose && !joinSheetOpen) {
                // Closed the sheet without finishing: a way back to it.
                Surface(
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                    shape = MaterialTheme.shapes.large,
                    onClick = { joinSheetOpen = true },
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                ) {
                    Row(Modifier.padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("Finish joining: confirm your name", style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                        Button(onClick = { joinSheetOpen = true }, shape = MaterialTheme.shapes.large) { Text("Continue") }
                    }
                }
            }
            DeviceSetupCard(
                state = state,
                onChange = { scope.launch { app.resetDeviceChoice(state.info.groupId); joinSheetOpen = true } },
            )
            SyncPullBox(syncing = state.syncingNow, onSync = { controller.syncNow() }, modifier = Modifier.fillMaxSize()) {
                HorizontalPager(state = pager, modifier = Modifier.fillMaxSize(), beyondViewportPageCount = 1) { page ->
                    when (GroupTab.entries[page]) {
                        GroupTab.Expenses -> ExpensesTab(state, now, updater, radios, radioActions, onOpen = { editing = it })
                        GroupTab.Balances -> BalancesTab(
                            state,
                            onReport = { reporting = true },
                            onRenameMe = { renaming = true },
                            onRevertPayment = { id -> scope.launch { controller.revertPayment(id)?.let { snackbar.showSnackbar(it) } } },
                            onRestorePayment = { id -> scope.launch { controller.restorePayment(id)?.let { snackbar.showSnackbar(it) } } },
                        ) { from, to, amount ->
                            scope.launch {
                                controller.recordPayment(from, to, amount).fold(
                                    onSuccess = { id ->
                                        val result = snackbar.showSnackbar(
                                            "Payment recorded: ${Money.format(amount)}",
                                            actionLabel = "Undo",
                                            duration = SnackbarDuration.Long,
                                        )
                                        if (result == SnackbarResult.ActionPerformed) controller.revertPayment(id)
                                    },
                                    onFailure = { snackbar.showSnackbar(it.message ?: "Couldn't record the payment") },
                                )
                            }
                        }
                        GroupTab.Sync -> SyncTab(app, state, now, controller, nearbyPermission, radios, radioActions, onShare = shareUpdates)
                    }
                }
            }
        }
    }

    if (state.setup == GroupSetup.Choose && joinSheetOpen) {
        JoinSheet(
            state = state,
            defaultName = app.device.value?.name.orEmpty(),
            onChoose = { choice ->
                scope.launch {
                    val error = app.chooseDevice(state.info.groupId, choice)
                    if (error != null) snackbar.showSnackbar(error) else joinSheetOpen = false
                }
            },
            onDismiss = { joinSheetOpen = false },
        )
    }
    if (renaming) {
        TextInputDialog(
            title = "Your name in this group",
            label = "Name",
            placeholder = app.device.value?.name.orEmpty(),
            confirm = "Save",
            initial = state.ledger.nameOf(state.myId).takeIf { it != "Unknown" } ?: app.device.value?.name.orEmpty(),
            supporting = "Only changes it here. Your usual name for other groups is in Settings.",
            onDismiss = { renaming = false },
            scope = scope,
            onConfirmSuspend = { name -> app.renameMeInGroup(state.info.groupId, name).also { if (it == null) renaming = false } },
        )
    }
    if (renamingGroup) {
        TextInputDialog(
            title = "Rename group",
            label = "Group name",
            placeholder = "Flat 302",
            confirm = "Rename",
            initial = state.ledger.groupName ?: state.info.name,
            supporting = "Changes the name for everyone in the group after their next sync.",
            onDismiss = { renamingGroup = false },
            onConfirmSuspend = { name -> controller.renameGroup(name).also { if (it == null) renamingGroup = false } },
            scope = scope,
        )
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
                    state.isSharedDevice -> "Shared device"
                    mine > 0 -> "You get back"
                    mine < 0 -> "You owe"
                    else -> "You're all settled"
                },
                style = MaterialTheme.typography.titleMedium,
            )
            if (state.isSharedDevice) {
                Text(Money.format(state.ledger.totalSpent), style = MaterialTheme.typography.displayMedium)
            } else if (mine != 0L) {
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
    onRevertPayment: (String) -> Unit,
    onRestorePayment: (String) -> Unit,
    onRecordPayment: (String, String, Long) -> Unit,
) {
    val ledger = state.ledger
    val suggestions = remember(ledger) { SettleUp.suggest(ledger.balances) }
    // A payment to record (pre-filled from a suggestion, or blank), and one to revert/restore.
    var paying by remember { mutableStateOf<com.yogeshpaliyal.hisab.core.Transfer?>(null) }
    var revisiting by remember { mutableStateOf<com.yogeshpaliyal.hisab.core.Settlement?>(null) }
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
        item {
            OutlinedButton(
                onClick = { paying = com.yogeshpaliyal.hisab.core.Transfer(state.myId, "", 0) },
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp).fillMaxWidth().height(52.dp),
                shape = MaterialTheme.shapes.large,
            ) { Text("Record a payment (any amount)") }
        }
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
                    FilledTonalButton(onClick = { paying = t }) { Text("Paid") }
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
                val strike = if (s.isReverted) TextDecoration.LineThrough else TextDecoration.None
                GroupedRow(index, ledger.settlements.size, onClick = { revisiting = s }) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            "${ledger.nameOf(s.from)} paid ${ledger.nameOf(s.to)}",
                            style = MaterialTheme.typography.bodyLarge,
                            textDecoration = strike,
                        )
                        Text(
                            if (s.isReverted) "Reverted by ${ledger.nameOf(s.revertedBy!!)} · tap to restore"
                            else "Recorded by ${ledger.nameOf(s.recordedBy)} · tap to revert",
                            style = MaterialTheme.typography.bodySmall,
                            color = if (s.isReverted) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Text(Money.format(s.amount), style = MaterialTheme.typography.titleSmall, textDecoration = strike)
                }
            }
        }
    }
    paying?.let { t ->
        RecordPaymentDialog(
            state = state,
            initial = t,
            onDismiss = { paying = null },
            onRecord = { from, to, amount -> paying = null; onRecordPayment(from, to, amount) },
        )
    }
    revisiting?.let { p ->
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { revisiting = null },
            shape = MaterialTheme.shapes.extraLarge,
            title = { Text(if (p.isReverted) "Restore this payment?" else "Revert this payment?") },
            text = {
                Text(
                    "${ledger.nameOf(p.from)} paid ${ledger.nameOf(p.to)} ${Money.format(p.amount)}. " +
                        if (p.isReverted) "It will count in balances again."
                        else "Recorded by mistake? It stays in the list, crossed out, and stops counting. Balances go back for everyone.",
                )
            },
            confirmButton = {
                Button(
                    onClick = { revisiting = null; if (p.isReverted) onRestorePayment(p.id) else onRevertPayment(p.id) },
                    colors = if (p.isReverted) androidx.compose.material3.ButtonDefaults.buttonColors()
                    else androidx.compose.material3.ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError,
                    ),
                ) { Text(if (p.isReverted) "Restore" else "Revert") }
            },
            dismissButton = { TextButton(onClick = { revisiting = null }) { Text("Cancel") } },
        )
    }
}

/**
 * Record a payment between two people for any amount: pre-filled from a settle-up suggestion
 * (change the amount for a partial payment), or blank from "Record a payment".
 */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun RecordPaymentDialog(
    state: GroupUiState,
    initial: com.yogeshpaliyal.hisab.core.Transfer,
    onDismiss: () -> Unit,
    onRecord: (from: String, to: String, amount: Long) -> Unit,
) {
    val ledger = state.ledger
    val people = ledger.members.values.sortedBy { it.name.lowercase() }
    fun label(id: String) = if (id == state.myId) "You" else ledger.nameOf(id)
    var from by remember { mutableStateOf(initial.from) }
    // Never the payer; with just one other person, pick them.
    var to by remember {
        mutableStateOf(
            initial.to.takeIf { it.isNotEmpty() && it != initial.from }
                ?: people.filter { it.id != initial.from }.singleOrNull()?.id.orEmpty(),
        )
    }
    var amount by remember {
        mutableStateOf(if (initial.amount > 0) Money.format(initial.amount).removePrefix("₹").replace(",", "") else "")
    }
    var error by remember { mutableStateOf<String?>(null) }
    val suggested = initial.amount.takeIf { it > 0 }

    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss,
        shape = MaterialTheme.shapes.extraLarge,
        title = { Text("Record a payment") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Who paid?", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                androidx.compose.foundation.layout.FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    people.forEach { m ->
                        SelectChip(from == m.id, label(m.id), {
                            from = m.id
                            if (to == m.id) to = people.filter { it.id != m.id }.singleOrNull()?.id.orEmpty()
                            error = null
                        })
                    }
                }
                Text("To whom?", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                androidx.compose.foundation.layout.FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    // The payer isn't offered here: you can't pay yourself.
                    people.filter { it.id != from }.forEach { m -> SelectChip(to == m.id, label(m.id), { to = m.id; error = null }) }
                }
                androidx.compose.material3.OutlinedTextField(
                    value = amount,
                    onValueChange = { amount = it; error = null },
                    label = { Text("Amount") },
                    prefix = { Text("₹ ") },
                    singleLine = true,
                    isError = error != null,
                    supportingText = {
                        Text(error ?: suggested?.let { "Suggested ${Money.format(it)}. Enter less for a part payment." } ?: "Cash, UPI or any payment made outside the app.")
                    },
                    keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
                        keyboardType = androidx.compose.ui.text.input.KeyboardType.Decimal,
                    ),
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            Button(onClick = {
                val paise = Money.parseRupees(amount)
                error = when {
                    from.isEmpty() || to.isEmpty() -> "Pick who paid and to whom"
                    from == to -> "Pick two different people"
                    paise == null || paise <= 0 -> "Enter an amount, like 500 or 250.50"
                    else -> null
                }
                if (error == null) onRecord(from, to, paise!!)
            }) { Text("Record payment") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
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
    var addingGuest by remember { mutableStateOf(false) }
    var approving by remember { mutableStateOf(false) }
    if (approving) ApproveDeviceDialog(state, controller, onDismiss = { approving = false })
    var personMenu by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()

    if (addingGuest) {
        TextInputDialog(
            title = "Add someone without the app",
            label = "Name",
            placeholder = "Ravi",
            confirm = "Add",
            supporting = "Split with them and track what they owe. If they install Hisab later, they can take over this name.",
            onDismiss = { addingGuest = false },
            scope = scope,
            onConfirmSuspend = { name -> controller.addGuest(name).also { if (it == null) addingGuest = false } },
        )
    }
    personMenu?.let { id ->
        PersonMenu(state = state, personId = id, controller = controller, onDismiss = { personMenu = null })
    }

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

        // Members: everyone in the group, who's nearby now, last sync; and people without the app
        val others = roommates(state)
        item { SectionTitle("Members") }
        if (others.isEmpty()) {
            item {
                Text(
                    "Nobody else yet. Invite people with the link below, or add someone who doesn't have the app.",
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
            val guest = state.ledger.members[r.key]?.takeIf { it.isGuest }
            val link = state.ledger.linkFor(r.key)
            val line1 = when {
                guest != null -> "No app · added by ${state.ledger.nameOf(guest.addedBy ?: "")}"
                p?.nearbyNow == true -> "Nearby now · $reach · $last"
                p?.lastSyncedAtMillis != null -> "Not nearby · last $last"
                else -> "Not nearby · $last"
            } + (link?.let { "\nWas added before as \u201C${it.guestName}\u201D" } ?: "") +
                ((state.ledger.devices[r.key]?.size ?: 0).takeIf { it > 1 }?.let { "\n$it devices" } ?: "")
            val isMember = state.ledger.members[r.key] != null
            GroupedRow(index, others.size, onClick = if (isMember) ({ personMenu = r.key }) else null) {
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

        if (state.canWrite) item {
            OutlinedButton(
                onClick = { addingGuest = true },
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp).height(48.dp),
                shape = MaterialTheme.shapes.large,
            ) {
                Icon(Icons.Default.Add, null)
                HSpace(8.dp)
                Text("Add someone without the app")
            }
        }
        if (state.canWrite && !state.isSharedDevice) {
            item {
                FilledTonalButton(
                    onClick = { approving = true },
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).height(48.dp),
                    shape = MaterialTheme.shapes.large,
                ) { Text("Approve a device") }
            }
        }
        // My devices (other phones or tablets that write as me).
        val myDevices = state.ledger.devices[state.myId].orEmpty()
        if (myDevices.size > 1 && !state.isSharedDevice) {
            item {
                TextButton(onClick = { personMenu = state.myId }, modifier = Modifier.padding(horizontal = 16.dp)) {
                    Text("You're on ${myDevices.size} devices: manage")
                }
            }
        }
        // My own link, if I was added as a guest before joining.
        state.ledger.linkFor(state.myId)?.let { mine ->
            item {
                Text(
                    "You were added before as \u201C${mine.guestName}\u201D: those expenses count as yours.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 28.dp),
                )
            }
        }

        // Far away: share over WhatsApp
        item { SectionTitle("Someone away?") }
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
                        Image(rememberQrCodePainter(state.inviteLink), contentDescription = "Invite QR code", Modifier.fillMaxSize())
                    }
                    Spacer(Modifier.height(12.dp))
                    Text(
                        "Anyone with this link can see and add expenses in this group. Share it only with people in it.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(12.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = {
                                appSharing.shareText("Join \"${state.ledger.groupName ?: state.info.name}\" on Hisab to split our expenses: ${state.inviteLink}")
                            },
                            shape = MaterialTheme.shapes.large,
                        ) { Text("Share invite link") }
                        FilledTonalButton(
                            onClick = { clipboard.setText(AnnotatedString(state.inviteLink)); copied = true },
                            shape = MaterialTheme.shapes.large,
                        ) { Text(if (copied) "Copied ✓" else "Copy link") }
                    }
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

/** The most important reason sync can't fully work right now, if any. */
internal enum class IssueKind { UpdateMe, SyncOff, NothingOn, NoWifiOnly, NeedsPermission, PeerOutdated, BluetoothOff, NoWifi }

internal data class SyncIssue(val kind: IssueKind, val title: String, val body: String, val blocking: Boolean)

internal fun syncIssue(state: GroupUiState, radios: Radios, nearbyGranted: Boolean, newerVersionSeen: Boolean): SyncIssue? {
    if (newerVersionSeen) {
        return SyncIssue(IssueKind.UpdateMe, "Update Hisab to keep syncing", "Someone in your groups has a newer Hisab. Until you update, you can't sync with them.", true)
    }
    if (!state.syncOn) return SyncIssue(IssueKind.SyncOff, "Sync is off", "Changes stay on this phone until you turn sync on.", true)
    val wifi = radios.wifiConnected
    val nearbyOk = !state.nearbySupported || (nearbyGranted && !state.nearbyStatus.contains("MISSING_PERMISSION"))
    val radio = when {
        !state.nearbySupported && !wifi -> SyncIssue(IssueKind.NoWifiOnly, "Not on Wi-Fi", "Connect to the same Wi-Fi as the others to sync.", true)
        !state.nearbySupported -> null
        !radios.bluetoothOn && !wifi -> SyncIssue(IssueKind.NothingOn, "Sync is paused", "Bluetooth and Wi-Fi are off, so Hisab can't reach anyone's phone.", true)
        !nearbyOk && !wifi -> SyncIssue(IssueKind.NeedsPermission, "Allow nearby devices", "Hisab needs this to find the others' phones over Bluetooth.", true)
        else -> null
    }
    if (radio != null) return radio
    state.peers.filter { it.outdated }.takeIf { it.isNotEmpty() }?.let { old ->
        val names = old.joinToString(", ") { it.name ?: "A phone" }
        return SyncIssue(IssueKind.PeerOutdated, "$names can't sync", "Their Hisab is older than yours. Ask them to update.", false)
    }
    return when {
        !radios.bluetoothOn -> SyncIssue(IssueKind.BluetoothOff, "Bluetooth is off", "Syncing over Wi-Fi only. Turn on Bluetooth to sync anywhere nearby.", false)
        !nearbyOk -> SyncIssue(IssueKind.NeedsPermission, "Allow nearby devices", "Hisab needs this to find the others' phones over Bluetooth.", true)
        !wifi -> SyncIssue(IssueKind.NoWifi, "Not on Wi-Fi", "Syncing over Bluetooth only, with phones close by.", false)
        else -> null
    }
}

@Composable
private fun SyncIssueStrip(
    issue: SyncIssue?,
    radioActions: RadioActions?,
    onAllowNearby: () -> Unit,
    onTurnOnSync: () -> Unit,
    onUpdate: () -> Unit,
    onRemind: () -> Unit,
    onDetails: () -> Unit,
) {
    // A warning (sync still partly works) can be hidden for this visit; a blocker can't.
    var hidden by remember { mutableStateOf<SyncIssue?>(null) }
    val shown = issue?.takeIf { it != hidden }
    AnimatedVisibility(visible = shown != null) {
        val cur = shown ?: return@AnimatedVisibility
        val blocking = cur.blocking
        Surface(
            color = if (blocking) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.tertiaryContainer,
            contentColor = if (blocking) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onTertiaryContainer,
            shape = MaterialTheme.shapes.large,
            onClick = onDetails,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
        ) {
            Row(Modifier.padding(start = 16.dp, end = 8.dp, top = 10.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(cur.title, style = MaterialTheme.typography.titleSmall)
                    Text(cur.body, style = MaterialTheme.typography.bodySmall)
                }
                val fix: Pair<String, () -> Unit>? = when (cur.kind) {
                    IssueKind.UpdateMe -> "Update" to onUpdate
                    IssueKind.SyncOff -> "Turn on" to onTurnOnSync
                    IssueKind.NothingOn, IssueKind.BluetoothOff -> radioActions?.let { a -> "Turn on" to a.turnOnBluetooth }
                    IssueKind.NoWifiOnly, IssueKind.NoWifi -> radioActions?.let { a -> "Wi-Fi" to a.openWifi }
                    IssueKind.NeedsPermission -> "Allow" to onAllowNearby
                    IssueKind.PeerOutdated -> "Remind" to onRemind
                }
                fix?.let { (label, action) ->
                    Button(onClick = action, shape = MaterialTheme.shapes.large) { Text(label) }
                }
                if (!blocking) {
                    IconButton(onClick = { hidden = cur }) { Icon(Icons.Default.Close, "Hide") }
                }
            }
        }
    }
}


/** Actions on someone without the app (or the member a guest was linked to). */
@Composable
private fun PersonMenu(state: GroupUiState, personId: String, controller: GroupController, onDismiss: () -> Unit) {
    val ledger = state.ledger
    val guest = ledger.members[personId]?.takeIf { it.isGuest }
    val link = ledger.linkFor(personId)
    val scope = rememberCoroutineScope()
    var renaming by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    fun act(action: suspend () -> String?) {
        scope.launch { action()?.let { error = it } ?: onDismiss() }
    }
    if (renaming && guest != null) {
        TextInputDialog(
            title = "Rename",
            label = "Name",
            placeholder = guest.name,
            initial = guest.name,
            confirm = "Save",
            onDismiss = onDismiss,
            scope = scope,
            onConfirmSuspend = { controller.renameGuest(personId, it).also { e -> if (e == null) onDismiss() } },
        )
        return
    }
    val used = guest != null && (
        ledger.expenses.any { personId == it.data.paidBy || personId in it.data.split.memberIds() } ||
            ledger.settlements.any { it.from == personId || it.to == personId }
        )
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = MaterialTheme.shapes.extraLarge,
        title = { Text(guest?.name ?: ledger.nameOf(personId)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    when {
                        guest != null -> "Added by ${ledger.nameOf(guest.addedBy ?: "")}. They don't have Hisab; anyone in the group can add expenses for them. If they install it, they pick their name when joining and someone here approves their code."
                        link != null -> "Was added as \u201C${link.guestName}\u201D before joining, so those expenses count as theirs. If that's wrong, unlink it."
                        else -> "Member of the group."
                    },
                    style = MaterialTheme.typography.bodyMedium,
                )
                val devices = ledger.devices[personId].orEmpty().sorted()
                if (guest == null && devices.isNotEmpty()) {
                    Text("Devices", style = MaterialTheme.typography.titleSmall)
                    devices.forEachIndexed { i, install ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                "Device ${i + 1}" + if (install == controller.thisInstall) " (this one)" else "",
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.weight(1f),
                            )
                            if (install != controller.thisInstall && state.canWrite && devices.size > 0) {
                                TextButton(onClick = { act { controller.removeDevice(install, personId) } }) { Text("Remove") }
                            }
                        }
                    }
                    Text(
                        "Remove a lost phone, or one that changed hands: what it adds from then on is ignored.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (guest != null && state.canWrite) {
                    FilledTonalButton(onClick = { renaming = true }, modifier = Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large) { Text("Rename") }
                    if (!used) {
                        OutlinedButton(onClick = { act { controller.removeGuest(personId) } }, modifier = Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large) { Text("Remove") }
                    }
                }
                if (link != null) {
                    OutlinedButton(onClick = { act { controller.unclaimGuest(link.guestId) } }, modifier = Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large) {
                        Text("Unlink \u201C${link.guestName}\u201D")
                    }
                }
                error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } },
    )
}

/** After joining: who's using this device, then the code to approve while waiting. */
@Composable
private fun DeviceSetupCard(state: GroupUiState, onChange: () -> Unit) {
    if (state.setup != GroupSetup.Waiting) return
    val ledger = state.ledger
    Surface(
        color = MaterialTheme.colorScheme.secondaryContainer,
        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
        shape = MaterialTheme.shapes.large,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            val who = if (state.isSharedDevice) "a shared device" else ledger.nameOf(state.myId)
            Text("Waiting for approval as $who", style = MaterialTheme.typography.titleMedium)
            Text(
                state.myCode?.chunked(3)?.joinToString(" ") ?: "······",
                style = MaterialTheme.typography.displaySmall,
                fontWeight = FontWeight.Bold,
            )
            Text(
                "Ask anyone in the group to open Sync, tap Approve a device and type this code. It reaches this device the next time you sync, even through someone else. Meanwhile you can see everything.",
                style = MaterialTheme.typography.bodySmall,
            )
            TextButton(onClick = onChange) { Text("Picked the wrong one? Change") }
        }
    }
}

/**
 * Right after joining: confirm (or change) your name for this group, or, from the small link,
 * say you're someone already in the group, someone added without the app, or a shared device.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun JoinSheet(state: GroupUiState, defaultName: String, onChoose: (DeviceChoice) -> Unit, onDismiss: () -> Unit) {
    val ledger = state.ledger
    var someoneElse by remember { mutableStateOf(false) }
    var name by remember { mutableStateOf(defaultName) }
    val groupName = ledger.groupName ?: state.info.name
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        shape = RoundedCornerShape(topStart = 36.dp, topEnd = 36.dp),
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Column(
            Modifier.padding(horizontal = 24.dp).padding(bottom = 32.dp).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            if (!someoneElse) {
                Text("Join $groupName", style = MaterialTheme.typography.headlineSmall)
                Text(
                    "This is how everyone in the group will see you. You can use a different name here than in your other groups.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Your name in this group") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Button(
                    onClick = { onChoose(DeviceChoice.New(name)) },
                    enabled = name.isNotBlank(),
                    modifier = Modifier.fillMaxWidth().height(52.dp),
                    shape = MaterialTheme.shapes.large,
                ) { Text("Join as ${name.trim().ifEmpty { "…" }}") }
                TextButton(onClick = { someoneElse = true }, modifier = Modifier.align(Alignment.CenterHorizontally)) {
                    Text("Join as someone else", style = MaterialTheme.typography.bodySmall)
                }
            } else {
                Text("Who are you in $groupName?", style = MaterialTheme.typography.headlineSmall)
                Text(
                    "Already in this group on another phone, or added by someone before you had the app? Pick yourself, and anyone in the group approves it with a code.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                val people = ledger.members.values.sortedBy { it.name.lowercase() }
                if (ledger.groupId == null || people.isEmpty()) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                        Text(
                            "Getting the group's people. Stay near someone from the group (same Wi-Fi or Bluetooth), or open a file they sent.",
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                } else {
                    Column {
                        people.forEachIndexed { index, m ->
                            GroupedRow(index, people.size, onClick = { onChoose(DeviceChoice.Existing(m.id)) }) {
                                Avatar(m.name, m.id)
                                TwoLines(
                                    m.name,
                                    if (m.isGuest) "Added without the app by ${ledger.nameOf(m.addedBy ?: "")}"
                                    else "Already in the group: this would be another of their devices",
                                )
                            }
                        }
                    }
                }
                GroupedRow(0, 1, onClick = { onChoose(DeviceChoice.Shared) }) {
                    Avatar("Shared", "shared")
                    TwoLines("Shared device", "A household tablet or phone, not a person. Never in splits.")
                }
                TextButton(onClick = { someoneElse = false }, modifier = Modifier.align(Alignment.CenterHorizontally)) {
                    Text("Back: join as a new person", style = MaterialTheme.typography.bodySmall)
                }
            }
        }
    }
}

/** A member types the code shown on a new device and says whose device it is. */
@Composable
private fun ApproveDeviceDialog(state: GroupUiState, controller: GroupController, onDismiss: () -> Unit) {
    val scope = rememberCoroutineScope()
    var code by remember { mutableStateOf("") }
    var asId by remember { mutableStateOf<String?>(null) }
    var shared by remember { mutableStateOf(false) }
    var sharedName by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    val people = state.ledger.members.values.sortedBy { it.name.lowercase() }
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = MaterialTheme.shapes.extraLarge,
        title = { Text("Approve a device") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    "Only approve a device you recognise: it can add and edit for that person.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedTextField(
                    value = code,
                    onValueChange = { v -> code = v.filter { it.isDigit() }.take(6) },
                    label = { Text("6-digit code on the new device") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    modifier = Modifier.fillMaxWidth(),
                )
                Text("This device belongs to", style = MaterialTheme.typography.titleSmall)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    people.forEach { m ->
                        SelectChip(
                            selected = !shared && asId == m.id,
                            label = if (m.id == state.myId) "Me (${m.name})" else m.name,
                            onClick = { asId = m.id; shared = false },
                        )
                    }
                    SelectChip(selected = shared, label = "Shared device", onClick = { shared = true; asId = null })
                }
                if (shared) {
                    OutlinedTextField(
                        value = sharedName,
                        onValueChange = { sharedName = it },
                        label = { Text("Name it, like Kitchen tablet") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    scope.launch {
                        error = controller.approveDevice(code, if (shared) null else asId, if (shared) sharedName else null)
                        if (error == null) onDismiss()
                    }
                },
                enabled = code.length == 6 && (asId != null || (shared && sharedName.isNotBlank())),
                shape = MaterialTheme.shapes.large,
            ) { Text("Approve") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
