package com.robit.id.i18n

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.robit.id.data.ModulePrefs
import java.util.Locale

object Lang {
    const val SYSTEM = "system"
    const val EN = "en"
    const val ID = "id"

    var setting by mutableStateOf(SYSTEM)

    val code: String
        get() = when (setting) {
            ID, EN -> setting
            else -> when (Locale.getDefault().language) {
                "id", "in" -> ID // Android Java locale returns "in" for Indonesian
                else -> EN
            }
        }

    val isId: Boolean get() = code == ID

    val translating: Boolean get() = code != EN

    val locale: Locale
        get() = when (code) {
            ID -> Locale.forLanguageTag("id-ID")
            else -> Locale.getDefault()
        }

    fun load(p: ModulePrefs) {
        setting = when (p.language) {
            SYSTEM, ID, EN -> p.language
            else -> {
                // Safe migration for users who previously picked removed locales (vi/es)
                p.language = ID
                ID
            }
        }
    }
}

fun tr(text: String): String = when (Lang.code) {
    Lang.ID -> Id.translate(text)
    else -> text
}
