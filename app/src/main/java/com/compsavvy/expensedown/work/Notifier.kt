package com.compsavvy.expensedown.work

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.compsavvy.expensedown.MainActivity
import com.compsavvy.expensedown.R
import com.compsavvy.expensedown.core.Fmt
import com.compsavvy.expensedown.core.ReportBuilder
import com.compsavvy.expensedown.core.Stats
import com.compsavvy.expensedown.core.Times
import com.compsavvy.expensedown.data.AppDb
import com.compsavvy.expensedown.data.UserPrefs

object Notifier {
    private const val CH_REPORT = "daily_report"
    private const val CH_ALERT = "limit_alert"

    fun ensureChannels(ctx: Context) {
        if (Build.VERSION.SDK_INT >= 26) {
            val nm = ctx.getSystemService(NotificationManager::class.java)
            nm.createNotificationChannel(NotificationChannel(CH_REPORT, "Daily report", NotificationManager.IMPORTANCE_DEFAULT))
            nm.createNotificationChannel(NotificationChannel(CH_ALERT, "Limit alerts", NotificationManager.IMPORTANCE_HIGH))
        }
    }

    fun canNotify(ctx: Context): Boolean = NotificationManagerCompat.from(ctx).areNotificationsEnabled()

    /** wa.me link: opens the WhatsApp chat with the number and the text already typed. Needs no API key. */
    fun whatsAppIntent(phone: String, text: String): Intent {
        val uri = Uri.parse("https://wa.me/${ReportBuilder.waNumber(phone)}?text=${Uri.encode(text)}")
        return Intent(Intent.ACTION_VIEW, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }

    /**
     * WhatsApp cannot be sent from an app without its paid Business API (or an accessibility hack that Android and
     * WhatsApp block), so every day at the chosen time a notification offers the finished report: one tap opens
     * WhatsApp ready to send.
     */
    fun postWhatsAppReminder(ctx: Context, phone: String, text: String) {
        if (!canNotify(ctx)) return
        ensureChannels(ctx)
        val send = PendingIntent.getActivity(ctx, 21, whatsAppIntent(phone, text), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val open = PendingIntent.getActivity(ctx, 22, Intent(ctx, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val n = NotificationCompat.Builder(ctx, CH_REPORT)
            .setSmallIcon(R.drawable.ic_notif)
            .setContentTitle("Today's expense report is ready")
            .setContentText("Tap to send it on WhatsApp")
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setContentIntent(send)
            .setAutoCancel(true)
            .addAction(0, "Open ExpenceDown", open)
            .build()
        try {
            NotificationManagerCompat.from(ctx).notify(2101, n)
        } catch (e: SecurityException) {
            // notification permission revoked meanwhile
        }
    }

    /** Alerts once per day when a spending limit that the user set is exceeded. */
    suspend fun checkLimits(ctx: Context) {
        val prefs = UserPrefs.get(ctx)
        val s = prefs.value
        if (s.dailyLimit <= 0 && s.weeklyLimit <= 0 && s.monthlyLimit <= 0 && s.yearlyLimit <= 0) return
        val now = System.currentTimeMillis()
        val today = Times.startOfDay(now)
        if (s.lastLimitAlertDay == today || !canNotify(ctx)) return
        val all = AppDb.get(ctx).dao().allConfirmed()
        val over = Stats.dashboard(all, s, now).limits.firstOrNull { it.level == 2 } ?: return
        ensureChannels(ctx)
        val open = PendingIntent.getActivity(ctx, 23, Intent(ctx, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val n = NotificationCompat.Builder(ctx, CH_ALERT)
            .setSmallIcon(R.drawable.ic_notif)
            .setContentTitle("${over.label} limit exceeded")
            .setContentText("You have spent ${Fmt.money(over.spent)} of ${Fmt.money(over.limit)}")
            .setContentIntent(open)
            .setAutoCancel(true)
            .build()
        try {
            NotificationManagerCompat.from(ctx).notify(2102, n)
            prefs.update { it.copy(lastLimitAlertDay = today) }
        } catch (e: SecurityException) {
            // ignore
        }
    }
}
