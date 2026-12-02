package com.compsavvy.expensedown.ui

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.compsavvy.expensedown.core.*
import com.compsavvy.expensedown.data.*
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import java.io.File
import com.compsavvy.expensedown.mail.SmtpClient
import com.compsavvy.expensedown.work.Notifier
import com.compsavvy.expensedown.work.ReportScheduler
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

data class ImportSummary(
    val images: Int, val read: Int, val added: Int, val pending: Int,
    val failedSkipped: Int, val needCheck: Int, val duplicates: Int,
    val refDate: Long = 0L
)

sealed interface ImportUi {
    data object Idle : ImportUi
    data class Scanning(val current: Int, val total: Int, val uri: Uri?) : ImportUi
    data class Done(val summary: ImportSummary) : ImportUi
}

class AppViewModel(app: Application) : AndroidViewModel(app) {
    private val ctx = app.applicationContext
    val prefs = UserPrefs.get(ctx)
    private val dao = AppDb.get(ctx).dao()

    val settings: StateFlow<Settings> = prefs.flow
    val txns: StateFlow<List<Txn>> = dao.confirmed().stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val pending: StateFlow<List<Txn>> = dao.pending().stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val recurring: StateFlow<List<Recurring>> = dao.recurring().stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val dashboard: StateFlow<Dashboard> = combine(txns, settings) { t, s -> Stats.dashboard(t, s, System.currentTimeMillis()) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, Dashboard())

    val importUi = MutableStateFlow<ImportUi>(ImportUi.Idle)

    /** Optional manual "screenshot taken on" date. null = use each file's own date. */
    val importRef = MutableStateFlow<Long?>(null)
    fun setImportRef(ms: Long?) { importRef.value = ms }

    /** Buffered so a share that arrives before the UI is ready is not lost. Values are nav routes. */
    private val eventChannel = Channel<String>(Channel.BUFFERED)
    val events = eventChannel.receiveAsFlow()
    private val toastChannel = Channel<String>(Channel.BUFFERED)
    val toasts = toastChannel.receiveAsFlow()

    init {
        viewModelScope.launch { applyRecurring() }
    }

    fun toast(msg: String) { toastChannel.trySend(msg) }
    fun navigate(route: String) { eventChannel.trySend(route) }

    // ---------- profile & settings
    fun updateSettings(block: (Settings) -> Settings) = prefs.update(block)

