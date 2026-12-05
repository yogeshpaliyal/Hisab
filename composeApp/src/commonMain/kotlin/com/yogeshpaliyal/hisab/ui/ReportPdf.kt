package com.yogeshpaliyal.hisab.ui

import androidx.compose.runtime.Composable

/** Everything a report PDF shows, already formatted as text. */
data class PdfReport(
    val groupName: String,
    val rangeLabel: String,
    val generatedOn: String,
    val totalSpent: String,
    val summary: String,
    val people: List<PdfPerson>,
    val expenses: List<PdfExpense>,
)

data class PdfPerson(val name: String, val spent: String, val paid: String, val difference: String, val tone: Int)

data class PdfExpense(val date: String, val description: String, val paidBy: String, val amount: String)

enum class PdfAlign { Left, Right }

/** The few drawing calls the layout needs; Android (PdfDocument) and iOS (UIGraphicsPDFRenderer) implement it. */
interface PdfCanvas {
    val width: Float
    val height: Float
    fun newPage()
    fun rect(x: Float, y: Float, w: Float, h: Float, color: Long, radius: Float = 0f)
    fun circle(cx: Float, cy: Float, r: Float, color: Long)
    /** [y] is the text baseline. */
    fun text(s: String, x: Float, y: Float, size: Float, bold: Boolean, color: Long, align: PdfAlign = PdfAlign.Left)
    fun measure(s: String, size: Float, bold: Boolean): Float
}

/** Share the report as a PDF, or save it somewhere the person picks. */
class ReportExporter(
    val share: (report: PdfReport, fileName: String) -> Unit,
    val save: (report: PdfReport, fileName: String) -> Unit,
)

@Composable
expect fun rememberReportExporter(): ReportExporter

/** A4 report layout in points: branded header, totals, per-person table, expense list, footer on every page. */
object ReportPdfLayout {
    const val PAGE_W = 595f
    const val PAGE_H = 842f

    private const val M = 40f
    private const val DARK = 0xFF0F2F24
    private const val MINT = 0xFF89F8C7
    private const val PRIMARY = 0xFF006C4C
    private const val TEXT = 0xFF17211C
    private const val MUTED = 0xFF5C6B63
    private const val LINE = 0xFFDCE5DF
    private const val ZEBRA = 0xFFF3F8F5
    private const val POSITIVE = 0xFF1B7F4C
    private const val NEGATIVE = 0xFFB3261E

