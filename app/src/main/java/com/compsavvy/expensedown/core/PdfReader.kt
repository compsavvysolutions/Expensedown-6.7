package com.compsavvy.expensedown.core

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor

/** Renders PDF pages to bitmaps (statements, e-receipts, scanned PDFs) so they can be read with OCR. */
class PdfDoc(ctx: Context, uri: Uri) {
    private val fd: ParcelFileDescriptor? = ctx.contentResolver.openFileDescriptor(uri, "r")
    private val renderer: PdfRenderer? = fd?.let { PdfRenderer(it) }
    val pageCount: Int get() = renderer?.pageCount ?: 0

    fun render(index: Int, targetWidth: Int = 1500): Bitmap? {
        val r = renderer ?: return null
        val page = r.openPage(index)
        try {
            val scale = targetWidth.toFloat() / page.width
            val bmp = Bitmap.createBitmap(targetWidth, (page.height * scale).toInt().coerceAtLeast(1), Bitmap.Config.ARGB_8888)
            bmp.eraseColor(Color.WHITE)
            page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
            return bmp
        } finally {
            page.close()
        }
    }

    fun close() {
        try { renderer?.close() } catch (e: Exception) { /* already closed */ }
        try { fd?.close() } catch (e: Exception) { /* already closed */ }
    }
}
