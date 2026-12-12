package com.github.commandquiver.android.ui

import android.app.Application
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.github.commandquiver.android.sync.FileStore
import java.io.File
import java.io.IOException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

private const val LOG_TAG = "CommandQuiver"

/** Preferiti del telefono; [loaded] resta falso finché `favorites.json` non è stato letto. */
data class FavoritesState(val loaded: Boolean = false, val uuids: Set<String> = emptySet())

/** Stelle sulle voci: solo locali al telefono, mai nel vault né nel sync (come [OrderViewModel]). */
class FavoritesViewModel(
    private val store: FileStore,
    private val io: CoroutineDispatcher = Dispatchers.IO,
    private val onStorageError: (IOException) -> Unit = { Log.w(LOG_TAG, "Preferiti non letti o non salvati: ${it.message}") },
) : ViewModel() {

    private val _state = MutableStateFlow(FavoritesState())
    val state: StateFlow<FavoritesState> = _state.asStateFlow()

    private val writeMutex = Mutex()

    // Dopo una lettura fallita le stelle restano solo in memoria: scrivere sul file che non si è riusciti a
    // leggere cancellerebbe quelle salvate, se il guasto era passeggero
    @Volatile private var readFailed = false

    init {
        viewModelScope.launch(io) {
            // Un file illeggibile non deve chiudere l'app né lasciare la lista in caricamento: si parte senza stelle
            val saved = try {
                store.readFavorites()
            } catch (error: IOException) {
                readFailed = true
                onStorageError(error)
                emptySet()
            }
            _state.update { FavoritesState(loaded = true, uuids = saved) }
        }
    }

    /** Accende o spegne la stella di [uuid]. Prima della lettura del file non fa niente: scriverebbe un insieme parziale. */
    fun toggle(uuid: String) = change { if (uuid in it) it - uuid else it + uuid }

    /** Accende la stella di [uuid] (voce appena creata dai Preferiti, o Annulla). */
    fun add(uuid: String) = change { it + uuid }

    /** Toglie le stelle di voci che non esistono più: [existing] sono gli uuid della libreria caricata. */
    fun prune(existing: Set<String>) = change { current -> current.filterTo(LinkedHashSet()) { it in existing } }

    private fun change(transform: (Set<String>) -> Set<String>) {
        var changed = false
        // Un solo calcolo dentro update: il confronto e il valore salvato partono dalla stessa base
        _state.update { current ->
            val next = if (current.loaded) transform(current.uuids) else current.uuids
            changed = next != current.uuids
            current.copy(uuids = next)
        }
        if (changed && !readFailed) persist()
    }

    // Si scrive sempre l'ultimo stato: due scritture che si accavallano non possono lasciare il file vecchio.
    // Un disco pieno o non scrivibile non chiude l'app: la stella resta in memoria e l'errore va nel log
    private fun persist() {
        viewModelScope.launch(io) {
            try {
                writeMutex.withLock { store.writeFavorites(_state.value.uuids) }
            } catch (error: IOException) {
                onStorageError(error)
            }
        }
    }

    companion object {
        fun factory(app: Application): ViewModelProvider.Factory = viewModelFactory {
            initializer { FavoritesViewModel(store = FileStore(File(app.filesDir, "vault"))) }
        }
    }
}
