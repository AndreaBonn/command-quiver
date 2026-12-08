package com.github.commandquiver.android

import android.content.ClipData
import android.content.ClipboardManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.github.commandquiver.android.core.Entry
import com.github.commandquiver.android.ui.EntryEditorScreen
import com.github.commandquiver.android.ui.LibraryActions
import com.github.commandquiver.android.ui.LibraryScreen
import com.github.commandquiver.android.ui.LibraryViewModel
import com.github.commandquiver.android.ui.SettingsScreen

private enum class Screen { LIBRARY, EDITOR, SETTINGS }

class MainActivity : ComponentActivity() {

    private val viewModel: LibraryViewModel by viewModels { LibraryViewModel.factory(application) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent { AppTheme { App() } }
    }

    @Composable
    private fun App() {
        val state by viewModel.state.collectAsStateWithLifecycle()
        val settingsState by viewModel.settingsState.collectAsStateWithLifecycle()
        var screen by rememberSaveable { mutableStateOf(Screen.LIBRARY) }
        BackHandler(enabled = screen != Screen.LIBRARY) { screen = Screen.LIBRARY }
        when (screen) {
            Screen.LIBRARY -> LibraryScreen(
                state = state,
                actions = LibraryActions(
                    onQuery = viewModel::setQuery,
                    onSection = viewModel::setSection,
                    onSync = viewModel::sync,
                    onCopy = ::copy,
                    onNewEntry = { screen = Screen.EDITOR },
                    onSettings = {
                        viewModel.openSettings()
                        screen = Screen.SETTINGS
                    },
                    onMessageShown = viewModel::consumeMessage,
                ),
            )
            Screen.EDITOR -> EntryEditorScreen(
                library = state.library,
                initialSection = state.sectionUuid,
                onSave = { draft, onFailed ->
                    viewModel.addEntry(draft, onSaved = { screen = Screen.LIBRARY }, onFailed = onFailed)
                },
                onBack = { screen = Screen.LIBRARY },
            )
            Screen.SETTINGS -> SettingsScreen(
                state = settingsState,
                onSave = { repo, path, token -> viewModel.saveSettings(repo, path, token) { screen = Screen.LIBRARY } },
                onBack = { screen = Screen.LIBRARY },
            )
        }
    }

    private fun copy(entry: Entry) {
        val clipboard = getSystemService(ClipboardManager::class.java)
        clipboard.setPrimaryClip(ClipData.newPlainText(entry.name, entry.content))
        // Da Android 13 il sistema mostra già la sua conferma: un secondo avviso sarebbe un doppione
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            viewModel.showMessage(getString(R.string.copied))
        }
    }
}

@Composable
private fun AppTheme(content: @Composable () -> Unit) {
    val dark = isSystemInDarkTheme()
    val context = LocalContext.current
    val colors = when {
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        dark -> darkColorScheme()
        else -> lightColorScheme()
    }
    MaterialTheme(colorScheme = colors, content = content)
}
