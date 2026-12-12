package com.github.commandquiver.android.ui

import android.app.Application
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.github.commandquiver.android.sync.FileStore
import java.io.File
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Preferiti del telefono; [loaded] resta falso finché `favorites.json` non è stato letto. */
data class FavoritesState(val loaded: Boolean = false, val uuids: Set<String> = emptySet())

/** Stelle sulle voci: solo locali al telefono, mai nel vault né nel sync (come [OrderViewModel]). */
class FavoritesViewModel(
    private val store: FileStore,
    private val io: CoroutineDispatcher = Dispatchers.IO,
) : ViewModel() {

    private val _state = MutableStateFlow(FavoritesState())
    val state: StateFlow<FavoritesState> = _state.asStateFlow()

    private val writeMutex = Mutex()

    init {
        viewModelScope.launch(io) {
            val saved = store.readFavorites()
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
        val before = _state.value
        if (!before.loaded) return
        val after = transform(before.uuids)
        if (after == before.uuids) return
        _state.update { it.copy(uuids = transform(it.uuids)) }
        // Si scrive sempre l'ultimo stato: due scritture che si accavallano non possono lasciare il file vecchio
        viewModelScope.launch(io) {
            writeMutex.withLock { store.writeFavorites(_state.value.uuids) }
        }
    }

    companion object {
        fun factory(app: Application): ViewModelProvider.Factory = viewModelFactory {
            initializer { FavoritesViewModel(store = FileStore(File(app.filesDir, "vault"))) }
        }
    }
}
