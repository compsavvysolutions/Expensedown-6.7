package com.compsavvy.expensedown.core

import java.util.Calendar
import java.util.Locale
import kotlin.math.abs

/** One recognised word with its pixel box. */
data class OcrWord(val text: String, val left: Float, val top: Float, val right: Float, val bottom: Float) {
    val cx: Float get() = (left + right) / 2f
    val cy: Float get() = (top + bottom) / 2f
    val height: Float get() = bottom - top
}

/** x-centres of the Debit / Credit / Balance column headings found on a statement page. */
data class StatementColumns(val debit: Float?, val credit: Float?, val balance: Float?)

data class StatementResult(val entries: List<ParsedEntry>, val skipped: Int, val columns: StatementColumns?)

/**
 * Reads statement-style documents (PhonePe / Google Pay / Paytm PDF statements, bank statements):
 * a row starts with a date; following rows (transaction id, UTR, "Paid by"...) belong to it.
 * Direction comes from Debit/Credit words, from the Withdrawal / Deposit column the amount sits in, or from the change in
 * the running balance. Failed or reversed rows are skipped.
 */
object StatementParser {
    private val MON = listOf("jan", "feb", "mar", "apr", "may", "jun", "jul", "aug", "sep", "oct", "nov", "dec")
    private const val M = "jan|feb|mar|apr|may|jun|jul|aug|sep|oct|nov|dec"
    private val P_ISO = Regex("""\b(\d{4})-(\d{2})-(\d{2})\b""")
    private val P_MDY = Regex("""\b($M)[a-z]*\.?\s+(\d{1,2}),?\s+(\d{4})\b""", RegexOption.IGNORE_CASE)
    private val P_DMY = Regex("""\b(\d{1,2})[\s\-/.]*($M)[a-z]*[\s\-/.,]*(\d{4}|\d{2})?\b""", RegexOption.IGNORE_CASE)
    private val P_NUM = Regex("""\b(\d{1,2})[/\-.](\d{1,2})[/\-.](\d{4}|\d{2})\b""")
    private val AMT = Regex("""^(?:₹|rs\.?|inr)?\s*((?:\d{1,3}(?:,\d{2,3})+|\d+)(?:\.\d{1,2})?)$""", RegexOption.IGNORE_CASE)
    private val CUR_ONLY = Regex("""^(₹|rs\.?|inr)$""", RegexOption.IGNORE_CASE)
    private val CUR_PREFIX = Regex("""^(₹|rs\.?|inr)""", RegexOption.IGNORE_CASE)
    private val KW_D = Regex("""^(withdrawal|debit|dr)\b""", RegexOption.IGNORE_CASE)
    private val KW_C = Regex("""^(deposit|credit|cr)\b""", RegexOption.IGNORE_CASE)
    private val KW_B = Regex("""^(closing|balance)""", RegexOption.IGNORE_CASE)
    private val SKIP = Regex("""(statement|opening balance|closing balance|page \d|total|date\s+narration|transaction details)""", RegexOption.IGNORE_CASE)
    private val PAGE = Regex("""page \d""", RegexOption.IGNORE_CASE)
    private val FAILED = Regex("""\b(failed|declined|reversed|unsuccessful)\b""", RegexOption.IGNORE_CASE)
    private val DC = Regex("""\b(debit|credit)\b""", RegexOption.IGNORE_CASE)
    private val CREDIT_HINT = Regex("""\b(received from|payment from|salary|refund|interest)\b""", RegexOption.IGNORE_CASE)
    private val END = """(?=\s+(?:debit|credit|rs\.?|₹|inr)\b|\s+\d|$)"""
    private val PAID = Regex("""\b(?:paid to|payment to|sent to|money sent to)\s+(.+?)$END""", RegexOption.IGNORE_CASE)
    private val RECV = Regex("""\b(?:received from|payment from|money received from)\s+(.+?)$END""", RegexOption.IGNORE_CASE)
    private val UPI = Regex("""\bUPI[-/]([^-/@]+?)(?:[-/@]|$)""", RegexOption.IGNORE_CASE)
    private val NEFT = Regex("""\b(?:NEFT|IMPS|RTGS)[-/ ]+(?:[A-Z0-9]+[-/ ]+)?([A-Za-z][A-Za-z .]{3,})""")
    private val HINT = Regex("""(statement|narration|withdrawal|deposit|closing balance|transaction details|txn date)""", RegexOption.IGNORE_CASE)

