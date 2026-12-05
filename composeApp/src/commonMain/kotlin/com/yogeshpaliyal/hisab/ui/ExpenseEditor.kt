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
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.FilterChip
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
) {
    val members = remember(ledger.members) { ledger.members.values.sortedBy { it.name.lowercase() } }
    val data = existing?.data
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
    val scope = rememberCoroutineScope()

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
                Text(if (existing == null) "Add expense" else "Edit expense", style = MaterialTheme.typography.headlineMedium)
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

                Text("Paid by", style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    members.forEach { m ->
                        FilterChip(
                            selected = paidBy == m.id,
                            onClick = { paidBy = m.id },
                            label = { Text(if (m.id == myId) "You" else m.name) },
                        )
                    }
                }

                Text("Split", style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SplitMode.entries.forEach { s ->
                        FilterChip(selected = mode == s, onClick = { mode = s; error = null }, label = { Text(s.label) })
                    }
                }

                if (mode == SplitMode.Equal) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        members.forEach { m ->
                            FilterChip(
                                selected = included[m.id] == true,
                                onClick = { included[m.id] = included[m.id] != true; error = null },
                                label = { Text(if (m.id == myId) "You" else m.name) },
                            )
                        }
                    }
                } else {
                    members.forEach { m ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(if (m.id == myId) "You" else m.name, Modifier.weight(1f))
                            OutlinedTextField(
                                value = values[m.id] ?: "",
                                onValueChange = { values[m.id] = it; error = null },
                                singleLine = true,
                                placeholder = { Text(if (mode == SplitMode.Shares) "1" else "0") },
                                suffix = { Text(if (mode == SplitMode.Percent) "%" else "") },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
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

                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
                    if (onDelete != null) {
                        TextButton(onClick = { scope.launch { error = onDelete() ?: run { onDismiss(); null } } }) {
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
}

/** Who added this expense and every edit since, newest first, with what changed. */
@Composable
private fun ExpenseHistory(expense: Expense, ledger: LedgerState, myId: String, now: Long) {
    fun name(id: String) = if (id == myId) "You" else ledger.nameOf(id)
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("History", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
        expense.history.asReversed().forEachIndexed { index, change ->
            val before = change.before
            val what = if (before == null) emptyList() else Changes.diff(before, change.after, ::name)
            GroupedRowFlat(index, expense.history.size) {
                Column(Modifier.weight(1f)) {
                    Text(
                        "${if (before == null) "Added" else "Edited"} by ${name(change.by)}",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium,
                    )
                    Text(
                        if (before == null) "${Money.format(change.after.amount)} · paid by ${name(change.after.paidBy)}"
                        else what.joinToString("\n").ifEmpty { "No visible change" },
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
