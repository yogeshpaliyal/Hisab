package com.yogeshpaliyal.hisab.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.Spacer
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.Icons
import androidx.compose.material3.Icon
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Button
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DateRangePicker
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDateRangePickerState
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.yogeshpaliyal.hisab.app.GroupUiState
import com.yogeshpaliyal.hisab.core.Money
import com.yogeshpaliyal.hisab.core.Reports
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.Instant
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import kotlinx.datetime.minus
import kotlinx.datetime.plus
import kotlinx.datetime.toLocalDateTime

private enum class Period(val label: String) {
    ThisMonth("This month"), LastMonth("Last month"), Last30("Last 30 days"), All("All time"), Custom("Pick dates…")
}

private val MONTHS = listOf("Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec")
private fun LocalDate.short() = "$dayOfMonth ${MONTHS[monthNumber - 1]} $year"

/** A date range as local days: [from, toExclusive). Null ends are open. */
private data class DayRange(val from: LocalDate?, val toExclusive: LocalDate?) {
    fun label(): String = when {
        from == null && toExclusive == null -> "All time"
        toExclusive == null -> "${from!!.short()} – today"
        from == null -> "Until ${toExclusive!!.minus(1, DateTimeUnit.DAY).short()}"
        else -> "${from!!.short()} – ${toExclusive!!.minus(1, DateTimeUnit.DAY).short()}"
    }
}

