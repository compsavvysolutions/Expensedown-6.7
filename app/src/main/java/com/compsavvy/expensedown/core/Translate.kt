package com.compsavvy.expensedown.core

import com.google.mlkit.common.model.DownloadConditions
import com.google.mlkit.nl.languageid.LanguageIdentification
import com.google.mlkit.nl.translate.TranslateLanguage
import com.google.mlkit.nl.translate.Translation
import com.google.mlkit.nl.translate.TranslatorOptions
import kotlinx.coroutines.tasks.await

/**
 * Understanding any language without a cloud AI key: Google ML Kit identifies the language and translates to English
 * ON THE PHONE. A language's model (about 30 MB) is downloaded once, then it works offline.
 */
object OnDeviceTranslate {
    /** Base language tag of the text (e.g. "mr"), or null when unknown. */
    suspend fun detect(text: String): String? = try {
        val tag = LanguageIdentification.getClient().identifyLanguage(text).await()
        if (tag == "und") null else tag
    } catch (e: Exception) {
        null
    }

    /** English version of [text]; null when it is already English, unsupported or the model could not be fetched. */
    suspend fun toEnglish(text: String, hint: String?): String? {
        val tag = hint?.substringBefore('-')?.takeIf { it.isNotBlank() } ?: detect(text) ?: return null
        if (tag == "en") return null
        val src = TranslateLanguage.fromLanguageTag(tag) ?: return null
        val translator = Translation.getClient(
            TranslatorOptions.Builder().setSourceLanguage(src).setTargetLanguage(TranslateLanguage.ENGLISH).build()
        )
        return try {
            translator.downloadModelIfNeeded(DownloadConditions.Builder().build()).await()
            translator.translate(text).await()
        } catch (e: Exception) {
            null
        } finally {
            translator.close()
        }
    }
}
