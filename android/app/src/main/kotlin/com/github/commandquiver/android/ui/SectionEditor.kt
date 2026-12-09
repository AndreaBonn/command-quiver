package com.github.commandquiver.android.ui

import com.github.commandquiver.android.sync.VaultRepository
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/** Scrittura, ricarica e sync dopo ogni modifica riuscita alle sezioni, come per le voci. */
internal class SectionEditor(
    private val scope: CoroutineScope,
    private val repository: VaultRepository,
    private val texts: UiTexts,
    private val io: CoroutineDispatcher,
    private val reloadAndSync: suspend () -> Unit,
) {
    /** Crea una sezione; [onError] porta il messaggio localizzato (nome vuoto o duplicato) e non scrive nulla. */
    fun create(name: String, onSaved: () -> Unit, onError: (String) -> Unit) =
        edit(onSaved = onSaved, onError = onError) { repository.createSection(name) }

    /** Rinomina la sezione [uuid]; stessi errori di [create]. */
    fun rename(uuid: String, name: String, onSaved: () -> Unit, onError: (String) -> Unit) =
        edit(onSaved = onSaved, onError = onError) { repository.renameSection(uuid, name) }

    /** Elimina la sezione [uuid]; la predefinita è rifiutata con un messaggio. */
    fun delete(uuid: String, onSaved: () -> Unit, onError: (String) -> Unit) =
        edit(onSaved = onSaved, onError = onError) { repository.deleteSection(uuid) }

    private fun edit(onSaved: () -> Unit, onError: (String) -> Unit, write: () -> Unit) {
        scope.launch {
            attemptOn(io) { write() }
                .onFailure { onError(sectionFailureMessage(texts, it)) }
                .onSuccess {
                    onSaved()
                    reloadAndSync()
                }
        }
    }
}
