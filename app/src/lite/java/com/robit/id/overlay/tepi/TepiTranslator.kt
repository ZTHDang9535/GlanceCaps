package com.robit.id.overlay.tepi

import android.content.Context
import android.content.Intent

/**
 * Lite flavor translator: keeps APK tiny with zero native libraries by
 * delegating translation requests to the system/installed translator app.
 */
object TepiTranslator {
    const val isOnDevice: Boolean = false
    const val label: String = "Lite (Intent sistem)"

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
        try {
            val intent = Intent(Intent.ACTION_TRANSLATE).apply {
                putExtra(Intent.EXTRA_TEXT, clean)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            ctx.startActivity(intent)
            onResult(Result.success("Dibuka di aplikasi penerjemah"))
        } catch (e: Throwable) {
            onResult(Result.failure(IllegalStateException("Tidak ada aplikasi penerjemah yang mendukung di perangkat ini.")))
        }
    }
}
