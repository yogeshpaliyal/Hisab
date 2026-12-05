package com.yogeshpaliyal.hisab.ui

import android.content.Intent
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.FileProvider
import java.io.ByteArrayOutputStream
import java.io.File

/** Renders the report with Android's PdfDocument (A4, in points). */
fun renderReportPdf(report: PdfReport): ByteArray {
    val doc = PdfDocument()
    val canvas = object : PdfCanvas {
        override val width = ReportPdfLayout.PAGE_W
        override val height = ReportPdfLayout.PAGE_H
        private var number = 1
        private var page = doc.startPage(PdfDocument.PageInfo.Builder(width.toInt(), height.toInt(), number).create())
        private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
        private val regular = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Typeface.DEFAULT }
        private val bold = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Typeface.DEFAULT_BOLD }

        fun finish() = doc.finishPage(page)

        override fun newPage() {
            doc.finishPage(page)
            number++
            page = doc.startPage(PdfDocument.PageInfo.Builder(width.toInt(), height.toInt(), number).create())
        }

        override fun rect(x: Float, y: Float, w: Float, h: Float, color: Long, radius: Float) {
            fill.color = color.toInt()
            if (radius > 0f) page.canvas.drawRoundRect(RectF(x, y, x + w, y + h), radius, radius, fill)
            else page.canvas.drawRect(x, y, x + w, y + h, fill)
        }

        override fun circle(cx: Float, cy: Float, r: Float, color: Long) {
            fill.color = color.toInt()
            page.canvas.drawCircle(cx, cy, r, fill)
        }

        override fun text(s: String, x: Float, y: Float, size: Float, bold: Boolean, color: Long, align: PdfAlign) {
            val p = if (bold) this.bold else regular
            p.textSize = size
            p.color = color.toInt()
            p.textAlign = if (align == PdfAlign.Right) Paint.Align.RIGHT else Paint.Align.LEFT
            page.canvas.drawText(s, x, y, p)
        }

        override fun measure(s: String, size: Float, bold: Boolean): Float {
            val p = if (bold) this.bold else regular
            p.textSize = size
            return p.measureText(s)
        }
    }
    ReportPdfLayout.draw(canvas, report)
    canvas.finish()
    return ByteArrayOutputStream().also { doc.writeTo(it); doc.close() }.toByteArray()
}

@Composable
actual fun rememberReportExporter(): ReportExporter {
    val context = LocalContext.current
    val pending = remember { arrayOfNulls<ByteArray>(1) }
    val saver = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { uri ->
        val bytes = pending[0]
        pending[0] = null
        if (uri != null && bytes != null) {
            val ok = runCatching { context.contentResolver.openOutputStream(uri)?.use { it.write(bytes) } }.isSuccess
            Toast.makeText(context, if (ok) "Report saved" else "Couldn't save the report", Toast.LENGTH_SHORT).show()
        }
    }
    return remember(context) {
        ReportExporter(
            share = { report, fileName ->
                val dir = File(context.cacheDir, "shared").apply { mkdirs() }
                val file = File(dir, fileName).apply { writeBytes(renderReportPdf(report)) }
                val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", file)
                val send = Intent(Intent.ACTION_SEND).apply {
                    type = "application/pdf"
                    putExtra(Intent.EXTRA_STREAM, uri)
                    putExtra(Intent.EXTRA_SUBJECT, fileName.removeSuffix(".pdf"))
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                context.startActivity(Intent.createChooser(send, "Share report").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            },
            save = { report, fileName ->
                pending[0] = renderReportPdf(report)
                saver.launch(fileName)
            },
        )
    }
}
