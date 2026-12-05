package com.yogeshpaliyal.hisab.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.yogeshpaliyal.hisab.core.Changes
import com.yogeshpaliyal.hisab.core.Expense
import com.yogeshpaliyal.hisab.core.ExpenseChange
import com.yogeshpaliyal.hisab.core.ExpenseData
import com.yogeshpaliyal.hisab.core.LedgerState
import com.yogeshpaliyal.hisab.core.Money
import com.yogeshpaliyal.hisab.core.Split
import com.yogeshpaliyal.hisab.core.SplitCalculator
import kotlinx.coroutines.launch

private enum class SplitMode(val label: String) { Equal("Equally"), Exact("Exact ₹"), Percent("%"), Shares("Shares") }

/**
 * Add or edit an expense. All four split types from the core are supported; validation
 * messages come straight from [SplitCalculator] so the UI and the sync layer agree.
 */
@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
fun ExpenseEditor(
    ledger: LedgerState,
    myId: String,
    existing: Expense?,
    now: Long,
    onDismiss: () -> Unit,
    onSave: suspend (ExpenseData) -> String?,
    onDelete: (suspend () -> String?)?,
    onRestore: (suspend () -> String?)? = null,
) {
    val members = remember(ledger.members) { ledger.members.values.sortedBy { it.name.lowercase() } }
    // Linked guests show as the members they turned out to be.
    val data = existing?.data?.let(ledger::resolved)
    var description by remember { mutableStateOf(data?.description ?: "") }
    var amount by remember { mutableStateOf(data?.amount?.let { Money.format(it).removePrefix("₹").replace(",", "") } ?: "") }
    var paidBy by remember { mutableStateOf(data?.paidBy ?: myId) }
    var mode by remember {
        mutableStateOf(
            when (data?.split) {
                is Split.Exact -> SplitMode.Exact
                is Split.Percent -> SplitMode.Percent
                is Split.Shares -> SplitMode.Shares
                else -> SplitMode.Equal
            },
        )
    }
    val included = remember {
        mutableStateMapOf<String, Boolean>().apply {
            val split = data?.split
            members.forEach { put(it.id, if (split is Split.Equal) it.id in split.members else true) }
        }
    }
    // Per-member text for Exact / Percent / Shares.
    val values = remember {
        mutableStateMapOf<String, String>().apply {
            when (val split = data?.split) {
                is Split.Exact -> split.amounts.forEach { (k, v) -> put(k, Money.format(v).removePrefix("₹").replace(",", "")) }
                is Split.Percent -> split.basisPoints.forEach { (k, v) -> put(k, (v / 100.0).toString().removeSuffix(".0")) }
                is Split.Shares -> split.shares.forEach { (k, v) -> put(k, v.toString()) }
                else -> Unit
            }
        }
    }
    var error by remember { mutableStateOf<String?>(null) }
    var confirmDelete by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val deleted = existing?.isDeleted == true
    fun who(id: String) = if (id == myId) "you" else ledger.nameOf(id)

    /** The split as entered, or null if a number in it can't be read. */
    fun buildSplit(): Split? = when (mode) {
        SplitMode.Equal -> Split.Equal(members.filter { included[it.id] == true }.map { it.id })
        SplitMode.Exact -> members.mapNotNull { m ->
            values[m.id]?.takeIf { it.isNotBlank() }?.let { v -> Money.parseRupees(v)?.let { m.id to it } ?: return null }
        }.toMap().let { Split.Exact(it) }
        SplitMode.Percent -> members.mapNotNull { m ->
            values[m.id]?.takeIf { it.isNotBlank() }?.let { v -> Money.parseRupees(v)?.let { m.id to it.toInt() } ?: return null }
        }.toMap().let { Split.Percent(it) } // "33.33" % parsed like rupees = basis points
        SplitMode.Shares -> members.mapNotNull { m ->
            values[m.id]?.takeIf { it.isNotBlank() }?.let { v -> v.trim().toIntOrNull()?.let { m.id to it } ?: return null }
        }.toMap().let { Split.Shares(it) }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        shape = RoundedCornerShape(topStart = 36.dp, topEnd = 36.dp),
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        run {
            Column(
                Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 24.dp).padding(bottom = 32.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Text(
                    when {
                        existing == null -> "Add expense"
                        deleted -> "Deleted expense"
                        else -> "Edit expense"
                    },
                    style = MaterialTheme.typography.headlineMedium,
                )
                if (deleted && existing != null) {
                    Surface(
                        color = MaterialTheme.colorScheme.errorContainer,
                        contentColor = MaterialTheme.colorScheme.onErrorContainer,
                        shape = MaterialTheme.shapes.medium,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            "Deleted by ${who(existing.deletedBy!!)} ${existing.deletedAt?.let { timeAgo(it.wallMillis, now) }.orEmpty()}. " +
                                "It doesn't count in balances. Restore it to bring it back.",
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.padding(14.dp),
                        )
                    }
                }
                OutlinedTextField(
                    value = description, onValueChange = { description = it; error = null },
                    label = { Text("What for?") }, placeholder = { Text("Groceries") },
                    singleLine = true, shape = MaterialTheme.shapes.large, modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = amount, onValueChange = { amount = it; error = null },
                    label = { Text("Amount") }, singleLine = true,
                    prefix = { Text("₹ ", style = MaterialTheme.typography.displaySmall) },
                    placeholder = { Text("0", style = MaterialTheme.typography.displaySmall) },
                    textStyle = MaterialTheme.typography.displaySmall,
                    shape = MaterialTheme.shapes.large,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.fillMaxWidth(),
                )

                SectionLabel("Who paid?")
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    members.forEach { m ->
                        SelectChip(
                            selected = paidBy == m.id,
                            label = if (m.id == myId) "You" else m.name,
                            onClick = { paidBy = m.id },
                        )
                    }
                }

                SectionLabel("How to split?")
                PillSwitcher(
                    options = SplitMode.entries,
                    selected = mode,
                    label = { it.label },
                    onSelect = { mode = it; error = null },
                    modifier = Modifier.fillMaxWidth(),
                )

                if (mode == SplitMode.Equal) {
                    val count = members.count { included[it.id] == true }
                    SectionLabel("Split between · $count of ${members.size}")
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        members.forEach { m ->
                            SelectChip(
                                selected = included[m.id] == true,
                                label = if (m.id == myId) "You" else m.name,
                                onClick = { included[m.id] = included[m.id] != true; error = null },
                            )
                        }
                    }
                } else {
                    SectionLabel(
                        when (mode) {
                            SplitMode.Exact -> "Amount for each person"
                            SplitMode.Percent -> "Percentage for each person"
                            else -> "Shares for each person (e.g. 2 : 1 : 1)"
                        },
                    )
                    members.forEach { m ->
                        val filled = !values[m.id].isNullOrBlank()
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            Avatar(if (m.id == myId) "You" else m.name, m.id, size = 36.dp)
                            Text(
                                if (m.id == myId) "You" else m.name,
                                Modifier.weight(1f),
                                fontWeight = if (filled) FontWeight.Bold else FontWeight.Normal,
                                color = if (filled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            OutlinedTextField(
                                value = values[m.id] ?: "",
                                onValueChange = { values[m.id] = it; error = null },
                                singleLine = true,
                                placeholder = { Text(if (mode == SplitMode.Shares) "0" else "0") },
                                prefix = { if (mode == SplitMode.Exact) Text("₹") },
                                suffix = { if (mode == SplitMode.Percent) Text("%") },
                                shape = MaterialTheme.shapes.medium,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                    // How far the numbers are from adding up.
                    val total = Money.parseRupees(amount)
                    val progress = when (mode) {
                        SplitMode.Exact -> {
                            val sum = members.sumOf { Money.parseRupees(values[it.id].orEmpty()) ?: 0L }
                            if (total == null) "Assigned ${Money.format(sum)}"
                            else if (sum == total) "✓ Adds up to ${Money.format(total)}"
                            else "Assigned ${Money.format(sum)} of ${Money.format(total)} · ${Money.format(total - sum)} left"
                        }
                        SplitMode.Percent -> {
                            val sum = members.sumOf { Money.parseRupees(values[it.id].orEmpty()) ?: 0L }
                            if (sum == 10_000L) "✓ Adds up to 100%" else "${Money.format(sum).removePrefix("₹")}% of 100%"
                        }
                        else -> {
                            val people = members.count { (values[it.id]?.trim()?.toIntOrNull() ?: 0) > 0 }
                            "$people ${if (people == 1) "person" else "people"} with a share"
                        }
                    }
                    Text(
                        progress,
                        style = MaterialTheme.typography.labelLarge,
                        color = if (progress.startsWith("✓")) MoneyColors.positive() else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                // Live preview of who owes what.
                val total = Money.parseRupees(amount)
                val split = total?.let { buildSplit() }
                if (total != null && split != null && SplitCalculator.validate(total, split) == null) {
                    val shares = SplitCalculator.owedShares(total, paidBy, split)
                    Surface(
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                        shape = MaterialTheme.shapes.medium,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            shares.entries.joinToString(" · ") { (id, v) -> "${if (id == myId) "You" else ledger.nameOf(id)} ${Money.format(v)}" },
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.padding(14.dp),
                        )
                    }
                }

                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }

                if (existing != null && existing.history.isNotEmpty()) {
                    ExpenseHistory(existing, ledger, myId, now)
                }

                if (deleted) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
                        TextButton(onClick = onDismiss) { Text("Close") }
                        Button(
                            onClick = { onRestore?.let { r -> scope.launch { error = r() ?: run { onDismiss(); null } } } },
                            shape = RoundedCornerShape(50),
                            modifier = Modifier.height(52.dp),
                        ) { Text("Restore", style = MaterialTheme.typography.titleMedium) }
                    }
                } else Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
                    if (onDelete != null) {
                        TextButton(onClick = { confirmDelete = true }) {
                            Text("Delete", color = MaterialTheme.colorScheme.error)
                        }
                        androidx.compose.foundation.layout.Spacer(Modifier.weight(1f))
                    }
                    TextButton(onClick = onDismiss) { Text("Cancel") }
                    Button(onClick = {
                        val parsed = Money.parseRupees(amount)
                        val s = parsed?.let { buildSplit() }
                        error = when {
                            description.isBlank() -> "Add a description"
                            paidBy !in ledger.members -> "Pick who paid"
                            parsed == null -> "Enter a valid amount, like 250 or 99.50"
                            s == null -> "Check the numbers in the split"
                            else -> null
                        }
                        if (error == null && parsed != null && s != null) {
                            val newData = ExpenseData(description.trim(), parsed, paidBy, s, data?.spentAtMillis ?: now)
                            scope.launch { error = onSave(newData) ?: run { onDismiss(); null } }
                        }
                    }, shape = RoundedCornerShape(50), modifier = Modifier.height(52.dp)) {
                        Text("Save", style = MaterialTheme.typography.titleMedium)
                    }
                }
            }
        }
    }

    if (confirmDelete && existing != null && onDelete != null) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            shape = MaterialTheme.shapes.extraLarge,
            title = { Text("Delete “${existing.data.description}”?") },
            text = {
                Text(
                    "${Money.format(existing.data.amount)} stops counting in balances. It stays in the list, crossed out, " +
                        "and anyone in the group can restore it. Roommates get a notification.",
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        confirmDelete = false
                        scope.launch { error = onDelete() ?: run { onDismiss(); null } }
                    },
                    colors = androidx.compose.material3.ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError,
                    ),
                ) { Text("Delete") }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Keep it") } },
        )
    }
}

/** Who added this expense and every edit since, newest first, with what changed. */
@Composable
private fun ExpenseHistory(expense: Expense, ledger: LedgerState, myId: String, now: Long) {
    fun name(id: String) = if (id == myId) "You" else ledger.nameOf(id)
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("History", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
        expense.history.asReversed().forEachIndexed { index, change ->
            val before = change.before
            val what = if (before == null || change.kind != ExpenseChange.Kind.Edited) emptyList()
            else Changes.diff(before, change.after, ::name)
            GroupedRowFlat(index, expense.history.size) {
                Column(Modifier.weight(1f)) {
                    Text(
                        "${change.kind.name} by ${name(change.by)}",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium,
                    )
                    Text(
                        when (change.kind) {
                            ExpenseChange.Kind.Added -> "${Money.format(change.after.amount)} · paid by ${name(change.after.paidBy)}"
                            ExpenseChange.Kind.Deleted -> "Stopped counting in balances"
                            ExpenseChange.Kind.Restored -> "Counts in balances again"
                            ExpenseChange.Kind.Edited -> what.joinToString("\n").ifEmpty { "No visible change" }
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Text(
                    timeAgo(change.at.wallMillis, now),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(text, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
}