    /** True when the page text looks like a statement rather than an app's history list. */
    fun looksLikeStatement(allText: String): Boolean = HINT.containsMatchIn(allText)

    private class Row(val words: List<OcrWord>) {
        val text: String = words.joinToString(" ") { it.text }
    }

    private class Tok(val value: Double, val cx: Float, val strong: Boolean)

    private fun noon(y: Int, m: Int, d: Int): Long {
        val c = Calendar.getInstance()
        c.clear()
        c.set(y, m - 1, d, 12, 0, 0)
        return c.timeInMillis
    }

    /** Returns the date (noon, local) found in [text], or null. */
    fun findDate(text: String, ref: Long): Long? {
        P_ISO.find(text)?.let { return noon(it.groupValues[1].toInt(), it.groupValues[2].toInt(), it.groupValues[3].toInt()) }
        P_MDY.find(text)?.let {
            return noon(it.groupValues[3].toInt(), MON.indexOf(it.groupValues[1].lowercase(Locale.ROOT).take(3)) + 1, it.groupValues[2].toInt())
        }
        P_DMY.find(text)?.let { m ->
            val y = m.groupValues[3]
            val month = MON.indexOf(m.groupValues[2].lowercase(Locale.ROOT).take(3)) + 1
            val day = m.groupValues[1].toInt()
            val refYear = Calendar.getInstance().also { it.timeInMillis = ref }.get(Calendar.YEAR)
            val yr = if (y.isEmpty()) refYear else if (y.length == 4) y.toInt() else 2000 + y.toInt()
            var ms = noon(yr, month, day.coerceIn(1, 31))
            if (y.isEmpty() && ms > ref + 36L * 3_600_000L) ms = noon(yr - 1, month, day.coerceIn(1, 31))
            return ms
        }
        P_NUM.find(text)?.let { m ->
            val d = m.groupValues[1].toInt()
            val mo = m.groupValues[2].toInt()
            val y = m.groupValues[3].toInt().let { if (it > 99) it else 2000 + it }
            if (mo in 1..12 && d in 1..31) return noon(y, mo, d)
        }
        return null
    }

    private fun groupRows(words: List<OcrWord>): List<Row> {
        if (words.isEmpty()) return emptyList()
        val hs = words.map { it.height }.sorted()
        val mh = hs[hs.size / 2]
        val groups = ArrayList<MutableList<OcrWord>>()
        val centres = ArrayList<Float>()
        for (w in words.sortedBy { it.cy }) {
            if (groups.isNotEmpty() && abs(centres.last() - w.cy) < 0.6f * mh) {
                groups.last().add(w)
                centres[centres.size - 1] = groups.last().map { it.cy }.average().toFloat()
            } else {
                groups.add(mutableListOf(w))
                centres.add(w.cy)
            }
        }
        return groups.map { g -> Row(g.sortedBy { it.left }) }
    }

    private fun amountTokens(row: Row, width: Float): List<Tok> {
        val out = ArrayList<Tok>()
        val ws = row.words
        for ((i, w) in ws.withIndex()) {
            val t = w.text.trim('|', ',', ';')
            val m = AMT.matchEntire(t)
            if (m == null) {
                if (CUR_ONLY.matches(t) && i + 1 < ws.size) {
                    val m2 = AMT.matchEntire(ws[i + 1].text)
                    if (m2 != null) out.add(Tok(m2.groupValues[1].replace(",", "").toDouble(), ws[i + 1].cx, true))
                }
                continue
            }
            val raw = m.groupValues[1]
            val v = raw.replace(",", "").toDoubleOrNull() ?: continue
            val strong = CUR_PREFIX.containsMatchIn(t) || raw.contains('.')
            if (!strong && !(w.cx > 0.55f * width && raw.replace(",", "").length <= 7)) continue
            out.add(Tok(v, w.cx, strong))
        }
        return out
    }

