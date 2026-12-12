package com.github.commandquiver.android.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.github.commandquiver.android.R
import com.github.commandquiver.android.core.Entry

/**
 * Ricerca dai Preferiti: prima i preferiti che combaciano, poi le altre voci, ciascun gruppo sotto la sua
 * intestazione; un gruppo senza risultati non la mostra. In ricerca il riordino è spento, quindi niente trascinamento.
 */
@Composable
internal fun FavoritesSearchList(input: EntryRowsInput, rows: List<Entry>, listState: LazyListState) {
    val (starred, others) = rows.partition { it.uuid in input.favorites.uuids }
    val favoritesHeader = stringResource(R.string.header_favorites)
    val othersHeader = stringResource(R.string.header_others)
    // La lista tiene la posizione per chiave: passando dai Preferiti alla ricerca la prima voce resterebbe in
    // cima e l'intestazione «Preferiti» sopra, fuori schermo. Ogni ricerca riparte dall'inizio
    LaunchedEffect(input.state.query) { listState.scrollToItem(0) }
    LazyColumn(
        state = listState,
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        group(header = favoritesHeader, entries = starred, input = input)
        group(header = othersHeader, entries = others, input = input)
    }
}

private fun LazyListScope.group(header: String, entries: List<Entry>, input: EntryRowsInput) {
    if (entries.isEmpty()) return
    item(key = "header:$header") {
        Text(
            header,
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 8.dp, bottom = 2.dp).semantics { heading() },
        )
    }
    items(entries, key = { it.uuid }) { entry ->
        EntryCard(
            entry = entry,
            info = entryCardInfo(entry = entry, state = input.state, favorites = input.favorites),
            actions = entryCardActions(entry = entry, actions = input.actions, groupUuids = emptyList()),
        )
    }
}
