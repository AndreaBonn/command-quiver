package com.github.commandquiver.android.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.github.commandquiver.android.R
import com.github.commandquiver.android.core.Entry
import com.github.commandquiver.android.core.LibraryFilter
import kotlinx.coroutines.delay

private const val SLOW_SYNC_MS = 15_000L

/** Azioni della schermata principale, raccolte per non superare quattro parametri. */
data class LibraryActions(
    val onQuery: (String) -> Unit,
    val onSection: (String?) -> Unit,
    val onSync: () -> Unit,
    val onCopy: (Entry) -> Unit,
    val onNewEntry: () -> Unit,
    val onSettings: () -> Unit,
    val onMessageShown: () -> Unit,
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LibraryScreen(state: LibraryUiState, actions: LibraryActions) {
    val snackbar = remember { SnackbarHostState() }
    LaunchedEffect(state.message) {
        state.message?.let {
            // Prima mostrare, poi consumare: azzerare il messaggio cambia la chiave e annullerebbe lo snackbar
            snackbar.showSnackbar(it)
            actions.onMessageShown()
        }
    }
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.app_name)) },
                actions = {
                    IconButton(onClick = actions.onSync, enabled = state.configured && !state.syncing) {
                        Icon(painterResource(R.drawable.ic_sync), contentDescription = stringResource(R.string.action_sync))
                    }
                    IconButton(onClick = actions.onSettings) {
                        Icon(painterResource(R.drawable.ic_settings), contentDescription = stringResource(R.string.action_settings))
                    }
                },
            )
        },
        floatingActionButton = {
            FloatingActionButton(onClick = actions.onNewEntry) {
                Icon(painterResource(R.drawable.ic_add), contentDescription = stringResource(R.string.action_new_entry))
            }
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        Column(Modifier.padding(padding).fillMaxSize()) {
            SyncProgress(syncing = state.syncing)
            OutlinedTextField(
                value = state.query,
                onValueChange = actions.onQuery,
                label = { Text(stringResource(R.string.search_hint)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
            )
            SectionChips(state = state, onSection = actions.onSection)
            PullToRefreshBox(
                isRefreshing = state.syncing,
                onRefresh = actions.onSync,
                modifier = Modifier.fillMaxSize(),
            ) {
                LibraryContent(state = state, actions = actions)
            }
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
private fun SectionChips(state: LibraryUiState, onSection: (String?) -> Unit) {
    if (state.library.sections.isEmpty()) return
    Row(
        Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        FilterChip(
            selected = state.sectionUuid == null,
            onClick = { onSection(null) },
            label = { Text(stringResource(R.string.section_all)) },
        )
        state.library.sections.forEach { section ->
            FilterChip(
                selected = state.sectionUuid == section.uuid,
                onClick = { onSection(section.uuid) },
                label = { Text(section.name) },
            )
        }
    }
}

@Composable
private fun LibraryContent(state: LibraryUiState, actions: LibraryActions) {
    val visible = remember(state.library, state.query, state.sectionUuid) {
        LibraryFilter.apply(library = state.library, query = state.query, sectionUuid = state.sectionUuid)
    }
    when {
        !state.loaded -> LinearProgressIndicator(Modifier.fillMaxWidth().padding(16.dp))
        state.loadError != null -> EmptyState(
            title = stringResource(R.string.error_title),
            body = state.loadError,
            action = stringResource(R.string.action_retry) to actions.onSync,
        )
        visible.isEmpty() -> NoEntries(state = state, actions = actions)
        else -> LazyColumn(
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 96.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            items(visible, key = { it.uuid }) { entry ->
                EntryCard(
                    entry = entry,
                    sectionName = LibraryFilter.sectionName(state.library, entry.sectionUuid),
                    pending = entry.uuid in state.pending,
                    onCopy = { actions.onCopy(entry) },
                )
            }
        }
    }
}

@Composable
private fun NoEntries(state: LibraryUiState, actions: LibraryActions) {
    when {
        state.query.isNotBlank() -> EmptyState(
            title = stringResource(R.string.empty_search_title, state.query.trim()),
            body = stringResource(R.string.empty_search_body),
            action = if (state.sectionUuid != null) stringResource(R.string.section_all) to { actions.onSection(null) } else null,
        )
        state.sectionUuid != null -> EmptyState(
            title = stringResource(R.string.empty_section_title),
            body = stringResource(R.string.empty_synced_body),
            action = stringResource(R.string.action_new_entry) to actions.onNewEntry,
        )
        !state.configured -> EmptyState(
            title = stringResource(R.string.empty_first_title),
            body = stringResource(R.string.empty_first_body),
            action = stringResource(R.string.action_configure) to actions.onSettings,
        )
        else -> EmptyState(
            title = stringResource(R.string.empty_synced_title),
            body = stringResource(R.string.empty_synced_body),
            action = stringResource(R.string.action_new_entry) to actions.onNewEntry,
        )
    }
}