    fun savePhoto(uri: Uri) = viewModelScope.launch {
        val path = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            try {
                val f = File(ctx.filesDir, "profile_${System.currentTimeMillis()}.jpg")
                ctx.contentResolver.openInputStream(uri)?.use { input -> f.outputStream().use { input.copyTo(it) } }
                prefs.value.photoPath.takeIf { it.isNotBlank() }?.let { File(it).delete() }
                f.absolutePath
            } catch (e: Exception) { null }
        }
        if (path != null) prefs.update { it.copy(photoPath = path) } else toast("Could not load that photo")
    }

    // ---------- entries
    suspend fun getTxn(id: Long): Txn? = dao.byId(id)

    fun save(t: Txn) = viewModelScope.launch {
        if (t.id == 0L) dao.insert(t) else dao.update(t)
        dao.saveRule(MerchantRule(Categorizer.key(t.merchant), t.category))
        checkLimits()
    }

    private suspend fun checkLimits() {
        try { Notifier.checkLimits(ctx) } catch (e: Exception) { /* alerts are optional */ }
    }

    fun delete(t: Txn) = viewModelScope.launch { dao.delete(t) }
    fun restore(t: Txn) = viewModelScope.launch { dao.insert(t.copy(id = 0)) }

    fun approve(t: Txn) = viewModelScope.launch {
        if (t.amount <= 0.0) return@launch
        dao.update(t.copy(pending = false, needsCheck = false, duplicateHint = false))
        dao.saveRule(MerchantRule(Categorizer.key(t.merchant), t.category))
        checkLimits()
    }

    fun approveAll() = viewModelScope.launch {
        val ok = pending.value.filter { it.amount > 0.0 }
        ok.forEach { dao.update(it.copy(pending = false, needsCheck = false, duplicateHint = false)) }
        toast("${ok.size} entries added")
        checkLimits()
    }

    fun reject(t: Txn) = viewModelScope.launch { dao.delete(t) }
    fun rejectAll() = viewModelScope.launch { dao.clearPending() }
    fun updatePending(t: Txn) = viewModelScope.launch { dao.update(t) }

    fun wipeAll() = viewModelScope.launch { dao.wipeTxns() }

    // ---------- screenshot import
    fun importImages(uris: List<Uri>) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            val drafts = ArrayList<Draft>()
            var failed = 0
            var usedRef = 0L
            uris.forEachIndexed { i, uri ->
                importUi.value = ImportUi.Scanning(i + 1, uris.size, uri)
                val ref = importRef.value
                    ?: kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { ImageDates.referenceTime(ctx, uri) }
                    ?: System.currentTimeMillis()
                if (usedRef == 0L) usedRef = ref
                val res = OcrEngine.scan(ctx, uri, ref)
                failed += res.failedSkipped
                res.entries.forEach { e ->
                    drafts.add(
                        Draft(
                            amount = e.amount ?: 0.0, type = if (e.income) "INCOME" else "EXPENSE",
                            merchant = e.merchant, dateMillis = e.dateMillis, uncertain = e.uncertain, note = "From screenshot"
                        )
                    )
                }
            }
            val r = Ingest.save(ctx, drafts, "SCREENSHOT")
            checkLimits()
            importUi.value = ImportUi.Done(
                ImportSummary(uris.size, drafts.size, r.added, r.pending, failed, r.needCheck, r.duplicates, usedRef)
            )
        }
    }

    fun resetImport() { importUi.value = ImportUi.Idle }

    // ---------- text from Gemini / shared text / pasted SMS
    fun ingestText(text: String, source: String = "SHARE") {
        viewModelScope.launch {
            val o = TextIngest.run(ctx, text, source)
            showCenter(TextIngest.message(o))
            if (o.result != null && o.result.pending > 0) navigate("review")
        }
    }

    // ---------- message in the middle of the screen
    val center = MutableStateFlow<CenterMessage?>(null)
    fun showCenter(m: CenterMessage) { center.value = m }
    fun clearCenter() { center.value = null }

    // ---------- e-mail / WhatsApp reports
    fun setMailPassword(plain: String) {
        val clean = plain.filter { !it.isWhitespace() }
        val enc = try { if (clean.isBlank()) "" else SecretStore.encrypt(clean) } catch (e: Exception) { "" }
        if (clean.isNotBlank() && enc.isBlank()) toast("Could not store the password securely on this phone")
        prefs.update { it.copy(mailSecret = enc) }
    }

    fun sendWelcomeMail() = viewModelScope.launch {
        val s = prefs.value
        if (s.email.isBlank()) return@launch
        val (subject, body) = ReportBuilder.welcome(s.name, s.email, s.dailyEmail, s.reportHour, s.reportMinute)
        val r = MailService.send(ctx, s.email, subject, body)
        if (r.ok) {
            prefs.update { it.copy(welcomeSent = true) }
            showCenter(CenterMessage(true, "E-mail sent", listOf("A welcome mail was sent to ${s.email}")))
        } else showCenter(CenterMessage(false, "E-mail not sent", listOf(r.error ?: "Unknown error")))
    }

    suspend fun todayReport(): DailyReport {
        val now = System.currentTimeMillis()
        return ReportBuilder.daily(now, dao.allConfirmed(), dao.pendingCount(), prefs.value, now)
    }

    fun sendReportNow() = viewModelScope.launch {
        val s = prefs.value
        val rep = todayReport()
        val csv = ("\uFEFF" + rep.csv).toByteArray(Charsets.UTF_8)
        val r = MailService.send(ctx, s.email, rep.subject, rep.text, listOf(SmtpClient.Attachment("expencedown-today.csv", "text/csv", csv)))
        if (r.ok) showCenter(CenterMessage(true, "Report e-mailed", listOf("Today's report was sent to ${s.email}")))
        else showCenter(CenterMessage(false, "E-mail not sent", listOf(r.error ?: "Unknown error")))
    }

    fun onRegistered() {
        ReportScheduler.apply(ctx)
        if (prefs.value.mailSecret.isNotBlank() && !prefs.value.welcomeSent) sendWelcomeMail()
    }

    suspend fun pdfUri(title: String, subtitle: String, summary: List<Pair<String, String>>, slices: List<Slice>, txns: List<Txn>): Uri =
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { PdfReport.create(ctx, title, subtitle, summary, slices, txns) }

    // ---------- backup / restore
    fun exportBackup(uri: Uri) = viewModelScope.launch {
        val ok = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            try {
                ctx.contentResolver.openOutputStream(uri)?.use { it.write(Backup.toJson(dao.allConfirmed()).toByteArray(Charsets.UTF_8)) }
                true
            } catch (e: Exception) { false }
        }
        showCenter(if (ok) CenterMessage(true, "Backup saved", listOf("${txns.value.size} entries exported")) else CenterMessage(false, "Backup failed", emptyList()))
    }

    fun importBackup(uri: Uri) = viewModelScope.launch {
        try {
            val json = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                ctx.contentResolver.openInputStream(uri)?.use { String(it.readBytes(), Charsets.UTF_8) }
            } ?: throw IllegalStateException("empty")
            var added = 0
            var existed = 0
            for (t in Backup.fromJson(json)) {
                val day = Times.startOfDay(t.dateMillis)
                if (dao.countSimilar(t.merchant, t.amount, t.type, day, Times.addDays(day, 1)) > 0) existed++
                else { dao.insert(t); added++ }
            }
            showCenter(CenterMessage(true, "Restore finished", listOf("$added entries restored", "$existed already existed")))
        } catch (e: Exception) {
            showCenter(CenterMessage(false, "Restore failed", listOf("This file is not an ExpenceDown backup")))
        }
    }

    // ---------- recurring
    fun addRecurring(r: Recurring) = viewModelScope.launch { dao.insertRecurring(r); applyRecurring() }
    fun deleteRecurring(r: Recurring) = viewModelScope.launch { dao.deleteRecurring(r) }

    private suspend fun applyRecurring() {
        val now = System.currentTimeMillis()
        val ym = SimpleDateFormat("yyyy-MM", Locale.US).format(Date(now))
        val cal = Calendar.getInstance()
        val today = cal.get(Calendar.DAY_OF_MONTH)
        for (r in dao.recurringList()) {
            val day = r.dayOfMonth.coerceIn(1, 28)
            if (r.lastApplied != ym && today >= day) {
                dao.insert(
                    Txn(
                        amount = r.amount, type = "EXPENSE", merchant = r.title, category = r.category,
                        dateMillis = Times.noonOf(cal.get(Calendar.YEAR), cal.get(Calendar.MONTH), day),
                        source = "RECURRING"
                    )
                )
                dao.updateRecurring(r.copy(lastApplied = ym))
            }
        }
    }

    suspend fun exportUri(): Uri = Export.toUri(ctx, dao.allConfirmed())
}
