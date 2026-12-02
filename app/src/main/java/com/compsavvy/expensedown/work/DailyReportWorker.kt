package com.compsavvy.expensedown.work

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.compsavvy.expensedown.core.MailService
import com.compsavvy.expensedown.core.ReportBuilder
import com.compsavvy.expensedown.data.AppDb
import com.compsavvy.expensedown.data.UserPrefs
import com.compsavvy.expensedown.mail.SmtpClient
import java.util.Calendar
import java.util.concurrent.TimeUnit

/** Runs once a day at the chosen time: e-mails the report (automatic) and offers it on WhatsApp (one tap). */
class DailyReportWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result {
        val app = applicationContext
        val s = UserPrefs.get(app).value
        if (!s.registered || !(s.dailyEmail || s.dailyWhatsApp)) return Result.success()
        val dao = AppDb.get(app).dao()
        val now = System.currentTimeMillis()
        val report = ReportBuilder.daily(now, dao.allConfirmed(), dao.pendingCount(), s, now)

        if (s.dailyWhatsApp && s.phone.isNotBlank()) Notifier.postWhatsAppReminder(app, s.phone, report.whatsapp)

        if (s.dailyEmail && s.email.isNotBlank()) {
            val csv = ("\uFEFF" + report.csv).toByteArray(Charsets.UTF_8)
            val r = MailService.send(app, s.email, report.subject, report.text, listOf(SmtpClient.Attachment("expencedown-today.csv", "text/csv", csv)))
            if (!r.ok) return if (runAttemptCount < 3) Result.retry() else Result.success()
        }
        return Result.success()
    }
}

object ReportScheduler {
    private const val NAME = "daily_report"

    fun delayUntil(hour: Int, minute: Int, now: Long): Long {
        val c = Calendar.getInstance()
        c.timeInMillis = now
        c.set(Calendar.HOUR_OF_DAY, hour)
        c.set(Calendar.MINUTE, minute)
        c.set(Calendar.SECOND, 0)
        c.set(Calendar.MILLISECOND, 0)
        if (c.timeInMillis <= now) c.add(Calendar.DAY_OF_YEAR, 1)
        return c.timeInMillis - now
    }

    /** (Re)schedules or cancels the daily job according to the current settings. */
    fun apply(ctx: Context) {
        val s = UserPrefs.get(ctx).value
        val wm = WorkManager.getInstance(ctx)
        if (!s.registered || !(s.dailyEmail || s.dailyWhatsApp)) {
            wm.cancelUniqueWork(NAME)
            return
        }
        val req = PeriodicWorkRequestBuilder<DailyReportWorker>(24, TimeUnit.HOURS)
            .setInitialDelay(delayUntil(s.reportHour, s.reportMinute, System.currentTimeMillis()), TimeUnit.MILLISECONDS)
            .build()
        wm.enqueueUniquePeriodicWork(NAME, ExistingPeriodicWorkPolicy.UPDATE, req)
    }
}
