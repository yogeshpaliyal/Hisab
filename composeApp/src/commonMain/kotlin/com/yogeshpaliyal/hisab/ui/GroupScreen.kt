package com.yogeshpaliyal.hisab.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.yogeshpaliyal.hisab.app.GroupController
import com.yogeshpaliyal.hisab.app.GroupUiState
import com.yogeshpaliyal.hisab.app.HisabApp
import com.yogeshpaliyal.hisab.core.Expense
import com.yogeshpaliyal.hisab.core.Money
import com.yogeshpaliyal.hisab.core.SettleUp
import io.github.alexzhirkevich.qrose.rememberQrCodePainter
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private enum class GroupTab(val label: String) { Expenses("Expenses"), Balances("Balances"), Sync("Sync") }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GroupScreen(app: HisabApp, controller: GroupController, onBack: () -> Unit) {
    val state by controller.state.collectAsState()
    var tab by remember { mutableStateOf(GroupTab.Expenses) }
    var editing by remember { mutableStateOf<Expense?>(null) }
    var adding by remember { mutableStateOf(false) }
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    // A clock for "synced 2 min ago" labels.
    var now by remember { mutableLongStateOf(app.now()) }
    LaunchedEffect(Unit) { while (true) { now = app.now(); delay(15_000) } }

    // Sync runs while the group is open.
    DisposableEffect(controller) {
        controller.startSync()
        onDispose { controller.stopSync() }
    }
    PlatformBackHandler(onBack = onBack)
    val nearbyPermission = rememberNearbyPermission(onGranted = { controller.restartNearby() })

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(state.ledger.groupName ?: state.info.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") }
                },
                actions = {
                    IconButton(onClick = { controller.syncNow() }) { Icon(Icons.Default.Refresh, "Sync now") }
                },
            )
        },
        floatingActionButton = {
            if (tab == GroupTab.Expenses) {
                FloatingActionButton(onClick = { adding = true }) { Icon(Icons.Default.Add, "Add expense") }
            }
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            TabRow(selectedTabIndex = tab.ordinal) {
                GroupTab.entries.forEach { t ->
                    Tab(selected = tab == t, onClick = { tab = t }, text = { Text(t.label) })
                }
            }
            when (tab) {
                GroupTab.Expenses -> ExpensesTab(state, now, onOpen = { editing = it })
                GroupTab.Balances -> BalancesTab(state, now) { from, to, amount ->
                    scope.launch {
                        controller.recordPayment(from, to, amount)?.let { snackbar.showSnackbar(it) }
                    }
                }
                GroupTab.Sync -> SyncTab(state, now, controller, nearbyPermission)
            }
        }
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
        )
    }
}

