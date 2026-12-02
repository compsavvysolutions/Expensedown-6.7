package com.compsavvy.expensedown.core

import android.content.Context
import android.net.Uri
import java.text.SimpleDateFormat
import java.util.Locale

/**
 * Relative dates on a screenshot ("1 day ago", "Today") are counted from the moment the screenshot was taken,
 * not from today. This finds that moment from the image file (EXIF, gallery date, file date).
 */
object ImageDates {
    fun referenceTime(ctx: Context, uri: Uri): Long? {
        val now = System.currentTimeMillis()
        fun ok(t: Long) = t > 0L && t <= now + 3_600_000L && t >= now - 400L * 86_400_000L

        try {
            ctx.contentResolver.openInputStream(uri)?.use { s ->
                val ex = android.media.ExifInterface(s)
                val d = ex.getAttribute(android.media.ExifInterface.TAG_DATETIME_ORIGINAL)
                    ?: ex.getAttribute(android.media.ExifInterface.TAG_DATETIME)
                if (d != null) {
                    val t = SimpleDateFormat("yyyy:MM:dd HH:mm:ss", Locale.US).parse(d)?.time
                    if (t != null && ok(t)) return t
                }
            }
        } catch (e: Exception) {
            // no EXIF - try the next source
        }
        try {
            ctx.contentResolver.query(uri, null, null, null, null)?.use { c ->
                if (c.moveToFirst()) {
                    val cols = listOf("datetaken" to 1L, "date_modified" to 1000L, "date_added" to 1000L, "last_modified" to 1L)
                    for ((col, mult) in cols) {
                        val i = c.getColumnIndex(col)
                        if (i >= 0 && !c.isNull(i)) {
                            val t = c.getLong(i) * mult
                            if (ok(t)) return t
                        }
                    }
                }
            }
        } catch (e: Exception) {
            // ignore
        }
        return null
    }
}
