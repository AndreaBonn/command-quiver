package com.github.commandquiver.android.ui

import android.content.ClipboardManager
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.github.commandquiver.android.R
import com.github.commandquiver.android.settings.LANGUAGE_IT

/** Pagina di GitHub per creare il token, la stessa che apre il desktop (`sync_dialog.py`). */
private const val TOKEN_HELP_URL = "https://github.com/settings/personal-access-tokens/new"

/** Azioni del modulo di collegamento. */
data class SettingsActions(
    val onSave: (repo: String, path: String, token: String) -> Unit,
    val onEdited: () -> Unit,
    val onBack: () -> Unit,
)

/** Collegamento al repo di sync: stessi valori dell'app desktop, verificati su GitHub prima di salvarli. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    state: SettingsUiState,
    library: LibraryUiState,
    actions: SettingsActions,
    language: String = LANGUAGE_IT,
    onLanguage: (String) -> Unit = {},
) {
    var repo by rememberSaveable(state.repo) { mutableStateOf(state.repo) }
    var path by rememberSaveable(state.path) { mutableStateOf(state.path) }
    // remember e non rememberSaveable: il token non deve finire nel Bundle di stato dell'activity
    var token by remember { mutableStateOf("") }
    // L'errore descrive i valori di prima: appena l'utente corregge un campo non è più vero
    val edited = { if (state.error != null) actions.onEdited() }
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.settings_title)) },
                navigationIcon = {
                    IconButton(onClick = actions.onBack) {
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
            if (library.configured) ConnectedCard(repo = state.repo, library = library) else SetupSteps()
            OutlinedTextField(
                value = repo,
                onValueChange = { repo = it; edited() },
                label = { Text(stringResource(R.string.settings_repo)) },
                isError = state.errorField == SettingsField.REPO,
                supportingText = state.error.takeIf { state.errorField == SettingsField.REPO }?.let { { Text(it) } },
                singleLine = true,
                enabled = !state.checking,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                modifier = Modifier.fillMaxWidth(),
            )
            TokenField(token = token, state = state, onToken = { token = it; edited() })
            AdvancedPath(path = path, enabled = !state.checking, onPath = { path = it; edited() })
            LanguagePicker(language = language, onLanguage = onLanguage)
            if (state.error != null && state.errorField == null) Text(state.error, color = MaterialTheme.colorScheme.error)
            Button(onClick = { actions.onSave(repo, path, token) }, enabled = !state.checking, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(if (state.checking) R.string.settings_checking else R.string.settings_connect))
            }
        }
    }
}

@Composable
private fun TokenField(token: String, state: SettingsUiState, onToken: (String) -> Unit) {
    val context = LocalContext.current
    val uriHandler = LocalUriHandler.current
    var visible by remember { mutableStateOf(false) }
    val tokenError = state.error.takeIf { state.errorField == SettingsField.TOKEN }
    OutlinedTextField(
        value = token,
        onValueChange = onToken,
        label = { Text(stringResource(R.string.settings_token)) },
        isError = tokenError != null,
        supportingText = {
            Text(tokenError ?: stringResource(if (state.hasToken) R.string.settings_token_keep else R.string.settings_token_help))
        },
        trailingIcon = {
            Row {
                IconButton(onClick = {
                    val clip = context.getSystemService(ClipboardManager::class.java)?.primaryClip
                    clip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(context)?.toString()?.trim()?.let(onToken)
                }) { Icon(painterResource(R.drawable.ic_paste), contentDescription = stringResource(R.string.action_paste)) }
                IconButton(onClick = { visible = !visible }) {
                    Icon(
                        painterResource(if (visible) R.drawable.ic_visibility_off else R.drawable.ic_visibility),
                        contentDescription = stringResource(if (visible) R.string.action_hide_token else R.string.action_show_token),
                    )
                }
            }
        },
        singleLine = true,
        enabled = !state.checking,
        visualTransformation = if (visible) VisualTransformation.None else PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = if (visible) KeyboardType.Text else KeyboardType.Password, autoCorrectEnabled = false),
        modifier = Modifier.fillMaxWidth(),
    )
    TextButton(onClick = { uriHandler.openUri(TOKEN_HELP_URL) }) { Text(stringResource(R.string.settings_token_link)) }
}

/** Il file di sync quasi nessuno lo cambia: resta chiuso, col valore visibile. */
@Composable
private fun AdvancedPath(path: String, enabled: Boolean, onPath: (String) -> Unit) {
    var open by rememberSaveable { mutableStateOf(false) }
    TextButton(onClick = { open = !open }) {
        Text(stringResource(if (open) R.string.settings_advanced_open else R.string.settings_advanced, path))
    }
    if (!open) return
    OutlinedTextField(
        value = path,
        onValueChange = onPath,
        label = { Text(stringResource(R.string.settings_path)) },
        singleLine = true,
        enabled = enabled,
        modifier = Modifier.fillMaxWidth(),
    )
}
