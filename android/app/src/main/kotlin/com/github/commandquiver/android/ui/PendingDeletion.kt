package com.github.commandquiver.android.ui

import com.github.commandquiver.android.sync.VaultRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Finestra di Annulla dell'eliminazione di una voce: la voce sparisce subito dalla lista e si cancella
 * davvero dopo [UNDO_WINDOW_MS], salvo [undo]. Scrive su [state] la voce in attesa e gli errori.
 */
internal class PendingDeletion(
    private val scope: CoroutineScope,
    private val state: MutableStateFlow<LibraryUiState>,
    private val repository: VaultRepository,
    private val texts: UiTexts,
    private val reload: suspend () -> Unit,
    private val reloadAndSync: suspend () -> Unit,
) {
    private var undoJob: Job? = null

    // Eliminazioni confermate ma non ancora scritte: un reload nel mezzo non deve far riapparire la voce
    private val committing = mutableSetOf<String>()

    /** Le voci da tenere fuori dalla lista: confermate e non ancora scritte, più quella ancora annullabile. */
    fun hidden(current: LibraryUiState): Set<String> = committing + setOfNotNull(current.pendingDeleteUuid)

    fun request(uuid: String) {
        if (state.value.showingDemo) return
        flush()
        state.update { it.copy(pendingDeleteUuid = uuid, library = it.library.without(setOf(uuid))) }
        undoJob = scope.launch {
            delay(UNDO_WINDOW_MS)
            flush()
        }
    }

    fun undo() {
        if (state.value.pendingDeleteUuid == null) return
        undoJob?.cancel()
        state.update { it.copy(pendingDeleteUuid = null) }
        scope.launch { reload() }
    }

    fun flush() {
        val uuid = state.value.pendingDeleteUuid ?: return
        undoJob?.cancel()
        committing += uuid
        state.update { it.copy(pendingDeleteUuid = null) }
        // Scrittura locale sincrona (un file piccolo): da `onStop` il processo può morire prima che parta una
        // coroutine, e la cancellazione andrebbe persa. Solo reload e sync restano asincroni
        val deleteError = try {
            repository.deleteEntry(uuid)
            null
        } catch (error: Exception) {
            error
        }
        deleteError?.let { error -> state.update { it.copy(message = texts.failure(error)) } }
        // Su Main.immediate il corpo parte subito: `committing` si svuota solo dopo il reload che legge il file
        // già scritto, altrimenti un reload partito prima della scrittura pubblicherebbe di nuovo la voce.
        // Se la scrittura è fallita la voce c'è ancora e deve tornare in lista con questo stesso reload
        scope.launch {
            if (deleteError != null) committing -= uuid
            try {
                reloadAndSync()
            } finally {
                committing -= uuid
            }
        }
    }
}
