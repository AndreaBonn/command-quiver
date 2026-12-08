package com.github.commandquiver.android.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.github.commandquiver.android.R
import com.github.commandquiver.android.core.EntryType
import com.github.commandquiver.android.core.Library
import com.github.commandquiver.android.core.LibraryFilter
import com.github.commandquiver.android.core.LibraryOverview
import com.github.commandquiver.android.core.Presentation

/** Scelta fra prompt e comando, con la frase del desktop che dice a cosa serve ciascuno. */
@Composable
fun TypeSelector(type: EntryType, onType: (EntryType) -> Unit) {
    val options = listOf(EntryType.PROMPT to R.string.editor_type_prompt, EntryType.SHELL to R.string.editor_type_shell)
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            options.forEachIndexed { index, (value, label) ->
                SegmentedButton(
                    selected = type == value,
                    onClick = { onType(value) },
                    shape = SegmentedButtonDefaults.itemShape(index = index, count = options.size),
                ) { Text(stringResource(label)) }
            }
        }
        Text(
            stringResource(if (type == EntryType.SHELL) R.string.editor_type_shell_desc else R.string.editor_type_prompt_desc),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 4.dp),
        )
    }
}

/** Sezione col suo nome; senza sezioni (libreria non ancora collegata) non c'è niente da scegliere. */
@Composable
fun SectionPicker(library: Library, selected: String, onSelect: (String) -> Unit) {
    if (library.sections.isEmpty()) return
    var open by rememberSaveable { mutableStateOf(false) }
    val current = library.sections.firstOrNull { it.uuid == selected } ?: library.sections.firstOrNull { it.isDefault }
    Box {
        OutlinedButton(onClick = { open = true }, modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.editor_section) + ": " + current?.name.orEmpty())
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            library.sections.sortedBy { it.position }.forEach { section ->
                DropdownMenuItem(text = { Text(section.name) }, onClick = { onSelect(section.uuid); open = false })
            }
        }
    }
}

/** Campo tag con i tag già usati nella libreria da toccare, così si scrivono come sul PC. */
@Composable
fun TagsField(tags: String, library: Library, onTags: (String) -> Unit) {
    val chosen = Presentation.splitTags(tags).map { it.lowercase() }.toSet()
    val suggestions = LibraryOverview.knownTags(library).filter { it.lowercase() !in chosen }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        OutlinedTextField(
            value = tags,
            onValueChange = onTags,
            label = { Text(stringResource(R.string.editor_tags)) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        if (suggestions.isEmpty()) return@Column
        Text(stringResource(R.string.editor_tags_used), style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(horizontal = 4.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            suggestions.forEach { tag ->
                Surface(
                    onClick = { onTags(Presentation.joinTags(Presentation.splitTags(tags) + tag)) },
                    shape = RoundedCornerShape(8.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                ) {
                    Text(
                        LibraryFilter.TAG_PREFIX + tag,
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    )
                }
            }
        }
    }
}
