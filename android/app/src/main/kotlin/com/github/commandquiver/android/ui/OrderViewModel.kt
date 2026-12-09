package com.github.commandquiver.android.ui

import android.app.Application
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.github.commandquiver.android.core.Reordering
import com.github.commandquiver.android.core.SortMode
import com.github.commandquiver.android.settings.SortPreference
import com.github.commandquiver.android.settings.UiPrefs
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

/** Come si ordina la lista adesso e le posizioni dell'ordine personale (uuid -> posizione). */
data class OrderState(val sort: SortMode = SortMode.NAME_ASC, val positions: Map<String, Int> = emptyMap())

/** Ordinamento e ordine personale: solo locali al telefono, mai nel vault né nel sync. */
class OrderViewModel(
    private val store: FileStore,
    private val preference: SortPreference,
    private val io: CoroutineDispatcher = Dispatchers.IO,
) : ViewModel() {

    private val _state = MutableStateFlow(OrderState(sort = preference.sortMode))
    val state: StateFlow<OrderState> = _state.asStateFlow()

    private val writeMutex = Mutex()

    init {
        viewModelScope.launch(io) {
            val saved = store.readOrder()
            // Uno spostamento fatto prima che il file fosse letto vince sulle posizioni salvate
            _state.update { it.copy(positions = saved + it.positions) }
        }
    }

    fun setSort(mode: SortMode) {
        preference.sortMode = mode
        _state.update { it.copy(sort = mode) }
    }

    /** Sposta [uuid] di un posto nella lista mostrata [visible]; al bordo non fa niente. */
    fun moveEntry(visible: List<String>, uuid: String, up: Boolean) {
        val moved = Reordering.moveStep(visible = visible, positions = _state.value.positions, uuid = uuid, up = up) ?: return
        save(moved)
    }

    /** Porta [uuid] sulla riga [targetIndex] di [visible] (fine del trascinamento); se non si muove non fa niente. */
    fun moveEntryTo(visible: List<String>, uuid: String, targetIndex: Int) {
        val moved = Reordering.moveTo(visible = visible, positions = _state.value.positions, uuid = uuid, targetIndex = targetIndex) ?: return
        save(moved)
    }

    private fun save(positions: Map<String, Int>) {
        _state.update { it.copy(positions = positions) }
        // Si scrive sempre l'ultimo stato: due scritture che si accavallano non possono lasciare il file vecchio
        viewModelScope.launch(io) {
            writeMutex.withLock { store.writeOrder(_state.value.positions) }
        }
    }

    companion object {
        fun factory(app: Application): ViewModelProvider.Factory = viewModelFactory {
            initializer { OrderViewModel(store = FileStore(File(app.filesDir, "vault")), preference = UiPrefs(app)) }
        }
    }
}
