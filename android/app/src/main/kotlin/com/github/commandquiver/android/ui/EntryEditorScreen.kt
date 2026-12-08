package com.github.commandquiver.android.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.github.commandquiver.android.R
import com.github.commandquiver.android.core.EntryType
import com.github.commandquiver.android.core.Library
import com.github.commandquiver.android.sync.EntryDraft

private const val CONTENT_MIN_LINES = 5

/** Creazione di una voce; [initialSection] è la sezione filtrata nella lista, se c'è. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EntryEditorScreen(
    library: Library,
    initialSection: String?,
    onSave: (draft: EntryDraft, onFailed: () -> Unit) -> Unit,
    onBack: () -> Unit,
) {
    var name by rememberSaveable { mutableStateOf("") }
    var content by rememberSaveable { mutableStateOf("") }
    var type by rememberSaveable { mutableStateOf(EntryType.PROMPT) }
    var tags by rememberSaveable { mutableStateOf("") }
    var section by rememberSaveable { mutableStateOf(initialSection.orEmpty()) }
    var submitted by rememberSaveable { mutableStateOf(false) }
    // Dopo un invio valido il bottone si spegne: un doppio tap creerebbe due voci con uuid diversi
    var sent by rememberSaveable { mutableStateOf(false) }
    val contentMissing = submitted && content.isBlank()
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.editor_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(painterResource(R.drawable.ic_back), contentDescription = stringResource(R.string.action_back))
                    }
                },
            )
        },
    ) { padding ->
        Column(
            Modifier.padding(padding).imePadding().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            TypeSelector(type = type, onType = { type = it })
            OutlinedTextField(
                value = content,
                onValueChange = { content = it },
                label = { Text(stringResource(R.string.editor_content)) },
                isError = contentMissing,
                supportingText = if (contentMissing) {
                    { Text(stringResource(R.string.editor_content_required)) }
                } else {
                    null
                },
                minLines = CONTENT_MIN_LINES,
                textStyle = if (type == EntryType.SHELL) TextStyle(fontFamily = FontFamily.Monospace) else TextStyle.Default,
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text(stringResource(R.string.editor_name)) },
                supportingText = { Text(stringResource(R.string.editor_name_help)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            SectionPicker(library = library, selected = section, onSelect = { section = it })
            OutlinedTextField(
                value = tags,
                onValueChange = { tags = it },
                label = { Text(stringResource(R.string.editor_tags)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            Button(
                onClick = {
                    submitted = true
                    if (content.isNotBlank() && !sent) {
                        sent = true
                        onSave(EntryDraft(name = name, content = content, type = type, tags = tags, sectionUuid = section)) {
                            sent = false
                        }
                    }
                },
                enabled = !sent,
                modifier = Modifier.fillMaxWidth(),
            ) { Text(stringResource(R.string.action_save)) }
        }
    }
}

@Composable
private fun TypeSelector(type: EntryType, onType: (EntryType) -> Unit) {
    val options = listOf(EntryType.PROMPT to R.string.type_prompt, EntryType.SHELL to R.string.type_shell)
    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
        options.forEachIndexed { index, (value, label) ->
            SegmentedButton(
                selected = type == value,
                onClick = { onType(value) },
                shape = SegmentedButtonDefaults.itemShape(index = index, count = options.size),
            ) { Text(stringResource(label)) }
        }
    }
}

@Composable
private fun SectionPicker(library: Library, selected: String, onSelect: (String) -> Unit) {
    var open by rememberSaveable { mutableStateOf(false) }
    val defaultLabel = stringResource(R.string.editor_section_default)
    val current = library.sections.firstOrNull { it.uuid == selected }?.name ?: defaultLabel
    Box {
        OutlinedButton(onClick = { open = true }, modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.editor_section) + ": " + current)
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            DropdownMenuItem(text = { Text(defaultLabel) }, onClick = { onSelect(""); open = false })
            library.sections.forEach { section ->
                DropdownMenuItem(text = { Text(section.name) }, onClick = { onSelect(section.uuid); open = false })
            }
        }
    }
}
