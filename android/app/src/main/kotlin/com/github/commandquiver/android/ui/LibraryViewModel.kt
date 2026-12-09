package com.github.commandquiver.android.ui

import android.app.Application
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.github.commandquiver.android.R
import com.github.commandquiver.android.core.DemoLibrary
import com.github.commandquiver.android.core.Library
import com.github.commandquiver.android.settings.UiPrefs
import com.github.commandquiver.android.settings.currentLanguage
import com.github.commandquiver.android.settings.localizedContext
import com.github.commandquiver.android.core.EntryDraft
import com.github.commandquiver.android.sync.FileStore
import com.github.commandquiver.android.sync.VaultRepository
import java.io.File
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
    private var undoJob: Job? = null

    // Eliminazioni confermate ma non ancora scritte: un reload nel mezzo non deve far riapparire la voce
    private val committing = mutableSetOf<String>()
    private val transfer = LibraryTransfer(repository = repository, texts = texts)

    init {
        viewModelScope.launch {
            reload()
            // Dalle impostazioni salvate, non dallo snapshot: con la libreria illeggibile il reload fallisce,
            // `configured` resta false, e il sync che la ripara non partirebbe
            if (attempt { settings.load() }.getOrNull() != null) sync(manual = false)
        }
    }

    fun setQuery(query: String) = _state.update { it.copy(query = query) }

    fun setSection(sectionUuid: String?) = _state.update { it.copy(sectionUuid = sectionUuid) }

    /** Impostazioni salvate e verificate: la libreria risulta collegata e il sync parte. */
    fun onConfigured() {
        _state.update { it.copy(configured = true, message = string(R.string.settings_saved)) }
        sync()
    }

    fun consumeMessage() = _state.update { it.copy(message = null) }

    fun showMessage(text: String) = _state.update { it.copy(message = text) }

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
        else it.copy(showingDemo = true, library = DemoLibrary.library, sectionUuid = null)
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
                        syncDoneMessage(pushed = pushed, local = local, manual = manual)
                    },
                    onFailure = { failure(it) },
                )
            } while (resyncRequested)
            _state.update { it.copy(syncing = false, message = text ?: it.message) }
        }
    }

    /** Salva la voce; [onSaved] solo a scrittura riuscita, così un errore non fa perdere il testo. */
    fun addEntry(draft: EntryDraft, onSaved: () -> Unit, onFailed: () -> Unit) {
        viewModelScope.launch {
            attempt { repository.addEntry(draft) }
                .onFailure { error ->
                    _state.update { it.copy(message = failure(error)) }
                    onFailed()
                }
                .onSuccess { entry ->
                    _state.update { it.copy(pinnedUuid = entry.uuid) }
                    onSaved()
                    reload()
                    if (_state.value.configured) sync() else _state.update { it.copy(message = string(R.string.entry_saved_offline)) }
                }
        }
    }

    /** Salva la modifica della voce [uuid]; [onSaved] solo a scrittura riuscita, [onFailed] se il testo va tenuto. */
    fun saveEdit(uuid: String, draft: EntryDraft, onSaved: () -> Unit = {}, onFailed: () -> Unit = {}) {
        viewModelScope.launch {
            attempt { repository.updateEntry(uuid, draft) }
                .onFailure { error ->
                    _state.update { it.copy(message = failure(error)) }
                    onFailed()
                }
                .onSuccess {
                    onSaved()
                    reload()
                    if (_state.value.configured) sync() else _state.update { it.copy(message = string(R.string.entry_saved_offline)) }
                }
        }
    }

    /** Crea una sezione; [onError] porta il messaggio localizzato (nome vuoto o duplicato) e non scrive nulla. */
    fun createSection(name: String, onSaved: () -> Unit = {}, onError: (String) -> Unit = {}) =
        editSections(onSaved = onSaved, onError = onError) { repository.createSection(name) }

    /** Rinomina la sezione [uuid]; stessi errori di [createSection]. */
    fun renameSection(uuid: String, name: String, onSaved: () -> Unit = {}, onError: (String) -> Unit = {}) =
        editSections(onSaved = onSaved, onError = onError) { repository.renameSection(uuid, name) }

    /** Elimina la sezione [uuid]; la predefinita è rifiutata con un messaggio. */
    fun deleteSection(uuid: String, onSaved: () -> Unit = {}, onError: (String) -> Unit = {}) =
        editSections(onSaved = onSaved, onError = onError) { repository.deleteSection(uuid) }

    // Scrittura, ricarica e sync dopo ogni modifica riuscita alle sezioni, come per le voci
    private fun editSections(onSaved: () -> Unit, onError: (String) -> Unit, write: () -> Unit) {
        viewModelScope.launch {
            attempt { write() }
                .onFailure { onError(sectionFailureMessage(texts, it)) }
                .onSuccess {
                    onSaved()
                    reload()
                    if (_state.value.configured) sync(manual = false)
                }
        }
    }

    /** Importa le voci di un file di export; [read] gira su IO. Dopo l'import riuscito ricarica e sincronizza. */
    fun importFrom(read: () -> String) = transferred({ transfer.import(read) }) { reload(); if (_state.value.configured) sync(manual = false) }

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
    fun requestDelete(uuid: String) {
        if (_state.value.showingDemo) return
        flushPendingDelete()
        _state.update { it.copy(pendingDeleteUuid = uuid, library = it.library.without(setOf(uuid))) }
        undoJob = viewModelScope.launch {
            delay(UNDO_WINDOW_MS)
            flushPendingDelete()
        }
    }

    /** La voce in attesa torna in lista e non viene mai cancellata. */
    fun undoDelete() {
        if (_state.value.pendingDeleteUuid == null) return
        undoJob?.cancel()
        _state.update { it.copy(pendingDeleteUuid = null) }
        viewModelScope.launch { reload() }
    }

    /** Rende definitiva subito la cancellazione in attesa (nuova eliminazione, `onStop`). */
    fun flushPendingDelete() {
        val uuid = _state.value.pendingDeleteUuid ?: return
        undoJob?.cancel()
        committing += uuid
        _state.update { it.copy(pendingDeleteUuid = null) }
        // Scrittura locale sincrona (un file piccolo): da `onStop` il processo può morire prima che parta una
        // coroutine, e la cancellazione andrebbe persa. Solo reload e sync restano asincroni
        val deleteError = try {
            repository.deleteEntry(uuid)
            null
        } catch (error: Exception) {
            error
        }
        deleteError?.let { error -> _state.update { it.copy(message = failure(error)) } }
        viewModelScope.launch {
            committing -= uuid
            reload()
            if (_state.value.configured) sync(manual = false)
        }
    }

    // Serializzato: due reload paralleli (sync e nuova voce) potevano pubblicare per ultimo lo snapshot vecchio
    private suspend fun reload() = reloadMutex.withLock {
        attempt { Snapshot(repository.library(), repository.pendingUuids(), settings.load() != null, repository.lastSyncAt()) }
            .onSuccess { snap ->
                _state.update { current ->
                    // Gli esempi restano solo finché non c'è niente di vero da mostrare al loro posto
                    val demo = current.showingDemo && !snap.configured && snap.library.entries.isEmpty()
                    val library = if (demo) DemoLibrary.library else snap.library.without(committing + setOfNotNull(current.pendingDeleteUuid))
                    // Una sezione cancellata sul PC non resta come filtro che svuota la lista
                    val section = current.sectionUuid?.takeIf { uuid -> library.sections.any { it.uuid == uuid } }
                    current.copy(
                        loaded = true, library = library, pending = snap.pending, configured = snap.configured,
                        lastSyncAt = snap.lastSyncAt, loadError = null, sectionUuid = section, showingDemo = demo,
                    )
                }
            }.onFailure { error ->
                _state.update { it.copy(loaded = true, loadError = failure(error)) }
            }
    }

    private suspend fun <T> attempt(block: () -> T): Result<T> = attemptOn(io, block)

    /** Avviso solo con un esito da dire: voci inviate, voci arrivate, o la conferma chiesta a mano. */
    private fun syncDoneMessage(pushed: Int, local: Set<String>, manual: Boolean): String? {
        val current = _state.value
        val arrived = current.library.entries.count { it.uuid !in local && it.uuid !in current.pending }
        return when {
            pushed > 0 -> texts.syncPushed(pushed)
            arrived > 0 -> texts.newFromPc(arrived)
            manual -> string(R.string.sync_up_to_date)
            else -> null
        }
    }

    private data class Snapshot(val library: Library, val pending: Set<String>, val configured: Boolean, val lastSyncAt: String?)

    private fun failure(error: Throwable): String = texts.failure(error)

    private fun string(id: Int): String = texts.string(id)

    companion object {
        /** Costruzione di produzione: file, Keystore e rete veri. */
        fun factory(app: Application): ViewModelProvider.Factory = viewModelFactory {
            initializer { create(app) }
        }

        private fun create(app: Application): LibraryViewModel {
            val settings = SettingsViewModel.productionSettings(app)
            val repository = VaultRepository(
                store = FileStore(File(app.filesDir, "vault")),
                connect = { settings.load()?.let { SettingsViewModel.productionClient(it.token) } },
                target = { settings.load()?.target },
            )
            return LibraryViewModel(
                repository = repository,
                settings = settings,
                texts = AndroidUiTexts { localizedContext(base = app, language = UiPrefs(app).currentLanguage(app)) },
            )
        }
    }
}
