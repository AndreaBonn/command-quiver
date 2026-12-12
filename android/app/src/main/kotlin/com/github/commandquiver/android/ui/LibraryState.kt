package com.github.commandquiver.android.ui

import com.github.commandquiver.android.core.LibrarySelection
import android.content.Context
import android.util.Log
import com.github.commandquiver.android.R
import com.github.commandquiver.android.core.Library
import com.github.commandquiver.android.settings.SyncConfig
import com.github.commandquiver.android.settings.SyncSettings

/** Quanto resta visibile «Copiato» sulla voce appena copiata. */
internal const val COPIED_VISIBLE_MS = 2_000L

/** Per quanto tempo un'eliminazione resta annullabile prima di diventare definitiva. */
internal const val UNDO_WINDOW_MS = 5_000L

data class LibraryUiState(
    val loaded: Boolean = false,
    val library: Library = Library.EMPTY,
    val pending: Set<String> = emptySet(),
    val query: String = "",
    val selection: LibrarySelection = LibrarySelection.All,
    val configured: Boolean = false,
    val syncing: Boolean = false,
    val loadError: String? = null,
    val message: String? = null,
    /** Voce creata in questa sessione, mostrata in cima alla lista. */
    val pinnedUuid: String? = null,
    /** Ora dell'ultimo sync riuscito, nel formato di [com.github.commandquiver.android.core.Timestamps]. */
    val lastSyncAt: String? = null,
    /** Vero mentre si vedono le voci di esempio, che vivono solo in memoria. */
    val showingDemo: Boolean = false,
    val copiedUuid: String? = null,
    /** Voce eliminata ma ancora annullabile: già tolta da [library], non ancora dal vault. */
    val pendingDeleteUuid: String? = null,
    /** Salvataggio dell'editor: sta qui perché sopravvive alla rotazione, i callback della schermata no. */
    val editorSave: EditorSave = EditorSave.IDLE,
)

/** IDLE: Salva attivo. SAVING: scrittura in corso. SAVED: scritta, l'editor va chiuso con [LibraryViewModel.editorClosed]. */
enum class EditorSave { IDLE, SAVING, SAVED }

/** Campo del modulo a cui appartiene l'errore; null quando l'errore non dipende da un campo. */
enum class SettingsField { REPO, TOKEN }

data class SettingsUiState(
    val repo: String = "",
    val path: String = SyncSettings.DEFAULT_PATH,
    val hasToken: Boolean = false,
    val checking: Boolean = false,
    val error: String? = null,
    val errorField: SettingsField? = null,
)

/** Impostazioni del sync: il Keystore sta dietro questo confine, così il ViewModel gira anche su JVM. */
interface SettingsStore {
    fun load(): SyncConfig?
    fun save(config: SyncConfig)
}

/** Testi mostrati all'utente e log degli errori: le risorse Android restano fuori dal ViewModel. */
interface UiTexts {
    fun string(id: Int): String

    /** Stringa con segnaposto `%1$s`; un'implementazione senza formattazione può ignorare gli argomenti. */
    fun string(id: Int, vararg args: Any): String = string(id)

    /** Plurale [id] con [count] come quantità e come unico argomento. */
    fun plural(id: Int, count: Int): String = string(id)
    fun syncPushed(count: Int): String
    fun newFromPc(count: Int): String
    fun failure(error: Throwable): String
}

/**
 * I testi si risolvono a ogni chiamata dal contesto che `localized` restituisce: il ViewModel sopravvive alla
 * `recreate()` del cambio lingua, quindi un contesto fissato alla costruzione resterebbe nella lingua vecchia.
 */
internal class AndroidUiTexts(private val localized: () -> Context) : UiTexts {
    override fun string(id: Int): String = localized().getString(id)

    override fun string(id: Int, vararg args: Any): String = localized().getString(id, *args)

    override fun plural(id: Int, count: Int): String = localized().resources.getQuantityString(id, count, count)

    override fun syncPushed(count: Int): String = localized().resources.getQuantityString(R.plurals.sync_pushed, count, count)

    override fun newFromPc(count: Int): String = localized().resources.getQuantityString(R.plurals.sync_new_from_pc, count, count)

    override fun failure(error: Throwable): String {
        // Solo tipo e messaggio: i messaggi del client non contengono mai il token
        Log.w(TAG, "Operazione fallita: ${error::class.simpleName}: ${error.message}")
        return errorMessage(localized().resources, error)
    }

    private companion object {
        const val TAG = "CommandQuiver"
    }
}

/** La libreria senza le voci [uuids] (eliminate ma non ancora scritte); le sezioni restano come sono. */
internal fun Library.without(uuids: Set<String>): Library =
    if (uuids.isEmpty()) this else copy(entries = entries.filterNot { it.uuid in uuids })

/**
 * Vero se il salvataggio riuscito deve chiudere l'editor aperto adesso: solo se è l'editor che l'ha chiesto.
 * [savedSession] è la sessione dell'editor al tap su Salva, [openSession] quella dell'editor a schermo (null se chiuso).
 */
fun closesEditorAfterSave(save: EditorSave, savedSession: Int, openSession: Int?): Boolean =
    save == EditorSave.SAVED && openSession == savedSession