    fun draw(c: PdfCanvas, r: PdfReport) {
        var page = 1
        var y = 0f

        fun footer() {
            c.rect(M, c.height - 44f, c.width - 2 * M, 0.7f, LINE)
            logo(c, M, c.height - 34f, 14f)
            c.text("Made with Hisab · split expenses, no account, no server · github.com/yogeshpaliyal/Hisab", M + 20f, c.height - 23.5f, 8f, false, MUTED)
            c.text("Page $page", c.width - M, c.height - 23.5f, 8f, false, MUTED, PdfAlign.Right)
        }

        fun ensure(space: Float, onNewPage: () -> Unit = {}) {
            if (y + space > c.height - 60f) {
                footer()
                c.newPage()
                page++
                y = 50f
                onNewPage()
            }
        }

        // Header band
        c.rect(0f, 0f, c.width, 112f, DARK)
        logo(c, M, 30f, 52f)
        c.text("Hisab", M + 66f, 58f, 24f, true, 0xFFFFFFFF)
        c.text("Expense report", M + 66f, 77f, 11f, false, MINT)
        c.text(fit(c, r.groupName, 16f, true, 250f), c.width - M, 56f, 16f, true, 0xFFFFFFFF, PdfAlign.Right)
        c.text(r.rangeLabel, c.width - M, 75f, 10.5f, false, 0xFFBCE0CC, PdfAlign.Right)
        c.text("Generated ${r.generatedOn}", c.width - M, 91f, 8.5f, false, 0xFF8FB9A3, PdfAlign.Right)
        y = 140f

        // Total card
        c.rect(M, y, c.width - 2 * M, 84f, 0xFFE3F6EC, 14f)
        c.text("GROUP SPENT", M + 20f, y + 24f, 9f, true, PRIMARY)
        c.text(r.totalSpent, M + 20f, y + 54f, 26f, true, DARK)
        c.text(r.summary, M + 20f, y + 72f, 9.5f, false, MUTED)
        y += 112f

        // Per person
        if (r.people.isNotEmpty()) {
            c.text("Per person", M, y, 13f, true, PRIMARY)
            y += 10f
            val cols = floatArrayOf(300f, 400f, c.width - M - 8f)
            fun header() {
                c.rect(M, y, c.width - 2 * M, 22f, DARK, 6f)
                c.text("Name", M + 10f, y + 14.5f, 9f, true, 0xFFFFFFFF)
                c.text("Spent (share)", cols[0], y + 14.5f, 9f, true, 0xFFFFFFFF, PdfAlign.Right)
                c.text("Paid", cols[1], y + 14.5f, 9f, true, 0xFFFFFFFF, PdfAlign.Right)
                c.text("Difference", cols[2], y + 14.5f, 9f, true, 0xFFFFFFFF, PdfAlign.Right)
                y += 22f
            }
            header()
            r.people.forEachIndexed { i, p ->
                ensure(24f) { header() }
                if (i % 2 == 1) c.rect(M, y, c.width - 2 * M, 24f, ZEBRA)
                c.text(fit(c, p.name, 10f, true, 180f), M + 10f, y + 16f, 10f, true, TEXT)
                c.text(p.spent, cols[0], y + 16f, 10f, false, TEXT, PdfAlign.Right)
                c.text(p.paid, cols[1], y + 16f, 10f, false, TEXT, PdfAlign.Right)
                val tone = when { p.tone > 0 -> POSITIVE; p.tone < 0 -> NEGATIVE; else -> MUTED }
                c.text(p.difference, cols[2], y + 16f, 10f, true, tone, PdfAlign.Right)
                y += 24f
            }
            y += 14f
            ensure(28f)
            c.text("Spent is each person's share of the bills. Paid is what they paid. Difference: paid more (+) or less (−) than their share.", M, y, 8.5f, false, MUTED)
            y += 12f
            c.text("Settle-up payments aren't spending, so they aren't counted here.", M, y, 8.5f, false, MUTED)
            y += 30f
        }

        // Expenses
        if (r.expenses.isNotEmpty()) {
            ensure(70f)
            c.text("Expenses (${r.expenses.size})", M, y, 13f, true, PRIMARY)
            y += 10f
            val xDesc = M + 78f
            val xPaid = 360f
            val xAmt = c.width - M - 8f
            fun header() {
                c.rect(M, y, c.width - 2 * M, 22f, DARK, 6f)
                c.text("Date", M + 10f, y + 14.5f, 9f, true, 0xFFFFFFFF)
                c.text("Description", xDesc, y + 14.5f, 9f, true, 0xFFFFFFFF)
                c.text("Paid by", xPaid, y + 14.5f, 9f, true, 0xFFFFFFFF)
                c.text("Amount", xAmt, y + 14.5f, 9f, true, 0xFFFFFFFF, PdfAlign.Right)
                y += 22f
            }
            header()
            r.expenses.forEachIndexed { i, e ->
                ensure(22f) { header() }
                if (i % 2 == 1) c.rect(M, y, c.width - 2 * M, 22f, ZEBRA)
                c.text(e.date, M + 10f, y + 15f, 9.5f, false, MUTED)
                c.text(fit(c, e.description, 9.5f, false, xPaid - xDesc - 12f), xDesc, y + 15f, 9.5f, false, TEXT)
                c.text(fit(c, e.paidBy, 9.5f, false, 95f), xPaid, y + 15f, 9.5f, false, TEXT)
                c.text(e.amount, xAmt, y + 15f, 9.5f, true, TEXT, PdfAlign.Right)
                y += 22f
            }
        }
        footer()
    }

    /** The app mark: a mint coin cut by an equals sign, on a dark rounded square. */
    private fun logo(c: PdfCanvas, x: Float, y: Float, size: Float) {
        val u = size / 100f
        c.rect(x, y, size, size, 0xFF1A4A38, 23f * u)
        c.circle(x + 50f * u, y + 50f * u, 31f * u, MINT)
        c.rect(x + 12f * u, y + 40.5f * u, 76f * u, 6.5f * u, DARK)
        c.rect(x + 12f * u, y + 53f * u, 76f * u, 6.5f * u, DARK)
    }

    private fun fit(c: PdfCanvas, s: String, size: Float, bold: Boolean, max: Float): String {
        if (c.measure(s, size, bold) <= max) return s
        var t = s
        while (t.isNotEmpty() && c.measure("$t…", size, bold) > max) t = t.dropLast(1)
        return "$t…"
    }
}
