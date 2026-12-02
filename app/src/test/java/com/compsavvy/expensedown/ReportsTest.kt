package com.compsavvy.expensedown

import com.compsavvy.expensedown.core.*
import com.compsavvy.expensedown.data.Settings
import com.compsavvy.expensedown.data.Txn
import com.compsavvy.expensedown.work.ReportScheduler
import org.junit.Assert.*
import org.junit.Test
import java.util.Calendar

class ReportsTest {
    private fun at(month: Int, day: Int, hour: Int = 12) =
        Calendar.getInstance().apply { set(2026, month, day, hour, 0, 0); set(Calendar.MILLISECOND, 0) }.timeInMillis

    private fun tx(a: Double, type: String, name: String, cat: String, ms: Long) =
        Txn(amount = a, type = type, merchant = name, category = cat, dateMillis = ms)

    @Test fun dailyReportTotalsAndTexts() {
        val now = at(Calendar.NOVEMBER, 29)
        val all = listOf(
            tx(300.0, "EXPENSE", "D Mart", "Groceries", now),
            tx(200.0, "EXPENSE", "Lunch", "Food & Dining", now),
            tx(1000.0, "INCOME", "Salary", "Salary", now),
            tx(999.0, "EXPENSE", "Old bill", "Others", at(Calendar.NOVEMBER, 20))
        )
        val r = ReportBuilder.daily(now, all, 2, Settings(name = "Navid"), now)
        assertTrue(r.text.contains("Spent      ₹500"))
        assertTrue(r.text.contains("Received   ₹1,000"))
        assertTrue(r.text.contains("Entries    3"))
        assertTrue(r.text.contains("Hello Navid"))
        assertTrue(r.text.contains("(60%)"))
        assertTrue(r.text.contains("2 entries are waiting"))
        assertTrue(r.subject.contains("₹500"))
        assertTrue(r.whatsapp.contains("*₹500*"))
        assertTrue(r.whatsapp.contains("2 waiting"))
        assertTrue(r.csv.lines().size >= 4)
    }

    @Test fun receivedMoneyIsNotSpending() {
        val now = at(Calendar.NOVEMBER, 29)
        val r = ReportBuilder.daily(now, listOf(tx(7400.0, "INCOME", "Sarang", "Other Income", now)), 0, Settings(), now)
        assertTrue(r.text.contains("Spent      ₹0"))
        assertTrue(r.text.contains("Received   ₹7,400"))
    }

    @Test fun whatsAppNumbers() {
        assertEquals("919876543210", ReportBuilder.waNumber("98765 43210"))
        assertEquals("919876543210", ReportBuilder.waNumber("+91 98765-43210"))
        assertEquals("919876543210", ReportBuilder.waNumber("09876543210"))
        assertEquals("919876543210", ReportBuilder.waNumber("00919876543210"))
    }

    @Test fun welcomeMail() {
        val (subject, body) = ReportBuilder.welcome("Navid", "navid@gmail.com", true, 21, 0)
        assertTrue(subject.contains("Welcome"))
        assertTrue(body.contains("navid@gmail.com"))
        assertTrue(body.contains("21:00"))
    }

    @Test fun insights() {
        val now = at(Calendar.NOVEMBER, 20)
        val all = listOf(
            tx(500.0, "EXPENSE", "D Mart", "Groceries", at(Calendar.NOVEMBER, 5)),
            tx(300.0, "EXPENSE", "Lunch", "Food & Dining", at(Calendar.NOVEMBER, 10))
        )
        val lines = Insights.build(all, Settings(monthlyLimit = 1000.0), now)
        assertTrue(lines.any { it.contains("Groceries is your biggest spend: ₹500 (62%)") })
        assertTrue(lines.any { it.contains("about ₹40 per day") })
        assertTrue(lines.any { it.contains("about ₹1,200 by month end") })
        assertTrue(lines.any { it.contains("₹200 above your monthly limit") })
        assertTrue(Insights.build(emptyList(), Settings(), now).isEmpty())
    }

    @Test fun schedulerDelay() {
        val now = at(Calendar.NOVEMBER, 29, 20)
        assertEquals(3_600_000L, ReportScheduler.delayUntil(21, 0, now))
        assertEquals(23 * 3_600_000L, ReportScheduler.delayUntil(19, 0, now))
    }

    @Test fun backupRoundTrip() {
        val list = listOf(tx(39.0, "EXPENSE", "Nandini \"Super\" Mart", "Groceries", at(Calendar.NOVEMBER, 18)))
        val back = Backup.fromJson(Backup.toJson(list))
        assertEquals(1, back.size)
        assertEquals("Nandini \"Super\" Mart", back[0].merchant)
        assertEquals(39.0, back[0].amount, 0.001)
    }

    @Test fun smtpProviders() {
        assertEquals("smtp.gmail.com", MailService.smtpFor("a@gmail.com")!!.host)
        assertEquals(587, MailService.smtpFor("a@outlook.com")!!.port)
        assertNull(MailService.smtpFor("a@company.in"))
    }
}
