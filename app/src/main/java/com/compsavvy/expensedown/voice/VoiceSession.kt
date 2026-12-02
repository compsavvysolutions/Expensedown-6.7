package com.compsavvy.expensedown.voice

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.compsavvy.expensedown.core.TextIngest
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

sealed interface VState {
    data object Idle : VState
    data object Listening : VState
    data object Processing : VState
    data class Done(val outcome: TextIngest.Outcome) : VState
    data class Failed(val message: String, val languageIssue: Boolean = false) : VState
}

/**
 * One voice capture: listen -> understand -> store. Used by the in-app Voice screen and by the lock-screen
 * quick-capture activity. With forcePending = true every entry waits in the Review queue for approval.
 */
class VoiceSession(
    private val ctx: Context,
    private val scope: CoroutineScope,
    private val forcePending: Boolean,
    private val onOutcome: (TextIngest.Outcome) -> Unit
) : VoiceEngine.Callback {

    var state by mutableStateOf<VState>(VState.Idle)
        private set
    var partial by mutableStateOf("")
        private set
    var level by mutableFloatStateOf(0f)
        private set

    private val engine = VoiceEngine(ctx, this)
    private var lang: String? = null

    fun start(langTag: String?) {
        if (!engine.isAvailable()) {
            state = VState.Failed("Speech recognition is not available. Please install or enable the Google app.")
            return
        }
        partial = ""
        lang = langTag
        state = VState.Listening
        engine.start(langTag)
    }

    fun stop() { engine.stop() }
    fun release() { engine.destroy() }

    override fun onLevel(level: Float) { this.level = level }
    override fun onPartial(text: String) { partial = text }

    override fun onFinal(text: String) {
        partial = text
        state = VState.Processing
        scope.launch {
            val o = TextIngest.run(ctx, text, "VOICE", forcePending, lang)
            state = if (o.result == null) VState.Failed("I heard “$text” but found no amount. Try: “lunch 250 rupees”.") else VState.Done(o)
            onOutcome(o)
        }
    }

    override fun onError(message: String, languageIssue: Boolean) { state = VState.Failed(message, languageIssue) }

    /** Text that did not come from the in-app microphone (Google voice window, typed, pasted). */
    fun submit(text: String) {
        if (text.isBlank()) return
        onFinal(text.trim())
    }
}
