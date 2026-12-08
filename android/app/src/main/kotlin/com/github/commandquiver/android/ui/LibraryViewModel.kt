package com.github.commandquiver.android.ui

import android.app.Application
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.github.commandquiver.android.BuildConfig
import com.github.commandquiver.android.R
import com.github.commandquiver.android.core.DemoLibrary
import com.github.commandquiver.android.core.Library
import com.github.commandquiver.android.core.Presentation
import com.github.commandquiver.android.settings.SyncConfig
import com.github.commandquiver.android.settings.SyncSettings
import com.github.commandquiver.android.settings.UiPrefs
import com.github.commandquiver.android.settings.currentLanguage
import com.github.commandquiver.android.settings.localizedContext
import com.github.commandquiver.android.core.EntryDraft
import com.github.commandquiver.android.sync.FileStore
import com.github.commandquiver.android.sync.GitHubClient
import com.github.commandquiver.android.sync.GitHubErrorKind
import com.github.commandquiver.android.sync.GitHubException
import com.github.commandquiver.android.sync.VaultRepository
import java.io.File
import kotlinx.coroutines.CancellationException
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
    private val newClient: (token: String) -> GitHubClient,
    private val texts: UiTexts,
    private val io: CoroutineDispatcher = Dispatchers.IO,
) : ViewModel() {

    private val _state = MutableStateFlow(LibraryUiState())
    val state: StateFlow<LibraryUiState> = _state.asStateFlow()

    private val _settingsState = MutableStateFlow(SettingsUiState())
    val settingsState: StateFlow<SettingsUiState> = _settingsState.asStateFlow()

    // Un sync chiesto mentre un altro è in corso (voce appena creata) parte appena quello finisce
    private var resyncRequested = false
    private val reloadMutex = Mutex()
    private var copiedJob: Job? = null

    init {
        viewModelScope.launch {
            reload()
            // Anche dopo la morte del processo la schermata impostazioni riparte coi valori salvati
            loadSettingsForm()
            // Dalle impostazioni, non dallo snapshot: con la libreria illeggibile il reload fallisce,
            // `configured` resta false, e il sync che la ripara non partirebbe
            if (_settingsState.value.hasToken) sync(manual = false)
        }
    }

    fun setQuery(query: String) = _state.update { it.copy(query = query) }

    fun setSection(sectionUuid: String?) = _state.update { it.copy(sectionUuid = sectionUuid) }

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

    fun openSettings() {
        viewModelScope.launch { loadSettingsForm() }
    }

    fun clearSettingsError() = _settingsState.update { it.copy(error = null, errorField = null) }

    /** Verifica repo e token su GitHub prima di salvarli; [onSaved] solo se la verifica passa. */
    fun saveSettings(repoText: String, path: String, token: String, onSaved: () -> Unit) {
        val repo = Presentation.parseRepoRef(repoText)
            ?: return _settingsState.update {
                it.copy(error = string(R.string.settings_repo_invalid), errorField = SettingsField.REPO)
            }
        viewModelScope.launch {
            _settingsState.update { it.copy(checking = true, error = null, errorField = null) }
            val result = attempt {
                // Token vuoto = tieni quello salvato; la decifratura col Keystore resta fuori dal main thread
                val effectiveToken = token.trim().ifEmpty { settings.load()?.token.orEmpty() }
                if (effectiveToken.isEmpty()) return@attempt false
                val config = SyncConfig(
                    owner = repo.first,
                    repo = repo.second,
                    path = path.trim().ifEmpty { SyncSettings.DEFAULT_PATH },
                    token = effectiveToken,
                )
                newClient(config.token).checkRepo(config.target)
                settings.save(config)
                true
            }
            val (error, field) = result.fold(
                onSuccess = { saved -> if (saved) null to null else string(R.string.settings_token_required) to SettingsField.TOKEN },
                onFailure = { failure(it) to fieldOf(it) },
            )
            _settingsState.update {
                it.copy(checking = false, error = error, errorField = field, hasToken = it.hasToken || error == null)
            }
            if (error == null) {
                _state.update { it.copy(configured = true, message = string(R.string.settings_saved)) }
                onSaved()
                sync()
            }
        }
    }

    private suspend fun loadSettingsForm() {
        val config = attempt { settings.load() }.getOrNull()
        _settingsState.value = SettingsUiState(
            repo = config?.let { "${it.owner}/${it.repo}" }.orEmpty(),
            path = config?.path ?: SyncSettings.DEFAULT_PATH,
            hasToken = config != null,
        )
    }

    // Serializzato: due reload paralleli (sync e nuova voce) potevano pubblicare per ultimo lo snapshot vecchio
    private suspend fun reload() = reloadMutex.withLock {
        attempt { Snapshot(repository.library(), repository.pendingUuids(), settings.load() != null, repository.lastSyncAt()) }
            .onSuccess { snap ->
                _state.update { current ->
                    // Gli esempi restano solo finché non c'è niente di vero da mostrare al loro posto
                    val demo = current.showingDemo && !snap.configured && snap.library.entries.isEmpty()
                    val library = if (demo) DemoLibrary.library else snap.library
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

    /** Esegue [block] su IO; come runCatching ma lascia passare la cancellazione della coroutine. */
    private suspend fun <T> attempt(block: () -> T): Result<T> = try {
        Result.success(withContext(io) { block() })
    } catch (err: CancellationException) {
        throw err
    } catch (err: Exception) {
        Result.failure(err)
    }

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

    private fun fieldOf(error: Throwable): SettingsField? = when ((error as? GitHubException)?.kind) {
        GitHubErrorKind.BAD_TOKEN, GitHubErrorKind.FORBIDDEN -> SettingsField.TOKEN
        GitHubErrorKind.NOT_FOUND, GitHubErrorKind.MOVED -> SettingsField.REPO
        else -> null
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
            val settings = object : SettingsStore {
                private val prefs = SyncSettings(app)
                override fun load() = prefs.load()
                override fun save(config: SyncConfig) = prefs.save(config)
            }
            fun newClient(token: String) = GitHubClient(baseUrl = BuildConfig.GITHUB_API_BASE, token = token)
            val repository = VaultRepository(
                store = FileStore(File(app.filesDir, "vault")),
                connect = { settings.load()?.let { newClient(it.token) } },
                target = { settings.load()?.target },
            )
            return LibraryViewModel(
                repository = repository,
                settings = settings,
                newClient = ::newClient,
                texts = AndroidUiTexts { localizedContext(base = app, language = UiPrefs(app).currentLanguage(app)) },
            )
        }
    }
}
