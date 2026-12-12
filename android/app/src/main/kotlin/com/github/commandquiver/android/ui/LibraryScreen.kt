package com.github.commandquiver.android.ui

import com.github.commandquiver.android.core.Favorites
import com.github.commandquiver.android.core.LibrarySelection
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.github.commandquiver.android.R
import com.github.commandquiver.android.core.Entry
import com.github.commandquiver.android.core.SortMode
import kotlinx.coroutines.delay

private const val SLOW_SYNC_MS = 15_000L

/** Azioni della schermata principale, raccolte per non superare quattro parametri. */
data class LibraryActions(
    val onQuery: (String) -> Unit,
    val onSection: (LibrarySelection) -> Unit,
    val onSync: () -> Unit,
    val onCopy: (Entry) -> Unit,
    val onNewEntry: () -> Unit,
    val onNewEntryWith: (content: String) -> Unit,
    val onSettings: () -> Unit,
    val onDemo: () -> Unit,
    val onMessageShown: () -> Unit,
    val onEdit: (Entry) -> Unit = {},
    val onDelete: (Entry) -> Unit = {},
    val onUndoDelete: () -> Unit = {},
    val onSections: () -> Unit = {},
    val onImport: () -> Unit = {},
    val onExport: () -> Unit = {},
    val onSort: (SortMode) -> Unit = {},
    /** Sposta [uuid] di un posto dentro la lista mostrata [visible]. */
    val onMove: (visible: List<String>, uuid: String, up: Boolean) -> Unit = { _, _, _ -> },
    /** Fine del trascinamento: porta [uuid] sulla riga [targetIndex] della lista mostrata [visible]. */
    val onDragTo: (visible: List<String>, uuid: String, targetIndex: Int) -> Unit = { _, _, _ -> },
    /** Accende o spegne la stella della voce [uuid]: preferiti solo locali. */
    val onToggleFavorite: (uuid: String) -> Unit = {},
    /** Rimette la stella su [uuid]: l'Annulla dopo averla tolta nella vista Preferiti. */
    val onAddFavorite: (uuid: String) -> Unit = {},
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LibraryScreen(
    state: LibraryUiState,
    actions: LibraryActions,
    showCopyHint: Boolean,
    prefs: ListPrefs = ListPrefs(),
) {
    val snackbar = remember { SnackbarHostState() }
    LaunchedEffect(state.message) {
        state.message?.let {
            // Prima mostrare, poi consumare: azzerare il messaggio cambia la chiave e annullerebbe lo snackbar
            snackbar.showSnackbar(it)
            actions.onMessageShown()
        }
    }
    UndoDeleteSnackbar(snackbar = snackbar, pendingUuid = state.pendingDeleteUuid, onUndo = actions.onUndoDelete)
    val listActions = favoriteUndoActions(state = state, prefs = prefs, actions = actions, snackbar = snackbar)
    val listState = rememberLazyListState()
    val fabVisible = rememberFabVisibility(listState, resetKey = state.query to state.selection)
    // Libreria vuota e niente da cercare: ricerca e filtri distrarrebbero dall'unica azione utile
    val empty = state.loaded && state.loadError == null && state.library.entries.isEmpty() && state.query.isBlank()
    Scaffold(
        floatingActionButton = {
            AnimatedVisibility(visible = fabVisible, enter = scaleIn(), exit = scaleOut()) {
                ExtendedFloatingActionButton(
                    onClick = actions.onNewEntry,
                    icon = { Icon(painterResource(R.drawable.ic_add), contentDescription = null) },
                    text = { Text(stringResource(R.string.action_new_entry)) },
                )
            }
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        Column(Modifier.padding(padding).fillMaxSize()) {
            if (empty) TitleRow(actions = actions)
            else SearchHeader(state.query, actions.onQuery, actions.onSettings, actions.onSections)
            SyncProgress(syncing = state.syncing)
            if (state.configured) SyncStatusRow(state = state, onSync = actions.onSync)
            if (state.showingDemo) DemoBanner(onConfigure = actions.onSettings)
            if (!empty) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    SortMenu(current = prefs.order.sort, onSort = actions.onSort, modifier = Modifier.padding(start = 8.dp))
                    SectionChips(
                        state = state,
                        onSection = actions.onSection,
                        // Senza preferiti letti o sugli esempi la chip non c'è: una stella non si potrebbe accendere
                        favoriteCount = Favorites.present(prefs.favorites.uuids, state.library).size
                            .takeIf { prefs.favorites.loaded && !state.showingDemo },
                        modifier = Modifier.weight(1f),
                    )
                    TransferMenu(canExport = !state.showingDemo, onImport = actions.onImport, onExport = actions.onExport)
                }
            }
            if (showCopyHint && !empty) CopyHint()
            PullToRefreshBox(
                isRefreshing = state.syncing,
                onRefresh = actions.onSync,
                modifier = Modifier.fillMaxSize(),
            ) {
                LibraryContent(state = state, prefs = prefs, actions = listActions, listState = listState)
            }
        }
    }
}

