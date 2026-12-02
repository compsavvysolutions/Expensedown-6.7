package com.compsavvy.expensedown.core

import com.compsavvy.expensedown.data.Settings
import com.compsavvy.expensedown.data.Txn
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class DailyReport(val subject: String, val text: String, val whatsapp: String, val csv: String)

/** Builds the e-mail / WhatsApp texts. Pure functions, easy to test. */
object ReportBuilder {
    fun daily(dayMs: Long, all: List<Txn>, pending: Int, s: Settings, now: Long): DailyReport {
        val from = Times.startOfDay(dayMs)
        val to = Times.addDays(from, 1)
        val today = all.filter { it.dateMillis in from until to }
        val spent = today.filter { it.type == "EXPENSE" }.sumOf { it.amount }
        val got = today.filter { it.type == "INCOME" }.sumOf { it.amount }
        val slices = Stats.slices(today.filter { it.type == "EXPENSE" })
        val monthSpent = Stats.expenseSum(all, Times.startOfMonth(dayMs), Times.addMonths(Times.startOfMonth(dayMs), 1))
        val dayLabel = SimpleDateFormat("EEEE, dd MMM yyyy", Locale.getDefault()).format(Date(dayMs))
        val shortLabel = SimpleDateFormat("dd MMM yyyy", Locale.getDefault()).format(Date(dayMs))
        val dash = Stats.dashboard(all, s, dayMs)
        val alerts = dash.limits.filter { it.level > 0 }.map {
            if (it.level == 2) "${it.label} limit exceeded by ${Fmt.money(it.spent - it.limit)}"
            else "${it.label} limit: ${(it.ratio * 100).toInt()}% used"
        }

        val t = StringBuilder()
        t.append("ExpenceDown - Daily report\n").append(dayLabel).append("\n\n")
        t.append("Hello ").append(s.name.ifBlank { "there" }).append(",\n\n")
        t.append("TODAY\n")
        t.append("Spent      ").append(Fmt.money(spent)).append('\n')
        t.append("Received   ").append(Fmt.money(got)).append('\n')
        t.append("Entries    ").append(today.size).append("\n\n")
        if (slices.isNotEmpty()) {
            t.append("BY CATEGORY\n")
            slices.take(6).forEach { sl ->
                t.append(Categories.find(sl.label).emoji).append(' ').append(sl.label).append("  ")
                    .append(Fmt.money(sl.value)).append("  (").append((sl.value / spent * 100).toInt()).append("%)\n")
            }
            t.append('\n')
        }
        if (today.isNotEmpty()) {
            t.append("TRANSACTIONS\n")
            today.take(30).forEach { e ->
                t.append(if (e.type == "INCOME") "+ " else "- ").append(Fmt.money(e.amount)).append("  ")
                    .append(e.merchant).append("  (").append(e.category).append(")\n")
            }
            if (today.size > 30) t.append("... and ").append(today.size - 30).append(" more (see attached CSV)\n")
            t.append('\n')
        } else t.append("No entries were recorded today.\n\n")
        t.append("THIS MONTH\nSpent so far  ").append(Fmt.money(monthSpent)).append('\n')
        alerts.forEach { t.append("! ").append(it).append('\n') }
        if (pending > 0) t.append("\n").append(pending).append(" entries are waiting for your approval - open ExpenceDown > Review.\n")
        t.append("\n-- Sent automatically by ExpenceDown (Compsavvy)\n")

        val w = StringBuilder()
        w.append("📊 *ExpenceDown* – ").append(shortLabel).append('\n')
        w.append("Spent: *").append(Fmt.money(spent)).append("*   Received: ").append(Fmt.money(got)).append('\n')
        slices.take(4).forEach { sl -> w.append(Categories.find(sl.label).emoji).append(' ').append(sl.label).append(' ').append(Fmt.money(sl.value)).append('\n') }
        w.append("Month so far: ").append(Fmt.money(monthSpent)).append('\n')
        alerts.forEach { w.append("⚠️ ").append(it).append('\n') }
        if (pending > 0) w.append("⏳ ").append(pending).append(" waiting for approval\n")

        return DailyReport(
            subject = "ExpenceDown daily report - $shortLabel - Spent ${Fmt.money(spent)}",
            text = t.toString(), whatsapp = w.toString().trim(), csv = Export.csv(today)
        )
    }

    fun welcome(name: String, email: String, dailyOn: Boolean, hour: Int, minute: Int): Pair<String, String> {
        val time = String.format(Locale.US, "%02d:%02d", hour, minute)
        val body = "Hello ${name.ifBlank { "there" }},\n\n" +
            "Welcome to ExpenceDown by Compsavvy! You are signed in with $email.\n\n" +
            (if (dailyOn) "Your daily expense report will be e-mailed to this address every day at $time.\n"
            else "Turn on 'Daily e-mail report' in Profile > E-mail & WhatsApp reports to receive a daily summary here.\n") +
            "\nTips:\n- Add expenses by voice in any language (centre mic button)\n" +
            "- Upload payment screenshots or PDF statements on the Scan tab\n- Approve imported entries in Review\n\n" +
            "-- ExpenceDown (Compsavvy) - where technology meets business\n"
        return "Welcome to ExpenceDown" to body
    }

    /** WhatsApp wants the number with country code and digits only; a bare 10-digit number is treated as Indian. */
    fun waNumber(phone: String): String {
        var d = phone.filter { it.isDigit() }
        if (d.startsWith("00")) d = d.substring(2)
        if (d.length == 11 && d.startsWith("0")) d = d.substring(1)
        if (d.length == 10) d = "91$d"
        return d
    }
}
