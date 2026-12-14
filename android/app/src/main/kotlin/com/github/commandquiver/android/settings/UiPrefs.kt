package com.github.commandquiver.android.settings

import android.content.Context
import android.content.SharedPreferences
import android.content.res.Configuration
import androidx.core.content.edit
import com.github.commandquiver.android.core.SortMode
import com.github.commandquiver.android.update.UpdateCheckStore
import java.util.Locale

private const val UI_PREFS = "ui"
private const val KEY_LANGUAGE = "language"
private const val KEY_SORT = "sort_mode"
private const val KEY_LAST_UPDATE_CHECK = "last_update_check_ms"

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

/** Dove vive il modo di ordinamento scelto: un confine sottile, così il ViewModel gira anche su JVM. */
interface SortPreference {
    var sortMode: SortMode
}

/** Preferenze dell'interfaccia in SharedPreferences `ui` (le stesse di `has_copied`). */
class UiPrefs(context: Context) : SortPreference, UpdateCheckStore {

    private val prefs: SharedPreferences = context.getSharedPreferences(UI_PREFS, Context.MODE_PRIVATE)

    /** Lingua scelta dall'utente (`it`/`en`), o null se non ha mai scelto. */
    var savedLanguage: String?
        get() = prefs.getString(KEY_LANGUAGE, null)
        set(value) = prefs.edit {
            if (value == null) remove(KEY_LANGUAGE) else putString(KEY_LANGUAGE, value)
        }

    /** Ordinamento della lista; solo locale al telefono, non entra nel vault. */
    override var sortMode: SortMode
        get() = SortMode.fromName(prefs.getString(KEY_SORT, null))
        set(value) = prefs.edit { putString(KEY_SORT, value.name) }

    /** Ultimo controllo aggiornamenti riuscito, in ms epoch; 0 se mai fatto. */
    override var lastCheckMs: Long
        get() = prefs.getLong(KEY_LAST_UPDATE_CHECK, 0L)
        set(value) = prefs.edit { putLong(KEY_LAST_UPDATE_CHECK, value) }

    fun language(systemTag: String): String = resolveLanguage(saved = savedLanguage, systemTag = systemTag)
}

/** Lingua da usare adesso: quella salvata, o quella di sistema del contesto se l'utente non ha mai scelto. */
fun UiPrefs.currentLanguage(base: Context): String =
    language(systemTag = base.resources.configuration.locales[0].toLanguageTag())

/**
 * Contesto con le risorse nella lingua data. Una `ContextWrapper` (Activity compresa) che lo usa come base
 * fa leggere `stringResource` e `getString` dalle risorse localizzate.
 */
fun localizedContext(base: Context, language: String): Context {
    val configuration = Configuration(base.resources.configuration)
    configuration.setLocale(Locale.forLanguageTag(language))
    return base.createConfigurationContext(configuration)
}