/** Il + si nasconde mentre si scorre verso il basso, così non copre il «Copia» delle voci che ci passano sotto. */
@Composable
private fun rememberFabVisibility(listState: LazyListState, resetKey: Any): Boolean {
    // Un filtro nuovo riparte dalla cima: il + torna visibile anche se la lista sparisce perché vuota
    var visible by remember(resetKey) { mutableStateOf(true) }
    LaunchedEffect(listState, resetKey) {
        var previous = 0 to 0
        snapshotFlow { listState.firstVisibleItemIndex to listState.firstVisibleItemScrollOffset }.collect { current ->
            val scrollingDown = current.first > previous.first ||
                (current.first == previous.first && current.second > previous.second)
            visible = !scrollingDown
            previous = current
        }
    }
    return visible
}

@Composable
private fun TitleRow(actions: LibraryActions) {
    Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp, top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(R.string.app_name), style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
        // Libreria vuota: l'import è l'azione più utile dopo «Nuova voce», e non c'è niente da esportare
        TransferMenu(canExport = false, onImport = actions.onImport, onExport = actions.onExport)
        IconButton(onClick = actions.onSections) {
            Icon(painterResource(R.drawable.ic_folder), contentDescription = stringResource(R.string.sections_manage))
        }
        IconButton(onClick = actions.onSettings) {
            Icon(painterResource(R.drawable.ic_settings), contentDescription = stringResource(R.string.action_settings))
        }
    }
}

@Composable
private fun SyncProgress(syncing: Boolean) {
    var slow by remember { mutableStateOf(false) }
    LaunchedEffect(syncing) {
        slow = false
        if (syncing) {
            delay(SLOW_SYNC_MS)
            slow = true
        }
    }
    if (!syncing) return
    LinearProgressIndicator(Modifier.fillMaxWidth())
    if (slow) {
        Text(stringResource(R.string.sync_slow), Modifier.padding(horizontal = 16.dp, vertical = 4.dp))
    }
}

/**
 * «Eliminata» con «Annulla» finché la voce è in attesa: la durata la decide il ViewModel (`UNDO_WINDOW_MS`),
 * lo snackbar resta finché `pendingUuid` non torna nullo, così le due durate non possono divergere.
 */
@Composable
private fun UndoDeleteSnackbar(snackbar: SnackbarHostState, pendingUuid: String?, onUndo: () -> Unit) {
    if (pendingUuid == null) return
    val message = stringResource(R.string.entry_deleted)
    val undoLabel = stringResource(R.string.action_undo)
    // Chiave = uuid: una seconda eliminazione riavvia lo snackbar; quando la voce non è più in attesa l'effetto
    // viene annullato e showSnackbar toglie il messaggio dallo schermo
    LaunchedEffect(pendingUuid) {
        // showSnackbar si serializza: un messaggio breve a schermo farebbe aspettare l'Annulla (fino a 4 s) o lo perderebbe
        snackbar.currentSnackbarData?.dismiss()
        val result = snackbar.showSnackbar(message = message, actionLabel = undoLabel, duration = SnackbarDuration.Indefinite)
        if (result == SnackbarResult.ActionPerformed) onUndo()
    }
}
