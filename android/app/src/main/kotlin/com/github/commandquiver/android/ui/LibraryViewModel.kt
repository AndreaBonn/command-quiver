package com.github.commandquiver.android.ui

import com.github.commandquiver.android.core.LibrarySelection
import android.app.Application
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.github.commandquiver.android.R
import com.github.commandquiver.android.core.DemoLibrary
import com.github.commandquiver.android.core.EntryDraft
import com.github.commandquiver.android.sync.VaultRepository
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** Stato della libreria e azioni dell'utente; rete e file sempre fuori dal thread UI. */
class LibraryViewModel(
    private val repository: VaultRepository,
    private val settings: SettingsStore,
    private val texts: UiTexts,
    private val io: CoroutineDispatcher = Dispatchers.IO,
) : ViewModel() {

    private val _state = MutableStateFlow(LibraryUiState())
    val state: StateFlow<LibraryUiState> = _state.asStateFlow()

    // Un sync chiesto mentre un altro è in corso (voce appena creata) parte appena quello finisce
    private var resyncRequested = false
    private val reloadMutex = Mutex()
    private var copiedJob: Job? = null
    private var startApplied = false
    private val transfer = LibraryTransfer(repository = repository, texts = texts)
    private val pendingDeletion: PendingDeletion = PendingDeletion(
        scope = viewModelScope, state = _state, repository = repository, texts = texts,
        reload = { reload() }, reloadAndSync = { reloadAndSync() },
    )
    private val sectionEditor: SectionEditor = SectionEditor(
        scope = viewModelScope, repository = repository, texts = texts, io = io, reloadAndSync = { reloadAndSync() },
    )

    init {
        viewModelScope.launch {
            reload()
            // Dalle impostazioni salvate, non dallo snapshot: con la libreria illeggibile il reload fallisce,
            // `configured` resta false, e il sync che la ripara non partirebbe
            if (attempt { settings.load() }.getOrNull() != null) sync(manual = false)
        }
    }

    fun setQuery(query: String) = _state.update { it.copy(query = query) }

    fun setSelection(selection: LibrarySelection) = _state.update { it.copy(selection = selection) }

    /** Una volta sola, a libreria caricata: apre i Preferiti se c'è una stella; restituisce gli uuid per ripulirle, o null. */
    fun applyStartSelection(favorites: Set<String>): Set<String>? {
        if (startApplied || !_state.value.loaded) return null
        startApplied = true
        val choice = _state.value.startChoice(favorites)
        _state.update { it.copy(selection = choice.selection) }
        return choice.existing
    }

    /** Impostazioni salvate e verificate: la libreria risulta collegata e il sync parte. */
    fun onConfigured() {
        _state.update { it.copy(configured = true, message = string(R.string.settings_saved)) }
        sync()
    }

    fun consumeMessage() = _state.update { it.copy(message = null) }

    fun showMessage(text: String) = _state.update { it.copy(message = text) }

    /** La voce aperta nell'editor è sparita col sync: l'editor si chiude, e l'utente deve sapere perché. */
    fun editedEntryGone() = _state.update { it.copy(message = string(R.string.entry_gone_elsewhere)) }

    /** La voce [uuid] mostra «Copiato» per qualche secondo; una copia nuova sostituisce la precedente. */
    fun markCopied(uuid: String) {
        copiedJob?.cancel()
        _state.update { it.copy(copiedUuid = uuid) }
        copiedJob = viewModelScope.launch {
            delay(COPIED_VISIBLE_MS)
            _state.update { if (it.copiedUuid == uuid) it.copy(copiedUuid = null) else it }
        }
    }

    /** Voci di esempio in memoria, solo finché non c'è né un collegamento né una voce vera. */
    fun showDemo() = _state.update {
        if (it.configured || it.library.entries.isNotEmpty()) it
        else it.copy(showingDemo = true, library = DemoLibrary.library, selection = LibrarySelection.All)
    }

    /**
     * [manual] distingue il sync chiesto dall'utente da quello automatico all'avvio: solo il primo
     * conferma «già aggiornata» quando non arriva niente, l'altro resta in silenzio.
     */
    fun sync(manual: Boolean = true) {
        if (_state.value.syncing) {
            resyncRequested = true
            return
        }
        viewModelScope.launch {
            _state.update { it.copy(syncing = true) }
            // Voci già note o nate sul telefono: non vanno contate come arrivate dal PC, in nessun giro
            val local = (if (_state.value.showingDemo) emptySet() else _state.value.library.entries.map { it.uuid }).toMutableSet()
            var pushed = 0
            var text: String?
            // Il reload sta dentro il ciclo: una richiesta arrivata mentre ricarica non va persa,
            // e il controllo del flag e il rilascio di syncing non hanno sospensioni in mezzo
            do {
                resyncRequested = false
                local += _state.value.pending
                local += attempt { repository.pendingUuids() }.getOrDefault(emptySet())
                val result = attempt { repository.sync() }
                reload()
                text = result.fold(
                    onSuccess = { outcome ->
                        pushed += outcome.pushed
                        _state.value.syncDoneMessage(texts = texts, pushed = pushed, local = local, manual = manual)
                    },
                    onFailure = { failure(it) },
                )
            } while (resyncRequested)
            _state.update { it.copy(syncing = false, message = text ?: it.message) }
        }
    }

    /**
     * Salva la voce nuova; l'esito arriva in [LibraryUiState.editorSave], così un errore non fa perdere il testo.
     * [onCreated] riceve l'uuid appena scritto, prima che la lista la mostri (la stella c'è già al primo frame).
     */
    fun addEntry(draft: EntryDraft, onCreated: (String) -> Unit = {}) = saveDraft {
        val entry = repository.addEntry(draft)
        onCreated(entry.uuid)
        _state.update { it.copy(pinnedUuid = entry.uuid) }
    }

    /** Salva la modifica della voce [uuid]; esito in [LibraryUiState.editorSave] come [addEntry]. */
    fun saveEdit(uuid: String, draft: EntryDraft) = saveDraft { repository.updateEntry(uuid, draft) }

    /** L'editor si è chiuso dopo un salvataggio riuscito: il prossimo editor parte con Salva attivo. */
    fun editorClosed() {
        _state.update { it.copy(editorSave = EditorSave.IDLE) }
    }

    // Un secondo Salva mentre il primo scrive creerebbe due voci con uuid diversi
    private fun saveDraft(write: () -> Unit) {
        if (_state.value.editorSave != EditorSave.IDLE) return
        _state.update { it.copy(editorSave = EditorSave.SAVING) }
        viewModelScope.launch {
            attempt(write)
                .onFailure { error -> _state.update { it.copy(message = failure(error), editorSave = EditorSave.IDLE) } }
                .onSuccess {
                    _state.update { it.copy(editorSave = EditorSave.SAVED) }
                    reload()
                    if (_state.value.configured) sync() else _state.update { it.copy(message = string(R.string.entry_saved_offline)) }
                }
        }
    }

    /** Crea una sezione; [onError] porta il messaggio localizzato (nome vuoto o duplicato) e non scrive nulla. */
    fun createSection(name: String, onSaved: () -> Unit = {}, onError: (String) -> Unit = {}) =
        sectionEditor.create(name, onSaved, onError)

    /** Rinomina la sezione [uuid]; stessi errori di [createSection]. */
    fun renameSection(uuid: String, name: String, onSaved: () -> Unit = {}, onError: (String) -> Unit = {}) =
        sectionEditor.rename(uuid, name, onSaved, onError)

    /** Elimina la sezione [uuid]; la predefinita è rifiutata con un messaggio. */
    fun deleteSection(uuid: String, onSaved: () -> Unit = {}, onError: (String) -> Unit = {}) =
        sectionEditor.delete(uuid, onSaved, onError)

    /** Importa le voci di un file di export; [read] gira su IO. Dopo l'import riuscito ricarica e sincronizza. */
    fun importFrom(read: () -> String) = transferred({ transfer.import(read) }) { reloadAndSync() }

    /** Scrive la libreria nel formato di export; [write] riceve il testo e gira su IO. */
    fun exportTo(write: (String) -> Unit) = setOfNotNull(_state.value.pendingDeleteUuid).let { hidden -> transferred({ transfer.export(hidden, write) }) {} }

    private fun transferred(run: () -> TransferResult, afterChange: suspend () -> Unit) {
        viewModelScope.launch {
            val result = withContext(io) { run() }
            _state.update { it.copy(message = result.message) }
            if (result.changedLibrary) afterChange()
        }
    }

    /** Nasconde subito la voce; si cancella davvero dopo [UNDO_WINDOW_MS], salvo [undoDelete]. */
    fun requestDelete(uuid: String) = pendingDeletion.request(uuid)

    /** La voce in attesa torna in lista e non viene mai cancellata. */
    fun undoDelete() = pendingDeletion.undo()

    /** Rende definitiva subito la cancellazione in attesa (nuova eliminazione, `onStop`). */
    fun flushPendingDelete() = pendingDeletion.flush()

    private suspend fun reloadAndSync() {
        reload()
        if (_state.value.configured) sync(manual = false)
    }

    // Serializzato: due reload paralleli (sync e nuova voce) potevano pubblicare per ultimo lo snapshot vecchio
    private suspend fun reload() = reloadMutex.withLock {
        attempt { Snapshot(repository.library(), repository.pendingUuids(), settings.load() != null, repository.lastSyncAt()) }
            .onSuccess { snap -> _state.update { it.withSnapshot(snap, hidden = pendingDeletion.hidden(it)) } }
            .onFailure { error ->
                _state.update { it.copy(loaded = true, loadError = failure(error)) }
            }
    }

    private suspend fun <T> attempt(block: () -> T): Result<T> = attemptOn(io, block)

    private fun failure(error: Throwable): String = texts.failure(error)

    private fun string(id: Int): String = texts.string(id)

    companion object {
        /** Costruzione di produzione: file, Keystore e rete veri. */
        fun factory(app: Application): ViewModelProvider.Factory = viewModelFactory {
            initializer { createLibraryViewModel(app) }
        }
    }
}
