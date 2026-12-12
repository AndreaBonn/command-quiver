package com.github.commandquiver.android.ui

import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import com.github.commandquiver.android.R
import com.github.commandquiver.android.core.LibrarySelection

/** Stella tolta nella vista Preferiti; [nonce] fa ripartire l'avviso anche togliendo di nuovo la stessa voce. */
private data class Unstarred(val uuid: String, val nonce: Int)

/**
 * Le azioni della lista con la stella avvolta: nella vista Preferiti la card sparisce appena si toglie la stella,
 * quindi compare «Tolta dai preferiti» con Annulla. Fuori dai Preferiti la voce resta a schermo e l'avviso non serve.
 */
@Composable
internal fun favoriteUndoActions(state: LibraryUiState, prefs: ListPrefs, actions: LibraryActions, snackbar: SnackbarHostState): LibraryActions {
    var unstarred by remember { mutableStateOf<Unstarred?>(null) }
    val message = stringResource(R.string.favorite_removed)
    val undoLabel = stringResource(R.string.action_undo)
    val onAdd by rememberUpdatedState(actions.onAddFavorite)
    val deletePending = state.pendingDeleteUuid != null
    LaunchedEffect(unstarred) {
        val removed = unstarred ?: return@LaunchedEffect
        // showSnackbar si serializza: si chiude l'avviso precedente, ma mai l'Annulla di un'eliminazione ancora in
        // attesa, che non ricomparirebbe più; in quel caso questo avviso aspetta il suo turno
        if (!deletePending) snackbar.currentSnackbarData?.dismiss()
        val result = snackbar.showSnackbar(message = message, actionLabel = undoLabel, duration = SnackbarDuration.Long)
        if (result == SnackbarResult.ActionPerformed) onAdd(removed.uuid)
    }
    return actions.copy(onToggleFavorite = { uuid ->
        if (state.selection == LibrarySelection.Favorites && uuid in prefs.favorites.uuids) {
            unstarred = Unstarred(uuid = uuid, nonce = (unstarred?.nonce ?: 0) + 1)
        }
        actions.onToggleFavorite(uuid)
    })
}
