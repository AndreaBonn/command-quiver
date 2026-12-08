package com.github.commandquiver.android.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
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
import com.github.commandquiver.android.core.LibraryFilter
import com.github.commandquiver.android.core.LibraryOverview
import kotlinx.coroutines.delay

private const val SLOW_SYNC_MS = 15_000L

/** Azioni della schermata principale, raccolte per non superare quattro parametri. */
data class LibraryActions(
    val onQuery: (String) -> Unit,
    val onSection: (String?) -> Unit,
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
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LibraryScreen(state: LibraryUiState, actions: LibraryActions, showCopyHint: Boolean) {
    val snackbar = remember { SnackbarHostState() }
    LaunchedEffect(state.message) {
        state.message?.let {
            // Prima mostrare, poi consumare: azzerare il messaggio cambia la chiave e annullerebbe lo snackbar
            snackbar.showSnackbar(it)
            actions.onMessageShown()
        }
    }
    UndoDeleteSnackbar(snackbar = snackbar, pendingUuid = state.pendingDeleteUuid, onUndo = actions.onUndoDelete)
    val listState = rememberLazyListState()
    val fabVisible = rememberFabVisibility(listState, resetKey = state.query to state.sectionUuid)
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
            if (empty) TitleRow(onSettings = actions.onSettings, onSections = actions.onSections)
            else SearchHeader(state.query, actions.onQuery, actions.onSettings, actions.onSections)
            SyncProgress(syncing = state.syncing)
            if (state.configured) SyncStatusRow(state = state, onSync = actions.onSync)
            if (state.showingDemo) DemoBanner(onConfigure = actions.onSettings)
            if (!empty) SectionChips(state = state, onSection = actions.onSection)
            if (showCopyHint && !empty) CopyHint()
            PullToRefreshBox(
                isRefreshing = state.syncing,
                onRefresh = actions.onSync,
                modifier = Modifier.fillMaxSize(),
            ) {
                LibraryContent(state = state, actions = actions, listState = listState)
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
private fun TitleRow(onSettings: () -> Unit, onSections: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp, top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(R.string.app_name), style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
        IconButton(onClick = onSections) {
            Icon(painterResource(R.drawable.ic_folder), contentDescription = stringResource(R.string.sections_manage))
        }
        IconButton(onClick = onSettings) {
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

@Composable
private fun LibraryContent(state: LibraryUiState, actions: LibraryActions, listState: LazyListState) {
    val visible = remember(state.library, state.query, state.sectionUuid, state.pinnedUuid) {
        LibraryOverview.pinnedFirst(
            LibraryFilter.apply(library = state.library, query = state.query, sectionUuid = state.sectionUuid),
            pinned = state.pinnedUuid,
        )
    }
    // La lista tiene la posizione per chiave: la voce appena creata entrerebbe in cima ma fuori schermo.
    // Si scorre quando compare davvero in testa, cioè dopo il ricaricamento che segue il salvataggio
    val pinnedOnTop = state.pinnedUuid != null && visible.firstOrNull()?.uuid == state.pinnedUuid
    LaunchedEffect(state.pinnedUuid, pinnedOnTop) { if (pinnedOnTop) listState.scrollToItem(0) }
    when {
        !state.loaded -> LinearProgressIndicator(Modifier.fillMaxWidth().padding(16.dp))
        state.loadError != null -> EmptyState(
            title = stringResource(R.string.error_title),
            body = state.loadError,
            action = EmptyAction(stringResource(R.string.action_retry), actions.onSync),
        )
        visible.isEmpty() -> NoEntries(state = state, actions = actions)
        else -> LazyColumn(
            state = listState,
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 96.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            items(visible, key = { it.uuid }) { entry ->
                EntryCard(
                    entry = entry,
                    info = EntryCardInfo(
                        // Dentro una sezione filtrata il nome della sezione ripeterebbe il filtro
                        sectionName = if (state.sectionUuid == null) LibraryFilter.sectionName(state.library, entry.sectionUuid) else "",
                        pending = entry.uuid in state.pending,
                        pinned = entry.uuid == state.pinnedUuid,
                        copied = entry.uuid == state.copiedUuid,
                    ),
                    actions = EntryCardActions(
                        onCopy = { actions.onCopy(entry) },
                        onTag = { tag -> actions.onQuery(LibraryFilter.TAG_PREFIX + tag) },
                        onEdit = { actions.onEdit(entry) },
                        onDelete = { actions.onDelete(entry) },
                    ),
                )
            }
        }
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