/**
 * Report for a date range: what each person paid, their effective expense (their share of
 * the bills, however each was split), and the difference. Settle-up payments aren't spending
 * and are left out.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ReportSheet(state: GroupUiState, nowMillis: Long, onDismiss: () -> Unit) {
    val tz = remember { TimeZone.currentSystemDefault() }
    val today = remember(nowMillis) { Instant.fromEpochMilliseconds(nowMillis).toLocalDateTime(tz).date }
    val monthStart = LocalDate(today.year, today.month, 1)

    var period by remember { mutableStateOf(Period.ThisMonth) }
    var custom by remember { mutableStateOf<DayRange?>(null) }
    var picking by remember { mutableStateOf(false) }

    val range = when (period) {
        Period.ThisMonth -> DayRange(monthStart, null)
        Period.LastMonth -> DayRange(monthStart.minus(1, DateTimeUnit.MONTH), monthStart)
        Period.Last30 -> DayRange(today.minus(29, DateTimeUnit.DAY), null)
        Period.All -> DayRange(null, null)
        Period.Custom -> custom ?: DayRange(monthStart, null)
    }
    val report = remember(state.ledger, range) {
        Reports.build(
            state.ledger,
            fromMillis = range.from?.atStartOfDayIn(tz)?.toEpochMilliseconds(),
            toMillis = range.toExclusive?.atStartOfDayIn(tz)?.toEpochMilliseconds(),
        )
    }
    fun name(id: String) = if (id == state.myId) "You" else state.ledger.nameOf(id)
    val exporter = rememberReportExporter()
    val groupName = state.ledger.groupName ?: state.info.name
    fun pdf(): PdfReport {
        val from = range.from?.atStartOfDayIn(tz)?.toEpochMilliseconds()
        val to = range.toExclusive?.atStartOfDayIn(tz)?.toEpochMilliseconds()
        // Names as everyone knows them (not "You"): the PDF is for sharing.
        fun real(id: String) = state.ledger.nameOf(id)
        return PdfReport(
            groupName = groupName,
            rangeLabel = range.label(),
            generatedOn = today.short(),
            totalSpent = Money.format(report.totalSpent),
            summary = "${report.expenseCount} expenses · ${report.rows.count { it.share > 0 }} people · ${Money.format(report.averagePerPerson)} per person on average",
            people = report.rows.map { row ->
                PdfPerson(
                    name = real(row.memberId),
                    spent = Money.format(row.share),
                    paid = Money.format(row.paid),
                    difference = when {
                        row.net > 0 -> "+" + Money.format(row.net)
                        row.net < 0 -> "−" + Money.format(-row.net)
                        else -> "0"
                    },
                    tone = row.net.compareTo(0),
                )
            },
            expenses = state.ledger.expenses
                .filter { !it.isDeleted && (from == null || it.data.spentAtMillis >= from) && (to == null || it.data.spentAtMillis < to) }
                .sortedBy { it.data.spentAtMillis }
                .map { e ->
                    PdfExpense(
                        date = Instant.fromEpochMilliseconds(e.data.spentAtMillis).toLocalDateTime(tz).date.short(),
                        description = e.data.description,
                        paidBy = real(e.data.paidBy),
                        amount = Money.format(e.data.amount),
                    )
                },
        )
    }
    // Only letters, digits, spaces, dots, dashes and underscores in the file name.
    val fileName = "Hisab report " + groupName.filter { it.isLetterOrDigit() || it == ' ' || it == '-' || it == '_' }.trim() +
        " " + today.toString() + ".pdf"

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        shape = RoundedCornerShape(topStart = 36.dp, topEnd = 36.dp),
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Column(
            Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 24.dp).padding(bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Column {
                Text("Report", style = MaterialTheme.typography.headlineMedium)
                Text(range.label(), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            // A branded PDF of this range: totals, per person and every expense.
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = { exporter.share(pdf(), fileName) },
                    enabled = report.expenseCount > 0,
                    modifier = Modifier.weight(1f).height(48.dp),
                    shape = MaterialTheme.shapes.large,
                ) {
                    Icon(Icons.Default.Share, null)
                    Spacer(Modifier.width(8.dp))
                    Text("Share PDF")
                }
                FilledTonalButton(
                    onClick = { exporter.save(pdf(), fileName) },
                    enabled = report.expenseCount > 0,
                    modifier = Modifier.weight(1f).height(48.dp),
                    shape = MaterialTheme.shapes.large,
                ) {
                    Icon(Icons.Default.KeyboardArrowDown, null)
                    Spacer(Modifier.width(8.dp))
                    Text("Download")
                }
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Period.entries.forEach { p ->
                    SelectChip(
                        selected = period == p,
                        label = if (p == Period.Custom && custom != null) custom!!.label() else p.label,
                        onClick = { if (p == Period.Custom) picking = true else period = p },
                    )
                }
            }

            Surface(
                color = MaterialTheme.colorScheme.primaryContainer,
                contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                shape = MaterialTheme.shapes.extraLarge,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(Modifier.padding(24.dp)) {
                    Text("Group spent", style = MaterialTheme.typography.titleMedium)
                    Text(Money.format(report.totalSpent), style = MaterialTheme.typography.displaySmall)
                    Text(
                        "${report.expenseCount} expenses · ${Money.format(report.averagePerPerson)} per person on average",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }

            if (report.rows.isEmpty()) {
                EmptyState("📅", "Nothing in these dates", "Try a longer range, like All time.")
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Per person", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
                    Text(
                        "Spent is each person's effective expense: their share of the bills. Paid is what they paid out of pocket.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                val maxShare = report.rows.maxOf { it.share }.coerceAtLeast(1)
                Column {
                    report.rows.forEachIndexed { index, row ->
                        GroupedRowFlat(index, report.rows.size) {
                            Avatar(name(row.memberId), row.memberId, size = 40.dp)
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(name(row.memberId), style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
                                    Text("spent ${Money.format(row.share)}", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                }
                                // Share of the biggest spender, as a bar.
                                Box(Modifier.fillMaxWidth().height(6.dp).background(MaterialTheme.colorScheme.surfaceContainerHighest, RoundedCornerShape(3.dp))) {
                                    Box(
                                        Modifier.fillMaxWidth(row.share.toFloat() / maxShare).height(6.dp)
                                            .background(MaterialTheme.colorScheme.primary, RoundedCornerShape(3.dp)),
                                    )
                                }
                                Row {
                                    Text(
                                        "paid ${Money.format(row.paid)}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.weight(1f),
                                    )
                                    Text(
                                        when {
                                            row.net > 0 -> "paid ${Money.format(row.net)} more"
                                            row.net < 0 -> "paid ${Money.format(-row.net)} less"
                                            else -> "paid their share"
                                        },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = when {
                                            row.net > 0 -> MoneyColors.positive()
                                            row.net < 0 -> MoneyColors.negative()
                                            else -> MaterialTheme.colorScheme.onSurfaceVariant
                                        },
                                    )
                                }
                            }
                        }
                    }
                }
                Text(
                    "Uses each expense's date. Settle-up payments aren't spending, so they're not counted; Balances shows who owes whom overall.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }

    if (picking) {
        val pickerState = rememberDateRangePickerState()
        DatePickerDialog(
            onDismissRequest = { picking = false },
            confirmButton = {
                TextButton(
                    enabled = pickerState.selectedStartDateMillis != null,
                    onClick = {
                        // The picker gives UTC midnights of the chosen days.
                        fun day(ms: Long) = Instant.fromEpochMilliseconds(ms).toLocalDateTime(TimeZone.UTC).date
                        val start = day(pickerState.selectedStartDateMillis!!)
                        val end = day(pickerState.selectedEndDateMillis ?: pickerState.selectedStartDateMillis!!)
                        custom = DayRange(start, end.plus(1, DateTimeUnit.DAY))
                        period = Period.Custom
                        picking = false
                    },
                ) { Text("Show") }
            },
            dismissButton = { TextButton(onClick = { picking = false }) { Text("Cancel") } },
        ) {
            DateRangePicker(state = pickerState, modifier = Modifier.height(520.dp))
        }
    }
}
