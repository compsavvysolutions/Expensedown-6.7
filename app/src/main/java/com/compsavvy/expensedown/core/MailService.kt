package com.compsavvy.expensedown.core

import android.content.Context
import com.compsavvy.expensedown.data.UserPrefs
import com.compsavvy.expensedown.mail.SmtpClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class MailResult(val ok: Boolean, val error: String? = null)

/**
 * Sends e-mail from the user's own mailbox over SMTP with an app password: no server of ours, no API key.
 * Gmail: create an "App password" at myaccount.google.com/apppasswords (needs 2-step verification).
 */
object MailService {
    fun smtpFor(email: String): SmtpClient.Config? {
        val d = email.substringAfter('@', "").lowercase()
        val c = SmtpClient.Config()
        when {
            d == "gmail.com" || d == "googlemail.com" -> { c.host = "smtp.gmail.com"; c.port = 465; c.ssl = true }
            d == "outlook.com" || d == "hotmail.com" || d == "live.com" || d.endsWith(".outlook.com") -> {
                c.host = "smtp-mail.outlook.com"; c.port = 587; c.ssl = false; c.startTls = true
            }
            d.startsWith("yahoo.") || d == "ymail.com" -> { c.host = "smtp.mail.yahoo.com"; c.port = 465; c.ssl = true }
            else -> return null
        }
        return c
    }

    fun friendly(e: Exception): String {
        val m = e.message.orEmpty()
        return when {
            m.contains("535") || m.contains("534") || m.contains("Username and Password") ->
                "The mail server rejected the app password. Create a new App password and paste it again."
            m.contains("Unable to resolve") || m.contains("timed out") || m.contains("Network") || m.contains("connect") ->
                "No internet connection to the mail server."
            else -> "Could not send the e-mail: " + m.take(120)
        }
    }

    suspend fun send(
        ctx: Context, to: String, subject: String, body: String,
        attachments: List<SmtpClient.Attachment> = emptyList()
    ): MailResult = withContext(Dispatchers.IO) {
        val s = UserPrefs.get(ctx).value
        val pw = SecretStore.decrypt(s.mailSecret)
            ?: return@withContext MailResult(false, "No app password saved yet.")
        val cfg = smtpFor(s.email)
            ?: return@withContext MailResult(false, "Automatic e-mail supports Gmail, Outlook and Yahoo addresses.")
        cfg.user = s.email
        cfg.password = pw
        try {
            SmtpClient.send(cfg, s.email, to, subject, body, attachments)
            MailResult(true)
        } catch (e: Exception) {
            MailResult(false, friendly(e))
        }
    }
}
