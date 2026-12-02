package com.compsavvy.expensedown.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** A limit of 0 means "not set" (limits are purely optional). */
data class Settings(
    val registered: Boolean = false,
    val name: String = "",
    val email: String = "",
    val phone: String = "",
    val occupation: String = "",
    val city: String = "",
    val photoPath: String = "",
    val dailyLimit: Double = 0.0,
    val weeklyLimit: Double = 0.0,
    val monthlyLimit: Double = 0.0,
    val yearlyLimit: Double = 0.0,
    val autoAdd: Boolean = false,         // add imported entries without manual approval
    val appLock: Boolean = false,
    val theme: Int = 0,                   // 0 system, 1 light, 2 dark
    val notifCapture: Boolean = false,
    val smsCapture: Boolean = false,
    val geminiKey: String = "",
    val geminiModel: String = "gemini-2.5-flash",
    val voiceLang: String = "",           // "" = auto-detect, else BCP-47 tag e.g. hi-IN
    val googleLinked: Boolean = false,    // account picked with "Continue with Google"
    val mailSecret: String = "",          // app password, encrypted with the Android Keystore
    val dailyEmail: Boolean = false,
    val dailyWhatsApp: Boolean = false,
    val reportHour: Int = 21,
    val reportMinute: Int = 0,
    val welcomeSent: Boolean = false,
    val lastLimitAlertDay: Long = 0L
)

class UserPrefs private constructor(ctx: Context) {
    private val sp = ctx.getSharedPreferences("settings", Context.MODE_PRIVATE)
    private val state = MutableStateFlow(load())
    val flow: StateFlow<Settings> = state
    val value: Settings get() = state.value

    fun update(block: (Settings) -> Settings) {
        val n = block(state.value)
        save(n)
        state.value = n
    }

    private fun load() = Settings(
        registered = sp.getBoolean("registered", false),
        name = sp.getString("name", "") ?: "",
        email = sp.getString("email", "") ?: "",
        phone = sp.getString("phone", "") ?: "",
        occupation = sp.getString("occupation", "") ?: "",
        city = sp.getString("city", "") ?: "",
        photoPath = sp.getString("photoPath", "") ?: "",
        dailyLimit = sp.getFloat("dailyLimit", 0f).toDouble(),
        weeklyLimit = sp.getFloat("weeklyLimit", 0f).toDouble(),
        monthlyLimit = sp.getFloat("monthlyLimit", 0f).toDouble(),
        yearlyLimit = sp.getFloat("yearlyLimit", 0f).toDouble(),
        autoAdd = sp.getBoolean("autoAdd", false),
        appLock = sp.getBoolean("appLock", false),
        theme = sp.getInt("theme", 0),
        notifCapture = sp.getBoolean("notifCapture", false),
        smsCapture = sp.getBoolean("smsCapture", false),
        geminiKey = sp.getString("geminiKey", "") ?: "",
        geminiModel = sp.getString("geminiModel", "gemini-2.5-flash") ?: "gemini-2.5-flash",
        voiceLang = sp.getString("voiceLang", "") ?: "",
        googleLinked = sp.getBoolean("googleLinked", false),
        mailSecret = sp.getString("mailSecret", "") ?: "",
        dailyEmail = sp.getBoolean("dailyEmail", false),
        dailyWhatsApp = sp.getBoolean("dailyWhatsApp", false),
        reportHour = sp.getInt("reportHour", 21),
        reportMinute = sp.getInt("reportMinute", 0),
        welcomeSent = sp.getBoolean("welcomeSent", false),
        lastLimitAlertDay = sp.getLong("lastLimitAlertDay", 0L)
    )

    private fun save(s: Settings) {
        sp.edit()
            .putBoolean("registered", s.registered).putString("name", s.name).putString("email", s.email)
            .putString("phone", s.phone).putString("occupation", s.occupation).putString("city", s.city)
            .putString("photoPath", s.photoPath)
            .putFloat("dailyLimit", s.dailyLimit.toFloat()).putFloat("weeklyLimit", s.weeklyLimit.toFloat())
            .putFloat("monthlyLimit", s.monthlyLimit.toFloat()).putFloat("yearlyLimit", s.yearlyLimit.toFloat())
            .putBoolean("autoAdd", s.autoAdd).putBoolean("appLock", s.appLock).putInt("theme", s.theme)
            .putBoolean("notifCapture", s.notifCapture).putBoolean("smsCapture", s.smsCapture)
            .putString("geminiKey", s.geminiKey).putString("geminiModel", s.geminiModel).putString("voiceLang", s.voiceLang)
            .putBoolean("googleLinked", s.googleLinked).putString("mailSecret", s.mailSecret)
            .putBoolean("dailyEmail", s.dailyEmail).putBoolean("dailyWhatsApp", s.dailyWhatsApp)
            .putInt("reportHour", s.reportHour).putInt("reportMinute", s.reportMinute)
            .putBoolean("welcomeSent", s.welcomeSent).putLong("lastLimitAlertDay", s.lastLimitAlertDay)
            .apply()
    }

    companion object {
        @Volatile private var inst: UserPrefs? = null
        fun get(ctx: Context): UserPrefs = inst ?: synchronized(this) {
            inst ?: UserPrefs(ctx.applicationContext).also { inst = it }
        }
    }
}