@Composable
private fun ExpensesTab(state: GroupUiState, now: Long, onOpen: (Expense) -> Unit) {
    val ledger = state.ledger
    LazyColumn(Modifier.fillMaxSize(), contentPadding = androidx.compose.foundation.layout.PaddingValues(bottom = 96.dp)) {
        item {
            Row(Modifier.fillMaxWidth().padding(16.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("Total spent", style = MaterialTheme.typography.labelLarge)
                Text(Money.format(ledger.totalSpent), style = MaterialTheme.typography.labelLarge)
            }
            ledger.problems.forEach {
                Text(it, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(horizontal = 16.dp))
            }
        }
        if (ledger.expenses.isEmpty()) item { EmptyHint("No expenses yet. Tap + to add one.") }
        items(ledger.expenses, key = { it.id }) { e ->
            Row(
                Modifier.fillMaxWidth().clickable { onOpen(e) }.padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(e.data.description, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    val who = if (e.data.paidBy == state.myId) "You" else ledger.nameOf(e.data.paidBy)
                    val edited = if (e.isEdited) " · edited by ${ledger.nameOf(e.lastEditedBy)}" else ""
                    Text(
                        "$who paid · ${timeAgo(e.data.spentAtMillis, now)}$edited",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Text(Money.format(e.data.amount), style = MaterialTheme.typography.titleMedium)
            }
            HorizontalDivider()
        }
    }
}

@Composable
private fun BalancesTab(state: GroupUiState, now: Long, onRecordPayment: (String, String, Long) -> Unit) {
    val ledger = state.ledger
    val suggestions = remember(ledger) { SettleUp.suggest(ledger.balances) }
    LazyColumn(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item { Text("Balances", style = MaterialTheme.typography.titleMedium) }
        items(ledger.members.values.sortedBy { it.name.lowercase() }, key = { it.id }) { m ->
            val bal = ledger.balances[m.id] ?: 0
            val name = if (m.id == state.myId) "${m.name} (you)" else m.name
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(name)
                Text(
                    when {
                        bal > 0 -> "gets ${Money.format(bal)}"
                        bal < 0 -> "owes ${Money.format(-bal)}"
                        else -> "settled"
                    },
                    color = when {
                        bal > 0 -> Color(0xFF1B7F5A)
                        bal < 0 -> MaterialTheme.colorScheme.error
                        else -> MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    fontWeight = FontWeight.Medium,
                )
            }
        }
        item {
            Spacer(Modifier.height(16.dp))
            Text("Settle up", style = MaterialTheme.typography.titleMedium)
            if (suggestions.isEmpty()) Text("Everyone is settled 🎉", color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        items(suggestions, key = { "${it.from}-${it.to}" }) { t ->
            Card(Modifier.fillMaxWidth()) {
                Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("${ledger.nameOf(t.from)} → ${ledger.nameOf(t.to)}")
                        Text(Money.format(t.amount), style = MaterialTheme.typography.titleMedium)
                    }
                    TextButton(onClick = { onRecordPayment(t.from, t.to, t.amount) }) { Text("Mark paid") }
                }
            }
        }
        if (ledger.settlements.isNotEmpty()) {
            item {
                Spacer(Modifier.height(16.dp))
                Text("Payments", style = MaterialTheme.typography.titleMedium)
            }
            items(ledger.settlements, key = { it.id }) { s ->
                Text(
                    "${ledger.nameOf(s.from)} paid ${ledger.nameOf(s.to)} ${Money.format(s.amount)}",
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }
    }
}

@Composable
private fun SyncTab(state: GroupUiState, now: Long, controller: GroupController, nearbyPermission: NearbyPermissionState) {
    val clipboard = LocalClipboardManager.current
    var copied by remember { mutableStateOf(false) }
    LazyColumn(
        Modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        item {
            Text("Invite a roommate", style = MaterialTheme.typography.titleMedium)
            Text(
                "Anyone with this code can see and add expenses in this group. Share it only with roommates.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        item {
            Box(
                Modifier.size(220.dp).background(Color.White, RoundedCornerShape(12.dp)).padding(12.dp),
            ) {
                Image(rememberQrCodePainter(state.inviteCode), contentDescription = "Invite QR code", Modifier.fillMaxSize())
            }
        }
        item {
            OutlinedButton(onClick = { clipboard.setText(AnnotatedString(state.inviteCode)); copied = true }) {
                Text(if (copied) "Copied" else "Copy invite code")
            }
        }
        item { HorizontalDivider() }
        item {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Sync with roommates", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "While this group is open, Hisab finds phones in the group on the same Wi-Fi, or nearby over Bluetooth, and swaps changes. Changes also pass along: if Asha syncs with Bala and Bala later syncs with you, you get Asha's changes.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Switch(checked = state.syncOn, onCheckedChange = { if (it) controller.startSync() else controller.stopSync() })
            }
        }
        item {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Wi-Fi: ${state.wifiStatus}", style = MaterialTheme.typography.bodySmall)
                    Text("Nearby: ${state.nearbyStatus}", style = MaterialTheme.typography.bodySmall)
                    if (!nearbyPermission.granted) {
                        TextButton(onClick = nearbyPermission.request) { Text("Allow nearby devices") }
                    }
                }
            }
        }
        item { Button(onClick = { controller.syncNow() }, modifier = Modifier.fillMaxWidth()) { Text("Sync now") } }
        if (state.peers.isEmpty()) item {
            EmptyHint(if (state.syncOn) "Looking for roommates' phones… Keep Hisab open on their phones too, with this group showing." else "Sync is off")
        }
        items(state.peers, key = { it.shortId }) { p ->
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp)) {
                    val via = p.seenVia.joinToString(" + ") { it.label }.ifEmpty { "not seen yet" }
                    Text(p.name ?: "A phone in this group", style = MaterialTheme.typography.bodyLarge)
                    Text("Seen via $via", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    val last = p.lastSyncedAtMillis?.let { "Last synced ${timeAgo(it, now)}" } ?: "Not synced yet"
                    Text("$last · ${p.lastResult}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}
