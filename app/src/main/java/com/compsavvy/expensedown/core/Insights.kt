package com.compsavvy.expensedown.core

import com.compsavvy.expensedown.data.Settings
import com.compsavvy.expensedown.data.Txn
import java.util.Calendar

/** Short plain-language observations shown on the dashboard. */
object Insights {
    fun build(all: List<Txn>, s: Settings, now: Long): List<String> {
        val ms = Times.startOfMonth(now)
        val me = Times.addMonths(ms, 1)
        val exp = all.filter { it.type == "EXPENSE" && it.dateMillis in ms until me }
        if (exp.isEmpty()) return emptyList()
        val total = exp.sumOf { it.amount }
        val cal = Calendar.getInstance().also { it.timeInMillis = now }
        val day = cal.get(Calendar.DAY_OF_MONTH)
        val daysInMonth = cal.getActualMaximum(Calendar.DAY_OF_MONTH)
        val out = ArrayList<String>()

        Stats.slices(exp).firstOrNull()?.let {
            out.add("${Categories.find(it.label).emoji} ${it.label} is your biggest spend: ${Fmt.money(it.value)} (${(it.value / total * 100).toInt()}%)")
        }
        out.add("You spend about ${Fmt.money(total / day)} per day on average this month")

        val prevStart = Times.addMonths(ms, -1)
        val prevSame = Stats.expenseSum(all, prevStart, minOf(prevStart + (now - ms), ms))
        if (prevSame > 0) {
            val pct = ((total - prevSame) / prevSame * 100).toInt()
            out.add(if (pct >= 0) "📈 $pct% more than the same days last month" else "📉 ${-pct}% less than the same days last month - well done!")
        }
        if (day >= 5) {
            val projected = total / day * daysInMonth
            out.add("At this pace you will spend about ${Fmt.money(projected)} by month end")
            if (s.monthlyLimit > 0 && projected > s.monthlyLimit) {
                out.add("⚠️ That is ${Fmt.money(projected - s.monthlyLimit)} above your monthly limit")
            }
        }
        return out
    }
}
