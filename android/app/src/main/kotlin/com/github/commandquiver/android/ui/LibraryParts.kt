package com.github.commandquiver.android.ui

import com.github.commandquiver.android.core.LibrarySelection
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.github.commandquiver.android.R
import com.github.commandquiver.android.core.Age
import com.github.commandquiver.android.core.LibraryOverview
import com.github.commandquiver.android.core.Timestamps
import java.time.Instant
import kotlinx.coroutines.delay

private const val AGE_REFRESH_MS = 60_000L
private const val EMPTY_SECTION_ALPHA = 0.55f

/** Testata compatta: la ricerca occupa il posto del titolo, con lente, cancella e impostazioni. */
@Composable
fun SearchHeader(query: String, onQuery: (String) -> Unit, onSettings: () -> Unit, onSections: () -> Unit = {}) {
    TextField(
        value = query,
        onValueChange = onQuery,
        placeholder = { Text(stringResource(R.string.search_hint)) },
        leadingIcon = { Icon(painterResource(R.drawable.ic_search), contentDescription = null) },
        trailingIcon = {
            Row {
                if (query.isNotEmpty()) {
                    IconButton(onClick = { onQuery("") }) {
                        Icon(painterResource(R.drawable.ic_close), contentDescription = stringResource(R.string.action_clear_search))
                    }
                }
                IconButton(onClick = onSections) {
                    Icon(painterResource(R.drawable.ic_folder), contentDescription = stringResource(R.string.sections_manage))
                }
                IconButton(onClick = onSettings) {
                    Icon(painterResource(R.drawable.ic_settings), contentDescription = stringResource(R.string.action_settings))
                }
            }
        },
        singleLine = true,
        shape = RoundedCornerShape(28.dp),
        colors = TextFieldDefaults.colors(
            focusedIndicatorColor = Color.Transparent,
            unfocusedIndicatorColor = Color.Transparent,
            focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        ),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
    )
}

/** Quando è stata aggiornata la libreria e cosa resta da inviare, con l'azione per aggiornarla. */
@Composable
fun SyncStatusRow(state: LibraryUiState, onSync: () -> Unit) {
    val age by produceState<Age?>(initialValue = null, state.lastSyncAt) {
        while (true) {
            value = state.lastSyncAt?.let { LibraryOverview.ageOf(Timestamps.parse(it), Instant.now()) }
            delay(AGE_REFRESH_MS)
        }
    }
    val parts = listOfNotNull(
        age?.let { stringResource(R.string.status_synced, ageText(it)) } ?: stringResource(R.string.status_never),
        state.pending.size.takeIf { it > 0 }?.let { pluralStringResource(R.plurals.status_pending, it, it) },
    )
    Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(
            parts.joinToString(" · "),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f),
        )
        TextButton(onClick = onSync, enabled = !state.syncing) { Text(stringResource(R.string.action_update)) }
    }
}

@Composable
fun ageText(age: Age): String = when (age) {
    Age.JustNow -> stringResource(R.string.age_just_now)
    is Age.Minutes -> pluralStringResource(R.plurals.age_minutes, age.count, age.count)
    is Age.Hours -> pluralStringResource(R.plurals.age_hours, age.count, age.count)
    is Age.Days -> pluralStringResource(R.plurals.age_days, age.count, age.count)
}

/** Filtri per sezione col numero di voci; le sezioni vuote in fondo e attenuate. */
@Composable
fun SectionChips(
    state: LibraryUiState,
    onSection: (LibrarySelection) -> Unit,
    modifier: Modifier = Modifier,
    favoriteCount: Int? = null,
) {
    // Senza sezioni la riga serve comunque per i Preferiti; senza nemmeno quelli non avrebbe niente da filtrare
    if (state.library.sections.isEmpty() && favoriteCount == null) return
    val counts = LibraryOverview.sectionCounts(state.library)
    Row(
        modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (favoriteCount != null) FavoritesChip(selected = state.selection == LibrarySelection.Favorites, count = favoriteCount, onSection = onSection)
        FilterChip(
            selected = state.selection == LibrarySelection.All,
            onClick = { onSection(LibrarySelection.All) },
            label = { Text(stringResource(R.string.section_all) + "  " + state.library.entries.size) },
        )
        LibraryOverview.orderedSections(state.library).forEach { section ->
            val count = counts[section.uuid] ?: 0
            FilterChip(
                selected = state.selection == LibrarySelection.Section(section.uuid),
                onClick = { onSection(LibrarySelection.Section(section.uuid)) },
                label = { Text(section.name + "  " + count) },
                modifier = if (count == 0) Modifier.alpha(EMPTY_SECTION_ALPHA) else Modifier,
            )
        }
    }
}

/** Vista locale dei preferiti, prima di «Tutte»; attenuata finché non c'è una stella. */
@Composable
private fun FavoritesChip(selected: Boolean, count: Int, onSection: (LibrarySelection) -> Unit) {
    FilterChip(
        selected = selected,
        onClick = { onSection(LibrarySelection.Favorites) },
        label = { Text(stringResource(R.string.section_favorites) + "  " + count) },
        leadingIcon = { Icon(painterResource(R.drawable.ic_star), contentDescription = null) },
        modifier = if (count == 0) Modifier.alpha(EMPTY_SECTION_ALPHA) else Modifier,
    )
}

/** Riga d'aiuto sopra la lista; la schermata la mostra solo finché l'utente non ha mai copiato. */
@Composable
fun CopyHint() {
    Text(
        stringResource(R.string.copy_hint),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
    )
}

/** Avviso fisso mentre si vedono le voci di esempio, con il collegamento a portata di dito. */
@Composable
fun DemoBanner(onConfigure: () -> Unit) {
    Surface(
        color = MaterialTheme.colorScheme.primaryContainer,
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
    ) {
        Row(Modifier.padding(start = 14.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.demo_banner), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
            TextButton(onClick = onConfigure) { Text(stringResource(R.string.action_configure)) }
        }
    }
}
