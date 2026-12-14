package com.github.commandquiver.android.ui

import android.app.Application
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.github.commandquiver.android.BuildConfig
import com.github.commandquiver.android.core.ReleaseInfo
import com.github.commandquiver.android.settings.UiPrefs
import com.github.commandquiver.android.update.UpdateChecker
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

private const val LOG_TAG = "UpdateViewModel"

/**
 * Esegue il controllo e trasforma ogni errore imprevisto in «nessun aggiornamento»: rete e JSON sono già
 * gestiti, questo ferma il resto, perché una funzione accessoria non deve far chiudere l'app all'avvio.
 */
internal fun checkOrNull(
    onError: (Exception) -> Unit = { Log.w(LOG_TAG, "Controllo aggiornamenti fallito: ${it::class.simpleName}: ${it.message}") },
    check: () -> ReleaseInfo?,
): ReleaseInfo? = try {
    check()
} catch (err: CancellationException) {
    throw err
} catch (err: Exception) {
    onError(err)
    null
}

/**
 * Controlla gli aggiornamenti una volta, alla creazione. Lo stato vive qui e non nell'Activity:
 * una rotazione non fa sparire il dialog, che altrimenti tornerebbe solo dopo 24 ore.
 */
class UpdateViewModel(
    check: () -> ReleaseInfo?,
    io: CoroutineDispatcher = Dispatchers.IO,
) : ViewModel() {

    private val _available = MutableStateFlow<ReleaseInfo?>(null)
    val available: StateFlow<ReleaseInfo?> = _available.asStateFlow()

    init {
        viewModelScope.launch(io) { _available.value = checkOrNull(check = check) }
    }

    fun dismiss() {
        _available.value = null
    }

    companion object {
        fun factory(app: Application): ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val checker = UpdateChecker(store = UiPrefs(app))
                // Solo in release: test strumentali ed e2e sull'emulatore non devono uscire verso GitHub
                UpdateViewModel(check = { if (BuildConfig.UPDATE_CHECK) checker.check(BuildConfig.VERSION_CODE) else null })
            }
        }
    }
}
