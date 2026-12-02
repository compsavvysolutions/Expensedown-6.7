package com.compsavvy.expensedown.core

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.net.Uri
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.TextRecognizer
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext

/**
 * On-device text recognition (ML Kit) + ScreenshotParser. Works offline, nothing leaves the phone.
 *
 * Pass 1 reads the whole screenshot (names, dates, paid/received, failed).
 * Pass 2 re-reads only the amount column of every row, enlarged: small numbers next to the rupee sign are the
 * hardest thing for OCR, and zooming in recovers amounts the first pass missed or misread.
 */
object OcrEngine {

    private class PageScan(val result: ParseResult, val columns: StatementColumns?, val statement: Boolean)

    /**
     * Reads one screenshot (image) or one PDF. [reference] = the moment the screenshot was taken; "1 day ago" is counted
     * from it. Statement PDFs / images carry their own dates, so reference only matters for relative dates.
     */
    suspend fun scan(ctx: Context, uri: Uri, reference: Long): ParseResult =
        withContext(Dispatchers.Default) {
            val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
            try {
                val isPdf = ctx.contentResolver.getType(uri) == "application/pdf" ||
                    uri.toString().lowercase(java.util.Locale.ROOT).contains(".pdf")
                if (isPdf) {
                    scanPdf(ctx, uri, recognizer, reference)
                } else {
                    val original = decode(ctx, uri) ?: return@withContext ParseResult(emptyList(), 0, 0)
                    val scaled = if (original.width < 1100) {
                        val f = (1200f / original.width).coerceIn(1f, 2.5f)
                        Bitmap.createScaledBitmap(original, (original.width * f).toInt(), (original.height * f).toInt(), true)
                    } else original
                    scanBitmap(scaled, recognizer, reference, null, false).result
                }
            } finally {
                recognizer.close()
            }
        }

    private suspend fun scanPdf(ctx: Context, uri: Uri, recognizer: TextRecognizer, ref: Long): ParseResult {
        val doc = try {
            PdfDoc(ctx, uri)
        } catch (e: Exception) {
            return ParseResult(emptyList(), 0, 0)          // password-protected or damaged PDF
        }
        val all = ArrayList<ParsedEntry>()
        var failed = 0
        var anchors = 0
        var cols: StatementColumns? = null
        var statement = false
        try {
            for (i in 0 until minOf(doc.pageCount, 40)) {
                val bmp = doc.render(i) ?: continue
                val page = scanBitmap(bmp, recognizer, ref, cols, statement)
                all.addAll(page.result.entries)
                failed += page.result.failedSkipped
                anchors += page.result.anchorsFound
                cols = page.columns ?: cols
                statement = statement || page.statement
            }
        } finally {
            doc.close()
        }
        return ParseResult(all, failed, anchors)
    }

    private suspend fun scanBitmap(
        scaled: Bitmap, recognizer: TextRecognizer, ref: Long, cols: StatementColumns?, statementCarry: Boolean
    ): PageScan {
        val text = recognizer.process(InputImage.fromBitmap(scaled, 0)).await()
        val lines = linesOf(text)
        val words = wordsOf(text)
        val statement = statementCarry || StatementParser.looksLikeStatement(lines.joinToString(" ") { it.text })
        val w = scaled.width.toFloat()

        if (statement) {
            val s = StatementParser.parse(words, w, ref, cols)
            if (s.entries.isNotEmpty()) return PageScan(ParseResult(s.entries, s.skipped, 0), s.columns, true)
        }

        // history-list screenshot (PhonePe / GPay / Paytm "History")
        var bmp = scaled
        var best = ScreenshotParser.parse(lines, scaled.width, scaled.height, ref)
        if (best.entries.isEmpty() || best.entries.any { it.amount == null }) {
            val inv = invert(scaled)
            val second = recognise(recognizer, inv, ref)
            if (score(second) > score(best)) {
                best = second
                bmp = inv
            }
        }
        if (best.entries.isNotEmpty()) {
            return PageScan(best.copy(entries = refineAmounts(recognizer, bmp, best.entries)), cols, statement)
        }
        // nothing recognised as a list: last chance - try it as a statement
        val s = StatementParser.parse(words, w, ref, cols)
        if (s.entries.isNotEmpty()) return PageScan(ParseResult(s.entries, s.skipped, 0), s.columns, true)
        return PageScan(best, cols, statement)
    }

