package com.github.commandquiver.android.ui

import com.github.commandquiver.android.core.LibrarySelection
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.github.commandquiver.android.R

/** Lista vuota: benvenuto al primo avvio, ricerca senza risultati, sezione o libreria vuota. */
@Composable
fun NoEntries(state: LibraryUiState, actions: LibraryActions) {
    val query = state.query.trim()
    val inSection = state.selection is LibrarySelection.Section
    when {
        query.isNotEmpty() -> NoSearchResults(query = query, inSection = inSection, actions = actions)
        state.selection == LibrarySelection.Favorites -> EmptyState(
            title = stringResource(R.string.empty_favorites_title),
            body = stringResource(R.string.empty_favorites_body),
            action = EmptyAction(stringResource(R.string.action_show_all)) { actions.onSection(LibrarySelection.All) },
        )
        inSection -> EmptyState(
            title = stringResource(R.string.empty_section_title),
            body = stringResource(R.string.empty_synced_body),
            action = EmptyAction(stringResource(R.string.action_new_entry), actions.onNewEntry),
        )
        !state.configured -> Welcome(onConfigure = actions.onSettings, onDemo = actions.onDemo)
        else -> EmptyState(
            title = stringResource(R.string.empty_synced_title),
            body = stringResource(R.string.empty_synced_body),
            action = EmptyAction(stringResource(R.string.action_new_entry), actions.onNewEntry),
        )
    }
}

/** Ricerca senza risultati: in una sezione si propone di cercare ovunque, altrove di creare la voce cercata. */
@Composable
private fun NoSearchResults(query: String, inSection: Boolean, actions: LibraryActions) = EmptyState(
    title = stringResource(R.string.empty_search_title, query),
    body = stringResource(if (inSection) R.string.empty_search_body_section else R.string.empty_search_body),
    action = if (inSection) {
        EmptyAction(stringResource(R.string.action_search_all)) { actions.onSection(LibrarySelection.All) }
    } else {
        EmptyAction(stringResource(R.string.action_create_from_query, query)) { actions.onNewEntryWith(query) }
    },
    secondary = EmptyAction(stringResource(R.string.action_clear_search)) { actions.onQuery("") },
)

/** Primo avvio: cosa fa l'app in tre passi. Sparisce da sola appena la libreria ha una voce. */
@Composable
private fun Welcome(onConfigure: () -> Unit, onDemo: () -> Unit) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 28.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text(stringResource(R.string.welcome_title), style = MaterialTheme.typography.headlineSmall)
        WelcomeStep(1, stringResource(R.string.welcome_step1_title), stringResource(R.string.welcome_step1_body))
        WelcomeStep(2, stringResource(R.string.welcome_step2_title), stringResource(R.string.welcome_step2_body))
        WelcomeStep(3, stringResource(R.string.welcome_step3_title), stringResource(R.string.welcome_step3_body))
        Button(onClick = onConfigure, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.action_configure)) }
        TextButton(onClick = onDemo, modifier = Modifier.align(Alignment.CenterHorizontally)) {
            Text(stringResource(R.string.action_try_demo))
        }
        Text(
            stringResource(R.string.welcome_offline_add),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun WelcomeStep(number: Int, title: String, body: String) {
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Surface(shape = CircleShape, color = MaterialTheme.colorScheme.primaryContainer, modifier = Modifier.size(28.dp)) {
            Box(contentAlignment = Alignment.Center) {
                Text("$number", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
            }
        }
        Text(
            buildAnnotatedString {
                withStyle(SpanStyle(fontWeight = FontWeight.SemiBold)) { append(title) }
                append(" ")
                append(body)
            },
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
