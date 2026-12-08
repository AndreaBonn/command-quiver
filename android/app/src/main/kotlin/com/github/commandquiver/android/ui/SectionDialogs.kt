package com.github.commandquiver.android.ui

import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import com.github.commandquiver.android.R

/** Esito di una scrittura sulle sezioni: null se riuscita, altrimenti il messaggio per l'utente. */
typealias SectionResult = (error: String?) -> Unit

/**
 * Nome di una sezione in un dialog. Il dialog resta aperto finché il salvataggio non riesce: un rifiuto
 * (vuoto, duplicato) compare sotto il campo e il testo digitato non si perde.
 */
@Composable
internal fun SectionNameDialog(title: String, initial: String, onSubmit: (String, SectionResult) -> Unit, onDismiss: () -> Unit) {
    // Selezionato per intero: rinominare sostituisce il nome, scrivere non lo incolla in testa al vecchio
    var field by rememberSaveable(stateSaver = TextFieldValue.Saver) { mutableStateOf(TextFieldValue(initial, TextRange(0, initial.length))) }
    var error by remember { mutableStateOf<String?>(null) }
    var saving by remember { mutableStateOf(false) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    val submit = {
        // Un secondo tocco mentre la scrittura è in corso non deve crearne una seconda
        if (!saving) {
            saving = true
            onSubmit(field.text) { result ->
                saving = false
                if (result == null) onDismiss() else error = result
            }
        }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value = field,
                onValueChange = {
                    field = it
                    error = null
                },
                label = { Text(stringResource(R.string.section_name_label)) },
                isError = error != null,
                supportingText = error?.let { message -> { Text(message) } },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { submit() }),
                modifier = Modifier.focusRequester(focus).testTag("section_name_field"),
            )
        },
        confirmButton = { TextButton(onClick = { submit() }, enabled = !saving) { Text(stringResource(R.string.action_save)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } },
    )
}

/** Conferma dell'eliminazione: dice dove vanno le voci della sezione. */
@Composable
internal fun SectionDeleteDialog(name: String, entryCount: Int, defaultName: String, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.section_delete_title, name)) },
        text = {
            Text(
                if (entryCount == 0) {
                    stringResource(R.string.section_delete_empty)
                } else {
                    pluralStringResource(R.plurals.section_delete_moves, entryCount, entryCount, defaultName)
                },
            )
        },
        confirmButton = { TextButton(onClick = onConfirm) { Text(stringResource(R.string.action_delete)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } },
    )
}
