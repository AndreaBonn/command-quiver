package com.github.commandquiver.android.ui

import android.app.Application
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.github.commandquiver.android.BuildConfig
import com.github.commandquiver.android.R
import com.github.commandquiver.android.core.Presentation
import com.github.commandquiver.android.settings.SyncConfig
import com.github.commandquiver.android.settings.SyncSettings
import com.github.commandquiver.android.settings.UiPrefs
import com.github.commandquiver.android.settings.currentLanguage
import com.github.commandquiver.android.settings.localizedContext
import com.github.commandquiver.android.sync.GitHubClient
import com.github.commandquiver.android.sync.GitHubErrorKind
import com.github.commandquiver.android.sync.GitHubException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Modulo delle impostazioni di sync: verifica repo e token su GitHub e li salva; il sync lo avvia chi lo chiama. */
class SettingsViewModel(
    private val settings: SettingsStore,
    private val newClient: (token: String) -> GitHubClient,
    private val texts: UiTexts,
    private val io: CoroutineDispatcher = Dispatchers.IO,
) : ViewModel() {

    private val _settingsState = MutableStateFlow(SettingsUiState())
    val settingsState: StateFlow<SettingsUiState> = _settingsState.asStateFlow()

    // Il modulo è a schermo: la verifica (secondi di rete) può finire dopo che l'utente è andato altrove,
    // e allora non deve spostarlo di schermata né lasciare l'errore in un modulo che nessuno guarda
    private var formVisible = true

    init {
        // Anche dopo la morte del processo la schermata impostazioni riparte coi valori salvati
        viewModelScope.launch { loadSettingsForm() }
    }

    fun openSettings() {
        viewModelScope.launch { loadSettingsForm() }
    }

    /** Chiamata dalla navigazione a ogni composizione: vero solo mentre la schermata impostazioni è aperta. */
    fun setFormVisible(visible: Boolean) {
        formVisible = visible
    }

    fun clearSettingsError() = _settingsState.update { it.copy(error = null, errorField = null) }

    /**
     * Verifica repo e token su GitHub prima di salvarli. A salvataggio riuscito chiama [onConfigured]
     * (la libreria si segna collegata e avvia il sync), poi [onSaved] per chiudere la schermata, solo se
     * l'utente è ancora lì. Un errore arrivato a modulo chiuso va a [onFailedAway].
     */
    fun saveSettings(
        repoText: String,
        path: String,
        token: String,
        onConfigured: () -> Unit,
        onFailedAway: (String) -> Unit = {},
        onSaved: () -> Unit,
    ) {
        val repo = Presentation.parseRepoRef(repoText)
            ?: return _settingsState.update {
                it.copy(error = texts.string(R.string.settings_repo_invalid), errorField = SettingsField.REPO)
            }
        viewModelScope.launch {
            _settingsState.update { it.copy(checking = true, error = null, errorField = null) }
            val result = attemptOn(io) {
                // Token vuoto = tieni quello salvato; la decifratura col Keystore resta fuori dal main thread
                val effectiveToken = token.trim().ifEmpty { settings.load()?.token.orEmpty() }
                if (effectiveToken.isEmpty()) return@attemptOn false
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
                onSuccess = { saved ->
                    if (saved) null to null else texts.string(R.string.settings_token_required) to SettingsField.TOKEN
                },
                onFailure = { texts.failure(it) to fieldOf(it) },
            )
            _settingsState.update {
                it.copy(checking = false, error = error, errorField = field, hasToken = it.hasToken || error == null)
            }
            if (error == null) {
                onConfigured()
                if (formVisible) onSaved()
            } else if (!formVisible) {
                onFailedAway(error)
            }
        }
    }

    private suspend fun loadSettingsForm() {
        val config = attemptOn(io) { settings.load() }.getOrNull()
        _settingsState.value = SettingsUiState(
            repo = config?.let { "${it.owner}/${it.repo}" }.orEmpty(),
            path = config?.path ?: SyncSettings.DEFAULT_PATH,
            hasToken = config != null,
            // Riaprire il modulo durante una verifica non la spegne: "Collega" ne avvierebbe una seconda
            checking = _settingsState.value.checking,
        )
    }

    private fun fieldOf(error: Throwable): SettingsField? = when ((error as? GitHubException)?.kind) {
        GitHubErrorKind.BAD_TOKEN, GitHubErrorKind.FORBIDDEN -> SettingsField.TOKEN
        GitHubErrorKind.NOT_FOUND, GitHubErrorKind.MOVED -> SettingsField.REPO
        else -> null
    }

    companion object {
        /** Costruzione di produzione: Keystore e rete veri, testi nella lingua scelta. */
        fun factory(app: Application): ViewModelProvider.Factory = viewModelFactory {
            initializer {
                SettingsViewModel(
                    settings = productionSettings(app),
                    newClient = ::productionClient,
                    texts = AndroidUiTexts { localizedContext(base = app, language = UiPrefs(app).currentLanguage(app)) },
                )
            }
        }

        internal fun productionSettings(app: Application): SettingsStore = object : SettingsStore {
            private val prefs = SyncSettings(app)
            override fun load() = prefs.load()
            override fun save(config: SyncConfig) = prefs.save(config)
        }

        internal fun productionClient(token: String) = GitHubClient(baseUrl = BuildConfig.GITHUB_API_BASE, token = token)
    }
}
