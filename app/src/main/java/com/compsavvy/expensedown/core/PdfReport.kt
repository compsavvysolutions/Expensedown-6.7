package com.compsavvy.expensedown.core

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.pdf.PdfDocument
import android.net.Uri
import androidx.core.content.FileProvider
import com.compsavvy.expensedown.data.Txn
import java.io.File
import java.io.FileOutputStream

/** A printable expense report (summary, categories, every transaction) as a PDF. */
object PdfReport {
    private class W(val doc: PdfDocument, val title: String) {
        var pageNo = 0
        var page: PdfDocument.Page? = null
        var c: Canvas? = null
        var y = 0f
        val body = Paint().apply { textSize = 10f; isAntiAlias = true; color = 0xFF222222.toInt() }
        val bold = Paint(body).apply { isFakeBoldText = true }
        val big = Paint(body).apply { textSize = 20f; isFakeBoldText = true; color = 0xFF0A3BD0.toInt() }
        val small = Paint(body).apply { textSize = 8f; color = 0xFF777777.toInt() }
        val right = Paint(body).apply { textAlign = Paint.Align.RIGHT }
        val rightBold = Paint(bold).apply { textAlign = Paint.Align.RIGHT }

        fun newPage() {
            page?.let { doc.finishPage(it) }
            pageNo++
            val p = doc.startPage(PdfDocument.PageInfo.Builder(595, 842, pageNo).create())
            page = p
            c = p.canvas
            c?.drawText("ExpenceDown  |  $title  |  page $pageNo", 40f, 28f, small)
            y = 56f
        }

        fun line(text: String, paint: Paint = body, gap: Float = 15f) {
            if (c == null || y > 800f) newPage()
            c?.drawText(text, 40f, y, paint)
            y += gap
        }

        fun pair(left: String, rightText: String, bold: Boolean = false) {
            if (c == null || y > 800f) newPage()
            c?.drawText(left, 40f, y, if (bold) this.bold else body)
            c?.drawText(rightText, 555f, y, if (bold) rightBold else right)
            y += 15f
        }

        fun finish() { page?.let { doc.finishPage(it) } }
    }

    fun create(ctx: Context, title: String, subtitle: String, summary: List<Pair<String, String>>, slices: List<Slice>, txns: List<Txn>): Uri {
        val doc = PdfDocument()
        val w = W(doc, title)
        w.newPage()
        w.line(title, w.big, 26f)
        w.line(subtitle, w.small, 20f)
        summary.forEach { (k, v) -> w.pair(k, v, true) }
        if (slices.isNotEmpty()) {
            w.y += 12f
            w.line("By category", w.bold, 18f)
            val total = slices.sumOf { it.value }.coerceAtLeast(0.01)
            slices.forEach { w.pair("${it.label}  (${(it.value / total * 100).toInt()}%)", Fmt.money(it.value)) }
        }
        w.y += 12f
        w.line("Transactions", w.bold, 18f)
        txns.sortedByDescending { it.dateMillis }.forEach { t ->
            if (w.c == null || w.y > 800f) w.newPage()
            val cv = w.c
            cv?.drawText(Fmt.date(t.dateMillis), 40f, w.y, w.body)
            cv?.drawText(t.merchant.take(36), 115f, w.y, w.body)
            cv?.drawText(t.category.take(18), 360f, w.y, w.body)
            cv?.drawText((if (t.type == "INCOME") "+" else "-") + Fmt.money(t.amount), 555f, w.y, w.right)
            w.y += 14f
        }
        w.finish()
        val dir = File(ctx.cacheDir, "exports").apply { mkdirs() }
        val file = File(dir, "expencedown-report.pdf")
        FileOutputStream(file).use { doc.writeTo(it) }
        doc.close()
        return FileProvider.getUriForFile(ctx, "${ctx.packageName}.fileprovider", file)
    }
}
