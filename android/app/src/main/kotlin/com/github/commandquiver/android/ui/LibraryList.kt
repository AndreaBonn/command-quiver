package com.github.commandquiver.android.ui

import com.github.commandquiver.android.core.sectionUuid
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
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
import com.github.commandquiver.android.core.GroupMove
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
    val shown = rememberVisibleEntries(state = state, prefs = prefs)
    val visible = shown.rows
    ScrollToPinned(pinnedUuid = state.pinnedUuid, visible = visible, listState = listState)
    when {
        !state.loaded -> LinearProgressIndicator(Modifier.fillMaxWidth().padding(16.dp))
        state.loadError != null -> EmptyState(
            title = stringResource(R.string.error_title),
            body = state.loadError,
            action = EmptyAction(stringResource(R.string.action_retry), actions.onSync),
        )
        visible.isEmpty() -> NoEntries(state = state, actions = actions)
        shown.headed -> FavoritesSearchList(EntryRowsInput(state, order, prefs.favorites, actions), rows = visible, listState = listState)
        else -> ReorderableEntries(EntryRowsInput(state, order, prefs.favorites, actions), listState = listState, visible = visible)
    }
}

@Composable
private fun rememberVisibleEntries(state: LibraryUiState, prefs: ListPrefs): VisibleEntries {
    val order = prefs.order
    // In ordine personale la voce appena creata non sale in cima: lo spostamento deve vedere la lista com'è
    val personal = order.sort == SortMode.PERSONAL
    return remember(state.library, state.query, state.selection, state.pinnedUuid, order, prefs.favorites.uuids) {
        val request = ListRequest(query = state.query, selection = state.selection, sort = order.sort, positions = order.positions)
        val groups = LibraryView.groups(library = state.library, request = request, favorites = prefs.favorites.uuids)
        VisibleEntries(rows = LibraryView.visible(groups = groups, pinned = state.pinnedUuid.takeUnless { personal }), headed = groups.headed)
    }
}

// La lista tiene la posizione per chiave: la voce appena creata entrerebbe in cima ma fuori schermo.
// Si scorre quando compare davvero in testa, cioè dopo il ricaricamento che segue il salvataggio
@Composable
private fun ScrollToPinned(pinnedUuid: String?, visible: List<Entry>, listState: LazyListState) {
    // Con dei preferiti la voce nuova sta in cima alle altre, sotto i preferiti: si scorre fino a lei, non alla riga 0
    val pinnedIndex = if (pinnedUuid == null) -1 else visible.indexOfFirst { it.uuid == pinnedUuid }
    LaunchedEffect(pinnedUuid, pinnedIndex >= 0) { if (pinnedIndex >= 0) listState.scrollToItem(pinnedIndex) }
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

/** Righe a schermo; [headed] = ricerca dai Preferiti, in due gruppi con intestazione. */
private class VisibleEntries(val rows: List<Entry>, val headed: Boolean)

/** Stato della schermata che la lista legge. */
internal class EntryRowsInput(val state: LibraryUiState, val order: OrderState, val favorites: FavoritesState, val actions: LibraryActions)

@Composable
private fun ReorderableEntries(input: EntryRowsInput, listState: LazyListState, visible: List<Entry>) {
    val state = input.state
    val order = input.order
    val actions = input.actions
    // Sposta su/giù solo in ordine personale, senza ricerca (la lista filtrata non è l'ordine vero) e non sugli esempi
    val canReorder = order.sort == SortMode.PERSONAL && state.query.isBlank() && !state.showingDemo
    // Durante il trascinamento la lista si riordina qui; l'ordine vero si salva solo al rilascio
    var dragged by remember(visible) { mutableStateOf(visible) }
    val favorites = input.favorites.uuids
    val reorderState = rememberReorderableLazyListState(listState) { from, to ->
        val ids = dragged.map { it.uuid }
        // Il confine fra preferiti e altre voci non si attraversa: oltre il confine la riga si ferma al bordo del suo gruppo
        val target = GroupMove.clampToGroup(visible = ids, favorites = favorites, uuid = ids[from.index], targetIndex = to.index)
        if (target != from.index) dragged = dragged.toMutableList().apply { add(target, removeAt(from.index)) }
    }
    val rows = EntryRows(
        state = state, favorites = input.favorites, actions = actions, canReorder = canReorder,
        visibleUuids = visible.map { it.uuid }, dragged = { dragged },
    )
    LazyColumn(
        state = listState,
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        items(dragged, key = { entry -> entry.uuid }) { entry ->
            ReorderableItem(reorderState, key = entry.uuid) {
                EntryRow(entry = entry, rows = rows)
            }
        }
    }
}

@Composable
private fun ReorderableCollectionItemScope.EntryRow(entry: Entry, rows: EntryRows) {
    val state = rows.state
    val visibleUuids = rows.visibleUuids
    val favorites = rows.favorites.uuids
    EntryCard(
        modifier = Modifier.longPressDraggableHandle(
            enabled = rows.canReorder,
            onDragStopped = {
                // Indice nel gruppo della voce, lo stesso gruppo che riceve onDragTo
                val draggedGroup = GroupMove.groupOf(rows.dragged().map { it.uuid }, favorites, entry.uuid)
                rows.actions.onDragTo(GroupMove.groupOf(visibleUuids, favorites, entry.uuid), entry.uuid, draggedGroup.indexOf(entry.uuid))
            },
        ),
        entry = entry,
        info = entryCardInfo(entry = entry, state = state, favorites = rows.favorites).copy(
            canMoveUp = rows.canReorder && GroupMove.canMove(visibleUuids, favorites, entry.uuid, up = true),
            canMoveDown = rows.canReorder && GroupMove.canMove(visibleUuids, favorites, entry.uuid, up = false),
        ),
        actions = entryCardActions(entry = entry, actions = rows.actions, groupUuids = GroupMove.groupOf(visibleUuids, favorites, entry.uuid)),
    )
}

/** Come la card si presenta fuori dal riordino; gli spostamenti li aggiunge la lista riordinabile. */
internal fun entryCardInfo(entry: Entry, state: LibraryUiState, favorites: FavoritesState) = EntryCardInfo(
    // Dentro una sezione filtrata il nome della sezione ripeterebbe il filtro
    sectionName = if (state.selection.sectionUuid == null) LibraryFilter.sectionName(state.library, entry.sectionUuid) else "",
    pending = entry.uuid in state.pending,
    pinned = entry.uuid == state.pinnedUuid,
    copied = entry.uuid == state.copiedUuid,
    favorite = entry.uuid in favorites.uuids,
    showFavorite = favorites.loaded && !state.showingDemo,
)

internal fun entryCardActions(entry: Entry, actions: LibraryActions, groupUuids: List<String>) = EntryCardActions(
    onCopy = { actions.onCopy(entry) },
    onTag = { tag -> actions.onQuery(LibraryFilter.TAG_PREFIX + tag) },
    onEdit = { actions.onEdit(entry) },
    onDelete = { actions.onDelete(entry) },
    onMoveUp = { actions.onMove(groupUuids, entry.uuid, true) },
    onMoveDown = { actions.onMove(groupUuids, entry.uuid, false) },
    onToggleFavorite = { actions.onToggleFavorite(entry.uuid) },
)
