@file:OptIn(ExperimentalMaterial3Api::class)

package com.compsavvy.expensedown.ui.screens

import android.Manifest
import android.accounts.AccountManager
import android.app.TimePickerDialog
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.compsavvy.expensedown.core.MailService
import com.compsavvy.expensedown.ui.*
import com.compsavvy.expensedown.work.Notifier
import com.compsavvy.expensedown.work.ReportScheduler
import kotlinx.coroutines.launch

@Composable
fun ReportsSetupScreen(vm: AppViewModel, onBack: () -> Unit) {
    val s by vm.settings.collectAsStateWithLifecycle()
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var pass by remember { mutableStateOf("") }
    var showPass by remember { mutableStateOf(false) }
    val hasPassword = s.mailSecret.isNotBlank()
    val provider = MailService.smtpFor(s.email) != null
    val time = String.format(java.util.Locale.US, "%02d:%02d", s.reportHour, s.reportMinute)

    val accountPicker = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        val acc = r.data?.getStringExtra(AccountManager.KEY_ACCOUNT_NAME)
        if (!acc.isNullOrBlank()) vm.updateSettings { it.copy(email = acc, googleLinked = true) }
    }
    val notifPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        if (!ok) vm.toast("Allow notifications so the WhatsApp reminder can appear")
    }

    fun setEmailDaily(on: Boolean) {
        if (on && !hasPassword) { vm.toast("Save your app password first"); return }
        vm.updateSettings { it.copy(dailyEmail = on) }
        ReportScheduler.apply(ctx)
    }
    fun setWhatsAppDaily(on: Boolean) {
        if (on && s.phone.isBlank()) { vm.toast("Add your mobile number in Profile first"); return }
        if (on && Build.VERSION.SDK_INT >= 33 && !Notifier.canNotify(ctx)) notifPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        vm.updateSettings { it.copy(dailyWhatsApp = on) }
        ReportScheduler.apply(ctx)
    }
    fun openWhatsApp() {
        scope.launch {
            val text = vm.todayReport().whatsapp
            try {
                ctx.startActivity(Notifier.whatsAppIntent(s.phone, text))
            } catch (e: Exception) {
                ctx.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text), "Share report"))
            }
        }
    }

    Column(Modifier.fillMaxSize().imePadding()) {
        ScreenHeader("E-mail & WhatsApp reports", "Your daily summary, automatically", onBack = onBack)
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {

            AppCard {
                Text("1. Your account", fontWeight = FontWeight.Bold, fontSize = 17.sp)
                Spacer(Modifier.height(6.dp))
                Text(if (s.email.isBlank()) "No e-mail yet" else s.email, fontWeight = FontWeight.SemiBold)
                Text(
                    if (s.googleLinked) "Google account linked ✓" else "Pick a Google account from this phone, or keep the e-mail you registered with.",
                    fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (s.email.isNotBlank() && !provider) {
                    Text("Automatic e-mail works with Gmail, Outlook and Yahoo addresses.", fontSize = 12.sp, color = MaterialTheme.colorScheme.error)
                }
                Spacer(Modifier.height(8.dp))
                OutlinedButton({
                    try {
                        accountPicker.launch(AccountManager.newChooseAccountIntent(null, null, arrayOf("com.google"), null, null, null, null))
                    } catch (e: Exception) { vm.toast("No Google account chooser available") }
                }, shape = RoundedCornerShape(14.dp)) {
                    Text("G", fontWeight = FontWeight.ExtraBold, color = androidx.compose.ui.graphics.Color(0xFF4285F4))
                    Spacer(Modifier.width(8.dp)); Text("Choose Google account")
                }
            }

            AppCard {
                Text("2. App password", fontWeight = FontWeight.Bold, fontSize = 17.sp)
                Text(
                    "Reports are sent from your own mailbox, so no one else sees them and no API key is needed. " +
                        "Google requires an App password for this: open myaccount.google.com/apppasswords (2-step verification must be on), " +
                        "create one named ExpenceDown and paste the 16 letters here.",
                    fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp)
                )
                TextButton({
                    try { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://myaccount.google.com/apppasswords"))) }
                    catch (e: Exception) { vm.toast("Open myaccount.google.com/apppasswords in your browser") }
                }) { Text("Open Google App passwords") }
                OutlinedTextField(
                    pass, { pass = it }, Modifier.fillMaxWidth(), singleLine = true,
                    label = { Text(if (hasPassword) "Saved ✓ (enter a new one to replace)" else "App password") },
                    visualTransformation = if (showPass) VisualTransformation.None else PasswordVisualTransformation(),
                    trailingIcon = { IconButton({ showPass = !showPass }) { Icon(if (showPass) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility, "Show") } }
                )
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button({
                        if (pass.isNotBlank()) {
                            vm.setMailPassword(pass)
                            pass = ""
                            vm.sendWelcomeMail()
                        }
                    }, Modifier.weight(1f), enabled = pass.isNotBlank(), shape = RoundedCornerShape(14.dp)) { Text("Save & send welcome mail", maxLines = 1, fontSize = 13.sp) }
                    if (hasPassword) OutlinedButton({ vm.setMailPassword("") ; vm.updateSettings { it.copy(dailyEmail = false) }; ReportScheduler.apply(ctx) }, shape = RoundedCornerShape(14.dp)) { Text("Remove") }
                }
            }

            AppCard {
                Text("3. Daily reports", fontWeight = FontWeight.Bold, fontSize = 17.sp)
                Row(Modifier.fillMaxWidth().padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Daily e-mail report", fontWeight = FontWeight.SemiBold)
                        Text("Sent automatically to ${s.email.ifBlank { "your e-mail" }} with a CSV of the day", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Switch(s.dailyEmail, { setEmailDaily(it) })
                }
                Row(Modifier.fillMaxWidth().padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Daily WhatsApp report", fontWeight = FontWeight.SemiBold)
                        Text("A notification with the report; one tap opens WhatsApp to +${com.compsavvy.expensedown.core.ReportBuilder.waNumber(s.phone)} ready to send", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Switch(s.dailyWhatsApp, { setWhatsAppDaily(it) })
                }
                Spacer(Modifier.height(10.dp))
                OutlinedButton({
                    TimePickerDialog(ctx, { _, h, m ->
                        vm.updateSettings { it.copy(reportHour = h, reportMinute = m) }
                        ReportScheduler.apply(ctx)
                    }, s.reportHour, s.reportMinute, false).show()
                }, Modifier.fillMaxWidth().height(48.dp), shape = RoundedCornerShape(14.dp)) {
                    Icon(Icons.Rounded.Schedule, null); Spacer(Modifier.width(8.dp)); Text("Send every day at $time")
                }
                Text(
                    "WhatsApp cannot be sent silently by an app: that needs the paid WhatsApp Business API. " +
                        "The reminder makes it a single tap. Exact timing can vary by a few minutes on battery-saving phones.",
                    fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 8.dp)
                )
            }

            AppCard {
                Text("Send now", fontWeight = FontWeight.Bold, fontSize = 17.sp)
                Spacer(Modifier.height(8.dp))
                Button({ vm.sendReportNow() }, Modifier.fillMaxWidth().height(48.dp), enabled = hasPassword && s.email.isNotBlank(), shape = RoundedCornerShape(14.dp)) {
                    Icon(Icons.Rounded.Email, null); Spacer(Modifier.width(8.dp)); Text("E-mail today's report")
                }
                Spacer(Modifier.height(8.dp))
                OutlinedButton({ openWhatsApp() }, Modifier.fillMaxWidth().height(48.dp), enabled = s.phone.isNotBlank(), shape = RoundedCornerShape(14.dp)) {
                    Icon(Icons.Rounded.Chat, null); Spacer(Modifier.width(8.dp)); Text("Send today's report on WhatsApp")
                }
            }
        }
    }
}
