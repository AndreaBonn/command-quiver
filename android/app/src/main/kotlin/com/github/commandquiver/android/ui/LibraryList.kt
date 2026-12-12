package com.github.commandquiver.android.ui

import com.github.commandquiver.android.core.sectionUuid
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.github.commandquiver.android.R
import com.github.commandquiver.android.core.Entry
import com.github.commandquiver.android.core.LibraryFilter
import com.github.commandquiver.android.core.LibraryOverview
import com.github.commandquiver.android.core.LibraryView
import com.github.commandquiver.android.core.ListRequest
import com.github.commandquiver.android.core.SortMode
import sh.calvin.reorderable.ReorderableCollectionItemScope
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.rememberReorderableLazyListState

@Composable
internal fun LibraryContent(state: LibraryUiState, prefs: ListPrefs, actions: LibraryActions, listState: LazyListState) {
    val order = prefs.order
    val visible = rememberVisibleEntries(state = state, prefs = prefs)
    ScrollToPinned(pinnedUuid = state.pinnedUuid, visible = visible, listState = listState)
    when {
        !state.loaded -> LinearProgressIndicator(Modifier.fillMaxWidth().padding(16.dp))
        state.loadError != null -> EmptyState(
            title = stringResource(R.string.error_title),
            body = state.loadError,
            action = EmptyAction(stringResource(R.string.action_retry), actions.onSync),
        )
        visible.isEmpty() -> NoEntries(state = state, actions = actions)
        else -> ReorderableEntries(EntryRowsInput(state, order, prefs.favorites, actions), listState = listState, visible = visible)
    }
}

@Composable
private fun rememberVisibleEntries(state: LibraryUiState, prefs: ListPrefs): List<Entry> {
    val order = prefs.order
    // In ordine personale la voce appena creata non sale in cima: lo spostamento deve vedere la lista com'è
    val personal = order.sort == SortMode.PERSONAL
    return remember(state.library, state.query, state.selection, state.pinnedUuid, order, prefs.favorites.uuids) {
        val request = ListRequest(query = state.query, selection = state.selection, sort = order.sort, positions = order.positions)
        LibraryOverview.pinnedFirst(
            LibraryView.groups(library = state.library, request = request, favorites = prefs.favorites.uuids).all,
            pinned = state.pinnedUuid.takeUnless { personal },
        )
    }
}

// La lista tiene la posizione per chiave: la voce appena creata entrerebbe in cima ma fuori schermo.
// Si scorre quando compare davvero in testa, cioè dopo il ricaricamento che segue il salvataggio
@Composable
private fun ScrollToPinned(pinnedUuid: String?, visible: List<Entry>, listState: LazyListState) {
    val pinnedOnTop = pinnedUuid != null && visible.firstOrNull()?.uuid == pinnedUuid
    LaunchedEffect(pinnedUuid, pinnedOnTop) { if (pinnedOnTop) listState.scrollToItem(0) }
}

/** Ciò che ogni riga della lista legge dalla schermata; [dragged] si rilegge al rilascio del trascinamento. */
private class EntryRows(
    val state: LibraryUiState,
    val favorites: FavoritesState,
    val actions: LibraryActions,
    val canReorder: Boolean,
    val visibleUuids: List<String>,
    val dragged: () -> List<Entry>,
)

/** Preferenze locali della lista: ordinamento e preferiti, entrambi solo sul telefono. */
data class ListPrefs(val order: OrderState = OrderState(), val favorites: FavoritesState = FavoritesState())

/** Stato della schermata che la lista riordinabile legge. */
private class EntryRowsInput(val state: LibraryUiState, val order: OrderState, val favorites: FavoritesState, val actions: LibraryActions)

@Composable
private fun ReorderableEntries(input: EntryRowsInput, listState: LazyListState, visible: List<Entry>) {
    val state = input.state
    val order = input.order
    val actions = input.actions
    // Sposta su/giù solo in ordine personale, senza ricerca (la lista filtrata non è l'ordine vero) e non sugli esempi
    val canReorder = order.sort == SortMode.PERSONAL && state.query.isBlank() && !state.showingDemo
    // Durante il trascinamento la lista si riordina qui; l'ordine vero si salva solo al rilascio
    var dragged by remember(visible) { mutableStateOf(visible) }
    val reorderState = rememberReorderableLazyListState(listState) { from, to ->
        dragged = dragged.toMutableList().apply { add(to.index, removeAt(from.index)) }
    }
    val rows = EntryRows(state, input.favorites, actions, canReorder, visible.map { it.uuid }) { dragged }
    LazyColumn(
        state = listState,
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        itemsIndexed(dragged, key = { _, entry -> entry.uuid }) { index, entry ->
            ReorderableItem(reorderState, key = entry.uuid) {
                EntryRow(entry = entry, index = index, lastIndex = dragged.lastIndex, rows = rows)
            }
        }
    }
}

@Composable
private fun ReorderableCollectionItemScope.EntryRow(entry: Entry, index: Int, lastIndex: Int, rows: EntryRows) {
    val state = rows.state
    val visibleUuids = rows.visibleUuids
    EntryCard(
        modifier = Modifier.longPressDraggableHandle(
            enabled = rows.canReorder,
            onDragStopped = {
                val target = rows.dragged().indexOfFirst { it.uuid == entry.uuid }
                rows.actions.onDragTo(visibleUuids, entry.uuid, target)
            },
        ),
        entry = entry,
        info = EntryCardInfo(
            // Dentro una sezione filtrata il nome della sezione ripeterebbe il filtro
            sectionName = if (state.selection.sectionUuid == null) LibraryFilter.sectionName(state.library, entry.sectionUuid) else "",
            pending = entry.uuid in state.pending,
            pinned = entry.uuid == state.pinnedUuid,
            copied = entry.uuid == state.copiedUuid,
            canMoveUp = rows.canReorder && index > 0,
            canMoveDown = rows.canReorder && index < lastIndex,
            favorite = entry.uuid in rows.favorites.uuids,
            showFavorite = rows.favorites.loaded && !state.showingDemo,
        ),
        actions = entryCardActions(entry = entry, actions = rows.actions, visibleUuids = visibleUuids),
    )
}

private fun entryCardActions(entry: Entry, actions: LibraryActions, visibleUuids: List<String>) = EntryCardActions(
    onCopy = { actions.onCopy(entry) },
    onTag = { tag -> actions.onQuery(LibraryFilter.TAG_PREFIX + tag) },
    onEdit = { actions.onEdit(entry) },
    onDelete = { actions.onDelete(entry) },
    onMoveUp = { actions.onMove(visibleUuids, entry.uuid, true) },
    onMoveDown = { actions.onMove(visibleUuids, entry.uuid, false) },
    onToggleFavorite = { actions.onToggleFavorite(entry.uuid) },
)
