package com.yogeshpaliyal.hisab.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.useContents
import platform.CoreGraphics.CGPointMake
import platform.CoreGraphics.CGRectMake
import platform.Foundation.NSAttributedString
import platform.Foundation.NSData
import platform.Foundation.NSTemporaryDirectory
import platform.Foundation.NSURL
import platform.Foundation.create
import platform.Foundation.writeToFile
import platform.UIKit.NSFontAttributeName
import platform.UIKit.NSForegroundColorAttributeName
import platform.UIKit.UIActivityViewController
import platform.UIKit.UIApplication
import platform.UIKit.UIBezierPath
import platform.UIKit.UIColor
import platform.UIKit.UIDocumentPickerViewController
import platform.UIKit.UIFont
import platform.UIKit.UIGraphicsPDFRenderer
import platform.UIKit.UIGraphicsPDFRendererContext
import platform.UIKit.UIGraphicsPDFRendererFormat
import platform.UIKit.drawAtPoint
import platform.UIKit.size

private fun uiColor(argb: Long): UIColor = UIColor.colorWithRed(
    red = ((argb shr 16) and 0xFF) / 255.0,
    green = ((argb shr 8) and 0xFF) / 255.0,
    blue = (argb and 0xFF) / 255.0,
    alpha = ((argb shr 24) and 0xFF) / 255.0,
)

/** Renders the report with UIGraphicsPDFRenderer (A4, in points). */
@OptIn(ExperimentalForeignApi::class)
private fun renderReportPdf(report: PdfReport): NSData {
    val renderer = UIGraphicsPDFRenderer(
        bounds = CGRectMake(0.0, 0.0, ReportPdfLayout.PAGE_W.toDouble(), ReportPdfLayout.PAGE_H.toDouble()),
        format = UIGraphicsPDFRendererFormat(),
    )
    return renderer.PDFDataWithActions { ctx: UIGraphicsPDFRendererContext? ->
        ctx!!.beginPage()
        val canvas = object : PdfCanvas {
            override val width = ReportPdfLayout.PAGE_W
            override val height = ReportPdfLayout.PAGE_H

            override fun newPage() = ctx.beginPage()

            override fun rect(x: Float, y: Float, w: Float, h: Float, color: Long, radius: Float) {
                uiColor(color).setFill()
                val r = CGRectMake(x.toDouble(), y.toDouble(), w.toDouble(), h.toDouble())
                val path = if (radius > 0f) UIBezierPath.bezierPathWithRoundedRect(r, radius.toDouble()) else UIBezierPath.bezierPathWithRect(r)
                path.fill()
            }

            override fun circle(cx: Float, cy: Float, r: Float, color: Long) {
                uiColor(color).setFill()
                UIBezierPath.bezierPathWithOvalInRect(
                    CGRectMake((cx - r).toDouble(), (cy - r).toDouble(), (2 * r).toDouble(), (2 * r).toDouble()),
                ).fill()
            }

            private fun font(size: Float, bold: Boolean): UIFont =
                if (bold) UIFont.boldSystemFontOfSize(size.toDouble()) else UIFont.systemFontOfSize(size.toDouble())

            private fun attributed(s: String, size: Float, bold: Boolean, color: Long): NSAttributedString =
                NSAttributedString.create(
                    string = s,
                    attributes = mapOf<Any?, Any?>(
                        NSFontAttributeName to font(size, bold),
                        NSForegroundColorAttributeName to uiColor(color),
                    ),
                )

            override fun text(s: String, x: Float, y: Float, size: Float, bold: Boolean, color: Long, align: PdfAlign) {
                val a = attributed(s, size, bold, color)
                val w = a.size().useContents { width }
                val left = if (align == PdfAlign.Right) x - w else x.toDouble()
                // drawAtPoint takes the top-left corner; the layout gives the baseline.
                val top = y - font(size, bold).ascender
                a.drawAtPoint(CGPointMake(left.toDouble(), top))
            }

            override fun measure(s: String, size: Float, bold: Boolean): Float =
                attributed(s, size, bold, 0xFF000000).size().useContents { width }.toFloat()
        }
        ReportPdfLayout.draw(canvas, report)
    }
}

@OptIn(ExperimentalForeignApi::class)
private fun writePdf(report: PdfReport, fileName: String): NSURL? {
    val path = NSTemporaryDirectory() + fileName
    return if (renderReportPdf(report).writeToFile(path, atomically = true)) NSURL.fileURLWithPath(path) else null
}

@Composable
actual fun rememberReportExporter(): ReportExporter = remember {
    val root = { UIApplication.sharedApplication.keyWindow?.rootViewController?.let { var vc = it; while (vc.presentedViewController != null) vc = vc.presentedViewController!!; vc } }
    ReportExporter(
        share = { report, fileName ->
            writePdf(report, fileName)?.let { url ->
                val sheet = UIActivityViewController(activityItems = listOf(url), applicationActivities = null)
                root()?.presentViewController(sheet, animated = true, completion = null)
            }
        },
        // "Save to Files": the system picker for where to put a copy.
        save = { report, fileName ->
            writePdf(report, fileName)?.let { url ->
                val picker = UIDocumentPickerViewController(forExportingURLs = listOf(url), asCopy = true)
                root()?.presentViewController(picker, animated = true, completion = null)
            }
        },
    )
}
