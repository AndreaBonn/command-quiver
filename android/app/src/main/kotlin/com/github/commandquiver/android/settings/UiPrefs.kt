package com.github.commandquiver.android.settings

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit

private const val UI_PREFS = "ui"
private const val KEY_LANGUAGE = "language"

const val LANGUAGE_IT = "it"
const val LANGUAGE_EN = "en"

/**
 * Lingua dell'interfaccia: quella scelta dall'utente se c'è, altrimenti quella di sistema
 * (italiano se il tag inizia con `it`, inglese per tutto il resto). Un valore salvato
 * sconosciuto si ignora.
 */
fun resolveLanguage(saved: String?, systemTag: String): String = when {
    saved == LANGUAGE_IT || saved == LANGUAGE_EN -> saved
    systemTag.startsWith(LANGUAGE_IT, ignoreCase = true) -> LANGUAGE_IT
    else -> LANGUAGE_EN
}

/** Preferenze dell'interfaccia in SharedPreferences `ui` (le stesse di `has_copied`). */
class UiPrefs(context: Context) {

    private val prefs: SharedPreferences = context.getSharedPreferences(UI_PREFS, Context.MODE_PRIVATE)

    /** Lingua scelta dall'utente (`it`/`en`), o null se non ha mai scelto. */
    var savedLanguage: String?
        get() = prefs.getString(KEY_LANGUAGE, null)
        set(value) = prefs.edit {
            if (value == null) remove(KEY_LANGUAGE) else putString(KEY_LANGUAGE, value)
        }

    fun language(systemTag: String): String = resolveLanguage(saved = savedLanguage, systemTag = systemTag)
}