    private fun findColumns(rows: List<Row>): StatementColumns? {
        for (r in rows) {
            var d: Float? = null
            var c: Float? = null
            var b: Float? = null
            for (w in r.words) {
                if (KW_D.containsMatchIn(w.text) && d == null) d = w.cx
                else if (KW_C.containsMatchIn(w.text) && c == null) c = w.cx
                else if (KW_B.containsMatchIn(w.text) && b == null) b = w.cx
            }
            val n = listOf(d, c, b).count { it != null }
            if (n >= 2 && (d != null || c != null)) return StatementColumns(d, c, b)
        }
        return null
    }

    private fun merchantFrom(text: String, income: Boolean): String? {
        val m = (if (income) RECV else PAID).find(text) ?: (if (income) PAID else RECV).find(text)
        if (m != null) return tidy(m.groupValues[1])
        UPI.find(text)?.let { u ->
            if (Regex("[A-Za-z]{3}").containsMatchIn(u.groupValues[1])) return titleCase(tidy(u.groupValues[1]))
        }
        NEFT.find(text)?.let { return tidy(it.groupValues[1]) }
        return null
    }

    private fun tidy(s: String) = s.trim().trimEnd(',', '.', ';', '-', ' ', '|')

    private fun titleCase(s: String) =
        s.lowercase(Locale.ROOT).split(' ').joinToString(" ") { w -> w.replaceFirstChar { c -> c.uppercase() } }

    fun parse(words: List<OcrWord>, width: Float, ref: Long, columnsIn: StatementColumns? = null): StatementResult {
        val rows = groupRows(words)
        val cols = findColumns(rows) ?: columnsIn

        class Block(val date: Long, val rows: MutableList<Row>)
        val blocks = ArrayList<Block>()
        var cur: Block? = null
        for (r in rows) {
            val leftText = r.words.filter { it.left < 0.42f * width }.joinToString(" ") { it.text }
            val date = findDate(leftText, ref)
            val skip = SKIP.containsMatchIn(r.text)
            if (date != null && !skip) {
                cur = Block(date, mutableListOf(r))
                blocks.add(cur)
            } else if (cur != null && !skip) {
                cur.rows.add(r)
            } else if (skip && PAGE.containsMatchIn(r.text)) {
                cur = null
            }
        }

        val out = ArrayList<ParsedEntry>()
        var skipped = 0
        var prevBal: Double? = null
        for (b in blocks) {
            val text = b.rows.joinToString(" ") { it.text }
            if (FAILED.containsMatchIn(text)) {
                skipped++
                continue
            }
            val toks = b.rows.take(2).flatMap { amountTokens(it, width) }
            val strong = toks.filter { it.strong }
            val use = if (strong.isNotEmpty()) strong else toks
            if (use.isEmpty()) continue
            var income: Boolean? = null
            var amount: Double? = null
            var bal: Double? = null
            if (cols != null) {
                for (t in use) {
                    val named = listOf("d" to cols.debit, "c" to cols.credit, "b" to cols.balance).filter { it.second != null }
                    val k = named.minByOrNull { abs(t.cx - it.second!!) }?.first ?: continue
                    if (k == "b") bal = t.value
                    else if (amount == null) {
                        amount = t.value
                        income = (k == "c")
                    }
                }
            }
            if (amount == null) {
                amount = use[0].value
                if (use.size >= 2) bal = use.last().value
            }
            if (income == null) {
                val dc = DC.find(text)
                val pb = prevBal
                income = when {
                    dc != null -> dc.groupValues[1].lowercase(Locale.ROOT) == "credit"
                    pb != null && bal != null && abs((bal - pb) - amount) < 0.011 -> true
                    pb != null && bal != null && abs((pb - bal) - amount) < 0.011 -> false
                    CREDIT_HINT.containsMatchIn(text) -> true
                    else -> false
                }
            }
            if (bal != null) prevBal = bal
            val merchant = merchantFrom(text, income)
            out.add(
                ParsedEntry(
                    merchant = merchant ?: "Unknown", amount = amount, income = income,
                    dateMillis = b.date, uncertain = merchant == null
                )
            )
        }
        return StatementResult(out, skipped, cols)
    }
}
