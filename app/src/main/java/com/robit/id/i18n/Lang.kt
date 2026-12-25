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
    const val VI = "vi"
    const val ES = "es"

    var setting by mutableStateOf(SYSTEM)

    val code: String
        get() = when (setting) {
            ID, VI, ES, EN -> setting
            else -> when (Locale.getDefault().language) {
                "id", "in" -> ID // Android Java locale returns "in" for Indonesian
                "vi" -> VI
                "es" -> ES
                else -> EN
            }
        }

    val isVi: Boolean get() = code == VI
    val isId: Boolean get() = code == ID

    val translating: Boolean get() = code != EN

    val locale: Locale
        get() = when (code) {
            ID -> Locale("id", "ID")
            VI -> Locale("vi", "VN")
            ES -> Locale("es", "419")
            else -> Locale.getDefault()
        }

    fun load(p: ModulePrefs) {
        setting = p.language
    }
}

fun tr(text: String): String = when (Lang.code) {
    Lang.ID -> Id.translate(text)
    Lang.VI -> Vi.translate(text)
    Lang.ES -> Es.translate(text)
    else -> text
}
