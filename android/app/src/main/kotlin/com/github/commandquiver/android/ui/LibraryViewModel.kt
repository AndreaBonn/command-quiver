package com.github.commandquiver.android.ui

import android.app.Application
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.github.commandquiver.android.BuildConfig
import com.github.commandquiver.android.R
import com.github.commandquiver.android.core.Library
import com.github.commandquiver.android.core.Presentation
import com.github.commandquiver.android.settings.SyncConfig
import com.github.commandquiver.android.settings.SyncSettings
import com.github.commandquiver.android.sync.EntryDraft
import com.github.commandquiver.android.sync.FileStore
import com.github.commandquiver.android.sync.GitHubClient
import com.github.commandquiver.android.sync.VaultRepository
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

data class LibraryUiState(
    val loaded: Boolean = false,
    val library: Library = Library.EMPTY,
    val pending: Set<String> = emptySet(),
    val query: String = "",
    val sectionUuid: String? = null,
    val configured: Boolean = false,
    val syncing: Boolean = false,
    val loadError: String? = null,
    val message: String? = null,
)

data class SettingsUiState(
    val repo: String = "",
    val path: String = SyncSettings.DEFAULT_PATH,
    val hasToken: Boolean = false,
    val checking: Boolean = false,
    val error: String? = null,
)

/** Stato della libreria e azioni dell'utente; rete e file sempre fuori dal thread UI. */
class LibraryViewModel(app: Application) : AndroidViewModel(app) {

    private val settings = SyncSettings(app)
    private val repository = VaultRepository(
        store = FileStore(File(app.filesDir, "vault")),
        connect = { settings.load()?.let { GitHubClient(baseUrl = BuildConfig.GITHUB_API_BASE, token = it.token) } },
        target = { settings.load()?.target },
    )

    private val _state = MutableStateFlow(LibraryUiState())
    val state: StateFlow<LibraryUiState> = _state.asStateFlow()

    private val _settingsState = MutableStateFlow(SettingsUiState())
    val settingsState: StateFlow<SettingsUiState> = _settingsState.asStateFlow()

    // Un sync chiesto mentre un altro è in corso (voce appena creata) parte appena quello finisce
    private var resyncRequested = false
    private val reloadMutex = Mutex()

    init {
        viewModelScope.launch {
            reload()
            // Anche dopo la morte del processo la schermata impostazioni riparte coi valori salvati
            loadSettingsForm()
            if (_state.value.configured) sync()
        }
    }

    fun setQuery(query: String) = _state.update { it.copy(query = query) }

    fun setSection(sectionUuid: String?) = _state.update { it.copy(sectionUuid = sectionUuid) }

    fun consumeMessage() = _state.update { it.copy(message = null) }

    fun showMessage(text: String) = _state.update { it.copy(message = text) }

    fun sync() {
        if (_state.value.syncing) {
            resyncRequested = true
            return
        }
        viewModelScope.launch {
            _state.update { it.copy(syncing = true) }
            var text: String
            do {
                resyncRequested = false
                text = attempt { repository.sync() }.fold(
                    onSuccess = { outcome -> syncDoneMessage(outcome.pushed) },
                    onFailure = { failure(it) },
                )
            } while (resyncRequested)
            reload()
            _state.update { it.copy(syncing = false, message = text) }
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
                .onSuccess {
                    onSaved()
                    reload()
                    if (_state.value.configured) sync() else _state.update { it.copy(message = string(R.string.entry_saved_offline)) }
                }
        }
    }

    fun openSettings() {
        viewModelScope.launch { loadSettingsForm() }
    }

    /** Verifica repo e token su GitHub prima di salvarli; [onSaved] solo se la verifica passa. */
    fun saveSettings(repoText: String, path: String, token: String, onSaved: () -> Unit) {
        val repo = Presentation.parseRepoRef(repoText)
            ?: return _settingsState.update { it.copy(error = string(R.string.settings_repo_invalid)) }
        viewModelScope.launch {
            _settingsState.update { it.copy(checking = true, error = null) }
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
                GitHubClient(baseUrl = BuildConfig.GITHUB_API_BASE, token = config.token).checkRepo(config.target)
                settings.save(config)
                true
            }
            val error = result.fold(
                onSuccess = { saved -> if (saved) null else string(R.string.settings_token_required) },
                onFailure = ::failure,
            )
            _settingsState.update { it.copy(checking = false, error = error, hasToken = it.hasToken || error == null) }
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
        attempt { Triple(repository.library(), repository.pendingUuids(), settings.load() != null) }
            .onSuccess { (library, pending, configured) ->
                _state.update { current ->
                    // Una sezione cancellata sul PC non resta come filtro che svuota la lista
                    val section = current.sectionUuid?.takeIf { uuid -> library.sections.any { it.uuid == uuid } }
                    current.copy(
                        loaded = true, library = library, pending = pending, configured = configured,
                        loadError = null, sectionUuid = section,
                    )
                }
            }.onFailure { error ->
                _state.update { it.copy(loaded = true, loadError = failure(error)) }
            }
    }

    /** Esegue [block] su IO; come runCatching ma lascia passare la cancellazione della coroutine. */
    private suspend fun <T> attempt(block: () -> T): Result<T> = try {
        Result.success(withContext(Dispatchers.IO) { block() })
    } catch (err: CancellationException) {
        throw err
    } catch (err: Exception) {
        Result.failure(err)
    }

    private fun syncDoneMessage(pushed: Int): String =
        if (pushed > 0) {
            getApplication<Application>().resources.getQuantityString(R.plurals.sync_pushed, pushed, pushed)
        } else {
            string(R.string.sync_done)
        }

    private fun failure(error: Throwable): String {
        // Solo tipo e messaggio: i messaggi del client non contengono mai il token
        Log.w(TAG, "Operazione fallita: ${error::class.simpleName}: ${error.message}")
        return errorMessage(getApplication<Application>().resources, error)
    }

    private fun string(id: Int, vararg args: Any): String = getApplication<Application>().getString(id, *args)

    private companion object {
        const val TAG = "CommandQuiver"
    }
}
