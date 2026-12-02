package com.compsavvy.expensedown.voice

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer

/** Languages offered in the picker. "" = auto-detect. */
object VoiceLanguages {
    val all = listOf(
        "" to "Auto-detect", "en-IN" to "English", "hi-IN" to "हिन्दी", "mr-IN" to "मराठी", "gu-IN" to "ગુજરાતી",
        "ta-IN" to "தமிழ்", "te-IN" to "తెలుగు", "kn-IN" to "ಕನ್ನಡ", "bn-IN" to "বাংলা", "pa-IN" to "ਪੰਜਾਬੀ",
        "ml-IN" to "മലയാളം", "ur-IN" to "اردو", "en-US" to "English (US)"
    )
    val detectionSet = arrayListOf("en-IN", "hi-IN", "mr-IN", "gu-IN", "ta-IN", "te-IN", "kn-IN", "bn-IN", "pa-IN", "ml-IN", "ur-IN")

    /** Names the writing system of what was heard, so the user sees the language was understood. */
    fun script(text: String): String? {
        for (ch in text) {
            when (ch.code) {
                in 0x0900..0x097F -> return "Hindi / Marathi"
                in 0x0980..0x09FF -> return "Bengali"
                in 0x0A00..0x0A7F -> return "Punjabi"
                in 0x0A80..0x0AFF -> return "Gujarati"
                in 0x0B80..0x0BFF -> return "Tamil"
                in 0x0C00..0x0C7F -> return "Telugu"
                in 0x0C80..0x0CFF -> return "Kannada"
                in 0x0D00..0x0D7F -> return "Malayalam"
                in 0x0600..0x06FF -> return "Urdu / Arabic"
                in 0x0400..0x04FF -> return "Russian"
                in 0x4E00..0x9FFF -> return "Chinese / Japanese"
                else -> {}
            }
        }
        return if (text.any { it.isLetter() }) "English / Latin" else null
    }
}

/** Thin wrapper around Android's SpeechRecognizer (Google speech services). Use on the main thread. */
class VoiceEngine(private val ctx: Context, private val cb: Callback) {
    interface Callback {
        fun onLevel(level: Float)
        fun onPartial(text: String)
        fun onFinal(text: String)
        fun onError(message: String, languageIssue: Boolean)
    }

    private var recognizer: SpeechRecognizer? = null
    private var lastPartial = ""
    private var lastLang: String? = null
    private var preferGoogle = true
    private var retried = false

    /**
     * Many phones (Xiaomi/Redmi, Oppo...) ship their own voice service with only a few languages, which is why Marathi
     * and other Indian languages "are not supported". Google's service supports them all, so use it when it is installed.
     */
    private val googleService = ComponentName(
        "com.google.android.googlequicksearchbox",
        "com.google.android.voicesearch.serviceapi.GoogleRecognitionService"
    )

    private fun googleInstalled(): Boolean = try {
        ctx.packageManager.getServiceInfo(googleService, 0)
        true
    } catch (e: Exception) {
        false
    }

    fun isAvailable(): Boolean = SpeechRecognizer.isRecognitionAvailable(ctx) || googleInstalled()

    fun start(langTag: String?) {
        destroy()
        lastPartial = ""
        lastLang = langTag
        val r = if (preferGoogle && googleInstalled()) {
            SpeechRecognizer.createSpeechRecognizer(ctx, googleService)
        } else {
            SpeechRecognizer.createSpeechRecognizer(ctx)
        }
        recognizer = r
        r.setRecognitionListener(listener)
        r.startListening(buildIntent(langTag))
    }

    fun stop() { recognizer?.stopListening() }

    fun destroy() {
        recognizer?.destroy()
        recognizer = null
    }

    private fun buildIntent(langTag: String?): Intent {
        val i = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
        i.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
        i.putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
        i.putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
        i.putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, ctx.packageName)
        i.putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 2200L)
        if (!langTag.isNullOrBlank()) {
            i.putExtra(RecognizerIntent.EXTRA_LANGUAGE, langTag)
            i.putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, langTag)
        } else if (Build.VERSION.SDK_INT >= 33) {
            // Android 13+: let the recognizer detect (and switch between) the spoken language itself
            i.putExtra("android.speech.extra.ENABLE_LANGUAGE_DETECTION", true)
            i.putStringArrayListExtra("android.speech.extra.LANGUAGE_DETECTION_ALLOWED_LANGUAGES", VoiceLanguages.detectionSet)
            i.putExtra("android.speech.extra.ENABLE_LANGUAGE_SWITCH", "balanced")
        }
        return i
    }

    private val listener = object : RecognitionListener {
        override fun onReadyForSpeech(params: Bundle?) {}
        override fun onBeginningOfSpeech() {}
        override fun onRmsChanged(rmsdB: Float) { cb.onLevel(((rmsdB + 2f) / 12f).coerceIn(0f, 1f)) }
        override fun onBufferReceived(buffer: ByteArray?) {}
        override fun onEndOfSpeech() {}
        override fun onEvent(eventType: Int, params: Bundle?) {}

        override fun onPartialResults(partialResults: Bundle?) {
            val t = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty()
            if (t.isNotBlank()) {
                lastPartial = t
                cb.onPartial(t)
            }
        }

        override fun onResults(results: Bundle?) {
            val t = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty()
            val text = t.ifBlank { lastPartial }
            if (text.isBlank()) cb.onError("I didn't catch that. Tap the mic and try again.", false) else cb.onFinal(text)
        }

        override fun onError(error: Int) {
            if ((error == SpeechRecognizer.ERROR_NO_MATCH || error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT) && lastPartial.isNotBlank()) {
                cb.onFinal(lastPartial)
                return
            }
            // Google's service could not be bound (5 = client, 11 = server disconnected): retry once with the phone's default
            if ((error == 5 || error == 11) && preferGoogle && !retried) {
                retried = true
                preferGoogle = false
                start(lastLang)
                return
            }
            val language = error == 12 || error == 13 || error == 14      // language not supported / unavailable / cannot check
            cb.onError(
                when (error) {
                    SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "I didn't hear anything. Tap the mic and speak."
                    SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT, SpeechRecognizer.ERROR_SERVER ->
                        "No internet for speech recognition. Check your connection."
                    SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Microphone permission is needed."
                    SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "Voice service is busy. Try again in a moment."
                    12, 13, 14 -> "This phone's voice service can't listen in that language here. Use the Google voice window below."
                    else -> "Voice recognition failed. Please try again."
                },
                language
            )
        }
    }
}
