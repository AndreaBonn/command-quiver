package com.github.commandquiver.android.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.github.commandquiver.android.R
import com.github.commandquiver.android.core.Library
import com.github.commandquiver.android.core.LibraryOverview
import com.github.commandquiver.android.core.Section

/** Scritture sulle sezioni, raccolte per non superare quattro parametri; ognuna riferisce l'esito a [SectionResult]. */
data class SectionsActions(
    val onCreate: (name: String, done: SectionResult) -> Unit,
    val onRename: (uuid: String, name: String, done: SectionResult) -> Unit,
    val onDelete: (uuid: String, done: SectionResult) -> Unit,
    val onBack: () -> Unit,
)

/** Elenco delle sezioni con aggiungi, rinomina ed elimina (la predefinita non si elimina). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SectionsScreen(library: Library, actions: SectionsActions) {
    // Lo stato dei dialog sopravvive alla rotazione: si salvano solo gli uuid, i dati vengono dalla libreria
    var adding by rememberSaveable { mutableStateOf(false) }
    var renamingUuid by rememberSaveable { mutableStateOf<String?>(null) }
    var deletingUuid by rememberSaveable { mutableStateOf<String?>(null) }
    val snackbar = remember { SnackbarHostState() }
    var failure by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(failure) {
        failure?.let {
            snackbar.showSnackbar(it)
            failure = null
        }
    }
    val counts = remember(library) { LibraryOverview.sectionCounts(library) }
    val sections = remember(library) { library.sections.sortedBy { it.position } }
    val defaultName = sections.firstOrNull { it.isDefault }?.name.orEmpty()
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.sections_title)) },
                navigationIcon = {
                    IconButton(onClick = actions.onBack) {
                        Icon(painterResource(R.drawable.ic_back), contentDescription = stringResource(R.string.action_back))
                    }
                },
            )
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { adding = true },
                modifier = Modifier.testTag("section_add"),
                icon = { Icon(painterResource(R.drawable.ic_add), contentDescription = null) },
                text = { Text(stringResource(R.string.section_add)) },
            )
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        LazyColumn(
            contentPadding = PaddingValues(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 96.dp),
            modifier = Modifier.padding(padding),
        ) {
            items(sections, key = { it.uuid }) { section ->
                SectionRow(
                    section = section,
                    count = counts[section.uuid] ?: 0,
                    onRename = { renamingUuid = section.uuid },
                    onDelete = { deletingUuid = section.uuid },
                )
            }
        }
    }
    if (adding) {
        SectionNameDialog(
            title = stringResource(R.string.section_add),
            initial = "",
            onSubmit = { name, done -> actions.onCreate(name, done) },
            onDismiss = { adding = false },
        )
    }
    sections.firstOrNull { it.uuid == renamingUuid }?.let { section ->
        SectionNameDialog(
            title = stringResource(R.string.section_rename_title),
            initial = section.name,
            onSubmit = { name, done -> actions.onRename(section.uuid, name, done) },
            onDismiss = { renamingUuid = null },
        )
    }
    sections.firstOrNull { it.uuid == deletingUuid }?.let { section ->
        SectionDeleteDialog(
            name = section.name,
            entryCount = counts[section.uuid] ?: 0,
            defaultName = defaultName,
            onConfirm = {
                deletingUuid = null
                actions.onDelete(section.uuid) { error -> failure = error }
            },
            onDismiss = { deletingUuid = null },
        )
    }
}

@Composable
private fun SectionRow(section: Section, count: Int, onRename: () -> Unit, onDelete: () -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 56.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(section.name, style = MaterialTheme.typography.bodyLarge)
            val detail = pluralStringResource(R.plurals.section_entry_count, count, count) +
                if (section.isDefault) " · " + stringResource(R.string.section_default_label) else ""
            Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        IconButton(onClick = onRename) {
            Icon(painterResource(R.drawable.ic_edit), contentDescription = stringResource(R.string.section_rename_action, section.name))
        }
        if (!section.isDefault) {
            IconButton(onClick = onDelete) {
                Icon(painterResource(R.drawable.ic_delete), contentDescription = stringResource(R.string.section_delete_action, section.name))
            }
        }
    }
}