    private fun linesOf(t: com.google.mlkit.vision.text.Text): List<OcrLine> =
        t.textBlocks.flatMap { it.lines }.mapNotNull { l ->
            val b = l.boundingBox ?: return@mapNotNull null
            OcrLine(l.text, b.left.toFloat(), b.top.toFloat(), b.right.toFloat(), b.bottom.toFloat())
        }

    private fun wordsOf(t: com.google.mlkit.vision.text.Text): List<OcrWord> =
        t.textBlocks.flatMap { it.lines }.flatMap { it.elements }.mapNotNull { e ->
            val b = e.boundingBox ?: return@mapNotNull null
            OcrWord(e.text, b.left.toFloat(), b.top.toFloat(), b.right.toFloat(), b.bottom.toFloat())
        }

    private fun score(r: ParseResult): Int =
        r.entries.count { it.amount != null } * 10 + r.entries.count { !it.uncertain }

    private suspend fun readLines(recognizer: TextRecognizer, bmp: Bitmap): List<OcrLine> {
        return linesOf(recognizer.process(InputImage.fromBitmap(bmp, 0)).await())
    }

    private suspend fun recognise(recognizer: TextRecognizer, bmp: Bitmap, reference: Long): ParseResult =
        ScreenshotParser.parse(readLines(recognizer, bmp), bmp.width, bmp.height, reference)

    private suspend fun refineAmounts(recognizer: TextRecognizer, bmp: Bitmap, entries: List<ParsedEntry>): List<ParsedEntry> =
        entries.map { e ->
            if (e.rowHeight <= 0f) return@map e
            val x0 = (bmp.width * 0.58f).toInt().coerceIn(0, bmp.width - 8)
            val y0 = (e.rowTop - 6f).toInt().coerceAtLeast(0)
            val y1 = (e.rowTop + e.rowHeight * 0.45f).toInt().coerceAtMost(bmp.height)
            if (y1 - y0 < 10) return@map e
            val big = try {
                val crop = Bitmap.createBitmap(bmp, x0, y0, bmp.width - x0, y1 - y0)
                val up = Bitmap.createScaledBitmap(crop, crop.width * 3, crop.height * 3, true)
                if (isDark(up)) invert(up) else up
            } catch (ex: Exception) {
                return@map e
            }
            val found = ScreenshotParser.amountFromCrop(readLines(recognizer, big)) ?: return@map e
            val v = found.first ?: return@map e
            when {
                e.amount == null -> e.copy(amount = v, uncertain = found.second)
                e.amount == v -> e.copy(uncertain = false)            // both reads agree -> trustworthy
                else -> e.copy(amount = v, uncertain = true)          // reads differ -> use the zoomed one, ask the user to verify
            }
        }

    private fun isDark(b: Bitmap): Boolean {
        var sum = 0L
        var n = 0
        val stepX = maxOf(1, b.width / 20)
        val stepY = maxOf(1, b.height / 20)
        var y = 0
        while (y < b.height) {
            var x = 0
            while (x < b.width) {
                val p = b.getPixel(x, y)
                sum += (((p shr 16) and 0xFF) + ((p shr 8) and 0xFF) + (p and 0xFF)) / 3
                n++
                x += stepX
            }
            y += stepY
        }
        return n > 0 && sum / n < 110
    }

    private fun decode(ctx: Context, uri: Uri): Bitmap? = try {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        ctx.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        var sample = 1
        while (bounds.outWidth / sample > 2600) sample *= 2
        val opts = BitmapFactory.Options().apply { inSampleSize = sample }
        ctx.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) }
    } catch (e: Exception) {
        null
    }

    private fun invert(src: Bitmap): Bitmap {
        val out = Bitmap.createBitmap(src.width, src.height, Bitmap.Config.ARGB_8888)
        val paint = Paint()
        paint.colorFilter = ColorMatrixColorFilter(
            ColorMatrix(
                floatArrayOf(
                    -1f, 0f, 0f, 0f, 255f,
                    0f, -1f, 0f, 0f, 255f,
                    0f, 0f, -1f, 0f, 255f,
                    0f, 0f, 0f, 1f, 0f
                )
            )
        )
        Canvas(out).drawBitmap(src, 0f, 0f, paint)
        return out
    }
}
