package com.robit.id.overlay.tepi

import android.content.Context
import com.google.mlkit.common.model.DownloadConditions
import com.google.mlkit.nl.languageid.LanguageIdentification
import com.google.mlkit.nl.translate.TranslateLanguage
import com.google.mlkit.nl.translate.Translation
import com.google.mlkit.nl.translate.TranslatorOptions

/**
 * Full (arm64-v8a) flavor translator powered by ML Kit On-Device Translation
 * and Language Identification (zero cloud text upload after model download).
 */
object TepiTranslator {
    const val isOnDevice: Boolean = true
    const val label: String = "Full (ML Kit On-Device)"

    fun translate(
        ctx: Context,
        text: String,
        targetLang: String = "id",
        onResult: (Result<String>) -> Unit,
    ) {
        val clean = text.trim()
        if (clean.isEmpty()) {
            onResult(Result.failure(IllegalArgumentException("Teks kosong. Salin teks dulu untuk diterjemahkan.")))
            return
        }
        val identifier = LanguageIdentification.getClient()
        identifier.identifyLanguage(clean)
            .addOnSuccessListener { code ->
                val src = TranslateLanguage.fromLanguageTag(
                    if (code == "und" || code.isNullOrBlank()) "en" else code
                ) ?: TranslateLanguage.ENGLISH
                val dst = TranslateLanguage.fromLanguageTag(targetLang) ?: TranslateLanguage.INDONESIAN
                if (src == dst) {
                    onResult(Result.success(clean))
                    return@addOnSuccessListener
                }
                val options = TranslatorOptions.Builder()
                    .setSourceLanguage(src)
                    .setTargetLanguage(dst)
                    .build()
                val translator = Translation.getClient(options)
                val conditions = DownloadConditions.Builder().build()
                translator.downloadModelIfNeeded(conditions)
                    .addOnSuccessListener {
                        translator.translate(clean)
                            .addOnSuccessListener { out ->
                                translator.close()
                                onResult(Result.success(out))
                            }
                            .addOnFailureListener { e ->
                                translator.close()
                                onResult(Result.failure(e))
                            }
                    }
                    .addOnFailureListener { e ->
                        translator.close()
                        onResult(Result.failure(e))
                    }
            }
            .addOnFailureListener { e ->
                onResult(Result.failure(e))
            }
    }
}
