package com.compsavvy.expensedown.voice

import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.compsavvy.expensedown.MainActivity
import com.compsavvy.expensedown.data.UserPrefs
import com.compsavvy.expensedown.ui.screens.QuickVoiceCard
import com.compsavvy.expensedown.ui.theme.ExpenseTheme

/**
 * Lock-screen friendly voice capture. It shows only a small voice card (no account data), records one
 * spoken entry and saves it as "waiting for approval", then closes.
 */
class VoiceCaptureActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= 27) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        } else {
            window.addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON)
        }
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        enableEdgeToEdge()
        val theme = UserPrefs.get(this).value.theme
        setContent {
            ExpenseTheme(theme) {
                QuickVoiceCard(
                    onClose = { finish() },
                    openApp = {
                        startActivity(Intent(this, MainActivity::class.java))
                        finish()
                    }
                )
            }
        }
    }
}
