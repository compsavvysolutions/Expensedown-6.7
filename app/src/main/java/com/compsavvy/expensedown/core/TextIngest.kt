package com.compsavvy.expensedown.core

import android.content.Context
import com.compsavvy.expensedown.data.UserPrefs

/** Message shown in the middle of the screen after an action finishes. */
data class CenterMessage(val ok: Boolean, val title: String, val lines: List<String>, val footer: String = "")

/** Turns any text (typed, spoken, shared from Gemini, pasted bank SMS) into stored entries. */
object TextIngest {
    data class Outcome(val drafts: List<Draft>, val result: IngestResult?)

    private val PAY_LIKE = Regex(
        """(?i)\b(upi|a/c|debited|credited|paid you|sent you)\b|\b(paid|received|sent)\s+(₹|rs)"""
    )

    suspend fun run(ctx: Context, text: String, source: String, forcePending: Boolean = false, langHint: String? = null): Outcome {
        val s = UserPrefs.get(ctx).value
        val now = System.currentTimeMillis()
        val upi = if (PAY_LIKE.containsMatchIn(text)) UpiTextParser.parse(text, now) else null
        val drafts: List<Draft> = if (upi != null) listOf(upi) else interpret(text, s.geminiKey, s.geminiModel, now, langHint)
        if (drafts.isEmpty()) return Outcome(emptyList(), null)
        return Outcome(drafts, Ingest.save(ctx, drafts, source, forcePending = forcePending))
    }

    /**
     * 1. optional Gemini key (never required)
     * 2. direct rules - digits and number words in English / Hindi / Marathi
     * 3. any other language: identify it and translate to English on the phone (ML Kit), then apply the same rules
     */
    private suspend fun interpret(text: String, key: String, model: String, now: Long, hint: String?): List<Draft> {
        if (key.isNotBlank()) {
            val g = GeminiClient.extract(text, key, model, now)
            if (!g.isNullOrEmpty()) return g
        }
        val direct = FreeTextParser.parse(text, now)
        val tag = hint?.substringBefore('-')?.takeIf { it.isNotBlank() } ?: OnDeviceTranslate.detect(text)
        if (direct.isNotEmpty() && (tag == null || tag in DIRECT_LANGS)) return direct
        val en = OnDeviceTranslate.toEnglish(text, tag) ?: return direct
        val viaEnglish = FreeTextParser.parse(en, now)
        if (viaEnglish.isEmpty()) return direct
        if (direct.size != viaEnglish.size) return viaEnglish
        // same number of entries: keep the original amounts, take meaning (income / expense, name) from the translation
        return direct.zip(viaEnglish).map { (d, e) ->
            d.copy(type = e.type, merchant = if (d.merchant.any { it in 'A'..'Z' || it in 'a'..'z' }) d.merchant else e.merchant)
        }
    }

    private val DIRECT_LANGS = setOf("en", "hi", "mr")

    fun message(o: Outcome): CenterMessage {
        val r = o.result ?: return CenterMessage(false, "No amount found", listOf("Try saying: “lunch 250 rupees”"))
        val shown = o.drafts.take(4).map { d ->
            (if (d.type == "INCOME") "+" else "-") + Fmt.money(d.amount) + "   " + d.merchant
        }
        val more = o.drafts.size - shown.size
        val lines = if (more > 0) shown + "+ $more more" else shown
        val n = o.drafts.size
        val title = if (n == 1) "Entry recorded" else "$n entries recorded"
        val footer = if (r.pending > 0) "${r.pending} waiting for your approval\nOpen ExpenceDown › Review" else "Added to your expenses"
        return CenterMessage(true, title, lines, footer)
    }
}
