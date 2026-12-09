package com.github.commandquiver.android.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import com.github.commandquiver.android.R
import com.github.commandquiver.android.core.Entry
import com.github.commandquiver.android.core.EntryType
import com.github.commandquiver.android.core.Library
import com.github.commandquiver.android.core.Presentation
import com.github.commandquiver.android.core.EntryDraft

private const val CONTENT_MIN_LINES = 5

// Nei comandi la tastiera non deve correggere né mettere la maiuscola: «docker ps -a» resta com'è
private val SHELL_KEYBOARD = KeyboardOptions(capitalization = KeyboardCapitalization.None, autoCorrectEnabled = false)

/**
 * Dove si apre l'editor: sezione filtrata nella lista e testo già scritto (dalla ricerca senza risultati);
 * con [entry] l'editor modifica quella voce e parte dai suoi valori.
 */
data class EditorStart(val sectionUuid: String?, val content: String = "", val entry: Entry? = null)

/** Creazione o modifica di una voce; chiede conferma prima di buttare il testo scritto. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EntryEditorScreen(
    library: Library,
    start: EditorStart,
    onSave: (draft: EntryDraft, onFailed: () -> Unit) -> Unit,
    onBack: () -> Unit,
) {
    val defaultSection = library.sections.firstOrNull { it.isDefault }?.uuid.orEmpty()
    val editing = start.entry
    val initialContent = editing?.content ?: start.content
    var name by rememberSaveable { mutableStateOf(editing?.name.orEmpty()) }
    // Valore con selezione: il testo arrivato dalla ricerca parte col cursore in fondo, pronto da completare
    var contentValue by rememberSaveable(stateSaver = TextFieldValue.Saver) {
        mutableStateOf(TextFieldValue(initialContent, selection = TextRange(initialContent.length)))
    }
    val content = contentValue.text
    var type by rememberSaveable { mutableStateOf(editing?.type ?: EntryType.PROMPT) }
    var tags by rememberSaveable { mutableStateOf(editing?.tags.orEmpty()) }
    var section by rememberSaveable { mutableStateOf(editing?.sectionUuid ?: start.sectionUuid ?: defaultSection) }
    var submitted by rememberSaveable { mutableStateOf(false) }
    var confirmDiscard by rememberSaveable { mutableStateOf(false) }
    // Dopo un invio valido il bottone si spegne: un doppio tap creerebbe due voci con uuid diversi
    var sent by rememberSaveable { mutableStateOf(false) }
    // Il testo arrivato dalla ricerca non conta come scritto: uscire subito non chiede conferma
    val changed = if (editing == null) {
        name.isNotBlank() || tags.isNotBlank() || content.trim() != initialContent.trim()
    } else {
        name != editing.name || tags != editing.tags || type != editing.type || section != editing.sectionUuid ||
            content != editing.content
    }
    val dirty = changed && !sent
    val leave = { if (dirty) confirmDiscard = true else onBack() }
    BackHandler(onBack = leave)
    val save = {
        submitted = true
        if (content.isNotBlank() && !sent) {
            sent = true
            onSave(EntryDraft(name = name, content = content, type = type, tags = tags, sectionUuid = section)) { sent = false }
        }
    }
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(if (editing == null) R.string.editor_title else R.string.editor_edit_title)) },
                navigationIcon = {
                    IconButton(onClick = leave) {
                        Icon(painterResource(R.drawable.ic_back), contentDescription = stringResource(R.string.action_back))
                    }
                },
                // Sempre raggiungibile: il pulsante in fondo resta sotto la tastiera aperta
                actions = { TextButton(onClick = save, enabled = !sent) { Text(stringResource(R.string.action_save)) } },
            )
        },
    ) { padding ->
        Column(
            Modifier.padding(padding).imePadding().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            TypeSelector(type = type, onType = { type = it })
            ContentField(value = contentValue, type = type, missing = submitted && content.isBlank(), onValue = { contentValue = it })
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text(stringResource(R.string.editor_name)) },
                // Il nome che verrà usato, scritto sotto il campo: il placeholder si vedrebbe solo col campo attivo
                supportingText = {
                    val auto = Presentation.nameFromContent(content)
                    Text(if (auto.isEmpty() || name.isNotBlank()) stringResource(R.string.editor_name_help) else stringResource(R.string.editor_name_auto, auto))
                },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            SectionPicker(library = library, selected = section, onSelect = { section = it })
            TagsField(tags = tags, library = library, onTags = { tags = it })
            Button(onClick = save, enabled = !sent, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.action_save)) }
        }
    }
    if (confirmDiscard) DiscardDialog(editing = editing != null, onKeep = { confirmDiscard = false }, onDiscard = onBack)
}

@Composable
private fun ContentField(value: TextFieldValue, type: EntryType, missing: Boolean, onValue: (TextFieldValue) -> Unit) {
    val focus = remember { FocusRequester() }
    // L'unico campo obbligatorio parte già attivo, con la tastiera aperta
    LaunchedEffect(Unit) { focus.requestFocus() }
    val shell = type == EntryType.SHELL
    OutlinedTextField(
        value = value,
        onValueChange = onValue,
        label = { Text(stringResource(R.string.editor_content)) },
        placeholder = { Text(stringResource(if (shell) R.string.editor_placeholder_shell else R.string.editor_placeholder_prompt)) },
        isError = missing,
        supportingText = if (missing) {
            { Text(stringResource(R.string.editor_content_required)) }
        } else {
            null
        },
        minLines = CONTENT_MIN_LINES,
        textStyle = if (shell) TextStyle(fontFamily = FontFamily.Monospace) else TextStyle.Default,
        keyboardOptions = if (shell) SHELL_KEYBOARD else KeyboardOptions.Default,
        modifier = Modifier.fillMaxWidth().focusRequester(focus),
    )
}

@Composable
private fun DiscardDialog(editing: Boolean, onKeep: () -> Unit, onDiscard: () -> Unit) {
    AlertDialog(
        onDismissRequest = onKeep,
        title = { Text(stringResource(if (editing) R.string.editor_discard_edit_title else R.string.editor_discard_title)) },
        text = { Text(stringResource(if (editing) R.string.editor_discard_edit_body else R.string.editor_discard_body)) },
        confirmButton = { TextButton(onClick = onDiscard) { Text(stringResource(R.string.editor_discard_confirm)) } },
        dismissButton = { TextButton(onClick = onKeep) { Text(stringResource(R.string.editor_discard_keep)) } },
    )
}
