package com.github.commandquiver.android

import com.github.commandquiver.android.core.sectionUuid
import com.github.commandquiver.android.core.LibrarySelection
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.github.commandquiver.android.core.Entry
import com.github.commandquiver.android.core.readUtf8Bounded
import com.github.commandquiver.android.settings.UiPrefs
import com.github.commandquiver.android.settings.currentLanguage
import com.github.commandquiver.android.settings.localizedContext
import com.github.commandquiver.android.ui.AppTheme
import com.github.commandquiver.android.ui.EditorSave
import com.github.commandquiver.android.ui.EditorStart
import com.github.commandquiver.android.ui.EntryEditorScreen
import com.github.commandquiver.android.ui.LibraryActions
import com.github.commandquiver.android.ui.LibraryScreen
import com.github.commandquiver.android.ui.LibraryViewModel
import com.github.commandquiver.android.ui.FavoritesState
import com.github.commandquiver.android.ui.FavoritesViewModel
import com.github.commandquiver.android.ui.ListPrefs
import com.github.commandquiver.android.ui.OrderViewModel
import com.github.commandquiver.android.ui.SectionsActions
import com.github.commandquiver.android.ui.SectionsScreen
import com.github.commandquiver.android.ui.SettingsActions
import com.github.commandquiver.android.ui.SettingsScreen
import com.github.commandquiver.android.ui.SettingsViewModel
import com.github.commandquiver.android.ui.UpdateDialog
import com.github.commandquiver.android.ui.UpdateViewModel
import com.github.commandquiver.android.ui.closesEditorAfterSave
import java.io.IOException

private enum class Screen { LIBRARY, EDITOR, SETTINGS, SECTIONS }

private const val UI_PREFS = "ui"
private const val KEY_HAS_COPIED = "has_copied"
private const val JSON_MIME = "application/json"
private const val EXPORT_FILE_NAME = "command-quiver-export.json"

class MainActivity : ComponentActivity() {

    private val viewModel: LibraryViewModel by viewModels { LibraryViewModel.factory(application) }
    private val settingsViewModel: SettingsViewModel by viewModels { SettingsViewModel.factory(application) }
    private val orderViewModel: OrderViewModel by viewModels { OrderViewModel.factory(application) }
    private val favoritesViewModel: FavoritesViewModel by viewModels { FavoritesViewModel.factory(application) }
    private val updateViewModel: UpdateViewModel by viewModels { UpdateViewModel.factory(application) }

    // Il selettore di sistema: un risultato nullo è «annulla» e non dice niente all'utente
    private val pickImport = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) viewModel.importFrom { readText(uri) }
    }
    private val pickExport = registerForActivityResult(ActivityResultContracts.CreateDocument(JSON_MIME)) { uri ->
        if (uri != null) viewModel.exportTo { writeText(uri, it) }
    }

    // L'aiuto «tocca una voce per copiarla» serve finché l'utente non ha mai copiato
    private var hasCopied by mutableStateOf(false)

    // Le risorse dell'Activity seguono la lingua scelta (o quella di sistema al primo avvio): vale anche
    // per stringResource di Compose, che legge da LocalContext, cioè da questa Activity
    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(localizedContext(base = newBase, language = UiPrefs(newBase).currentLanguage(newBase)))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        hasCopied = getSharedPreferences(UI_PREFS, Context.MODE_PRIVATE).getBoolean(KEY_HAS_COPIED, false)
        enableEdgeToEdge()
        setContent { AppTheme { App() } }
    }

    /** Al primo caricamento di libreria e stelle sceglie la vista di avvio, poi toglie le stelle di voci sparite. */
    @Composable
    private fun ApplyStartSelection(loaded: Boolean, favorites: FavoritesState) {
        LaunchedEffect(loaded, favorites.loaded) {
            if (loaded && favorites.loaded) viewModel.applyStartSelection(favorites.uuids)?.let { favoritesViewModel.prune(existing = it) }
        }
    }

    @Composable
    private fun App() {
        val state by viewModel.state.collectAsStateWithLifecycle()
        val settingsState by settingsViewModel.settingsState.collectAsStateWithLifecycle()
        val order by orderViewModel.state.collectAsStateWithLifecycle()
        val favorites by favoritesViewModel.state.collectAsStateWithLifecycle()
        val update by updateViewModel.available.collectAsStateWithLifecycle()
        var screen by rememberSaveable { mutableStateOf(Screen.LIBRARY) }
        var editorContent by rememberSaveable { mutableStateOf("") }
        // Uuid della voce in modifica, stringa vuota per una voce nuova: sopravvive a rotazione e morte del processo
        var editingUuid by rememberSaveable { mutableStateOf("") }
        // Ogni editor aperto ha la sua sessione: un salvataggio finito tardi chiude solo l'editor che l'ha chiesto
        var editorSession by rememberSaveable { mutableIntStateOf(0) }
        var savedSession by rememberSaveable { mutableIntStateOf(-1) }
        // Una voce nuova aperta dalla vista Preferiti nasce già con la stella, altrimenti sparirebbe dalla vista
        var editorStarsNew by rememberSaveable { mutableStateOf(false) }
        val openEditor = { content: String ->
            editorContent = content
            editorStarsNew = state.selection == LibrarySelection.Favorites
            editingUuid = ""
            editorSession += 1
            screen = Screen.EDITOR
        }
        val openEditEditor = { entry: Entry ->
            editingUuid = entry.uuid
            editorSession += 1
            screen = Screen.EDITOR
        }
        val editingEntry = state.library.entries.firstOrNull { it.uuid == editingUuid }
        // La voce da modificare non c'è più (eliminata dal PC col sync): niente editor vuoto, si torna alla lista
        val editedEntryGone = screen == Screen.EDITOR && editingUuid.isNotEmpty() && state.loaded && editingEntry == null
        LaunchedEffect(editedEntryGone) {
            if (editedEntryGone) {
                screen = Screen.LIBRARY
                viewModel.editedEntryGone()
            }
        }
        // Il salvataggio finisce anche dopo una rotazione: chi chiude l'editor è lo stato, non un callback della schermata
        LaunchedEffect(state.editorSave) {
            if (state.editorSave == EditorSave.SAVED) {
                val openSession = editorSession.takeIf { screen == Screen.EDITOR }
                if (closesEditorAfterSave(state.editorSave, savedSession, openSession)) screen = Screen.LIBRARY
                viewModel.editorClosed()
            }
        }
        ApplyStartSelection(loaded = state.loaded, favorites = favorites)
        BackHandler(enabled = screen != Screen.LIBRARY) { screen = Screen.LIBRARY }
        SideEffect { settingsViewModel.setFormVisible(screen == Screen.SETTINGS) }
        update?.let { UpdateDialog(release = it, onDownload = { openDownload(it.apkUrl) }, onDismiss = updateViewModel::dismiss) }
        when (screen) {
            Screen.LIBRARY -> LibraryScreen(
                // Finché le stelle non sono lette la lista resta in caricamento: si aprirebbe su Tutte e poi salterebbe
                state = if (favorites.loaded) state else state.copy(loaded = false),
                actions = LibraryActions(
                    onQuery = viewModel::setQuery,
                    onSection = viewModel::setSelection,
                    onSync = { viewModel.sync() },
                    onCopy = ::copy,
                    onNewEntry = { openEditor("") },
                    onNewEntryWith = openEditor,
                    onSettings = {
                        settingsViewModel.openSettings()
                        screen = Screen.SETTINGS
                    },
                    onSections = { screen = Screen.SECTIONS },
                    onImport = { pickImport.launch(arrayOf(JSON_MIME)) },
                    onExport = { pickExport.launch(EXPORT_FILE_NAME) },
                    onDemo = viewModel::showDemo,
                    onMessageShown = viewModel::consumeMessage,
                    onEdit = openEditEditor,
                    onDelete = { viewModel.requestDelete(it.uuid) },
                    onUndoDelete = viewModel::undoDelete,
                    onSort = orderViewModel::setSort,
                    onMove = { visible, uuid, up -> orderViewModel.moveEntry(visible = visible, uuid = uuid, up = up) },
                    onDragTo = { visible, uuid, target -> orderViewModel.moveEntryTo(visible = visible, uuid = uuid, targetIndex = target) },
                    onToggleFavorite = favoritesViewModel::toggle,
                    onAddFavorite = favoritesViewModel::add,
                ),
                showCopyHint = !hasCopied,
                prefs = ListPrefs(order = order, favorites = favorites),
            )
            Screen.EDITOR -> if (editingUuid.isEmpty() || editingEntry != null) {
                // key: aprire un'altra voce riparte da campi nuovi invece di riusare lo stato dell'editor precedente
                key(editingUuid) {
                    EntryEditorScreen(
                        library = state.library,
                        start = EditorStart(sectionUuid = state.selection.sectionUuid, content = editorContent, entry = editingEntry),
                        saving = state.editorSave != EditorSave.IDLE,
                        onSave = { draft ->
                            savedSession = editorSession
                            if (editingEntry == null) {
                                viewModel.addEntry(draft, onCreated = { if (editorStarsNew) favoritesViewModel.add(it) })
                            } else {
                                viewModel.saveEdit(editingEntry.uuid, draft)
                            }
                        },
                        onBack = { screen = Screen.LIBRARY },
                    )
                }
            }
            Screen.SECTIONS -> SectionsScreen(
                library = state.library,
                actions = SectionsActions(
                    onCreate = { name, done -> viewModel.createSection(name, onSaved = { done(null) }, onError = { done(it) }) },
                    onRename = { uuid, name, done -> viewModel.renameSection(uuid, name, onSaved = { done(null) }, onError = { done(it) }) },
                    onDelete = { uuid, done ->
                        // Un filtro su una sezione che sparisce mostrerebbe una lista vuota
                        if (state.selection == LibrarySelection.Section(uuid)) viewModel.setSelection(LibrarySelection.All)
                        viewModel.deleteSection(uuid, onSaved = { done(null) }, onError = { done(it) })
                    },
                    onBack = { screen = Screen.LIBRARY },
                ),
            )
            Screen.SETTINGS -> SettingsScreen(
                state = settingsState,
                library = state,
                actions = SettingsActions(
                    onSave = { repo, path, token ->
                        settingsViewModel.saveSettings(
                            repoText = repo,
                            path = path,
                            token = token,
                            onConfigured = viewModel::onConfigured,
                            onFailedAway = viewModel::showMessage,
                            onSaved = { screen = Screen.LIBRARY },
                        )
                    },
                    onEdited = settingsViewModel::clearSettingsError,
                    onBack = { screen = Screen.LIBRARY },
                ),
                language = UiPrefs(this).currentLanguage(applicationContext),
                onLanguage = ::changeLanguage,
            )
        }
    }

    // La cancellazione in attesa diventa definitiva quando l'app esce dalla vista: in background il processo può morire.
    // Non durante rotazione o recreate(): il ViewModel sopravvive e la finestra di Annulla deve restare di 5 s
    override fun onStop() {
        if (!isChangingConfigurations) viewModel.flushPendingDelete()
        super.onStop()
    }

    // Chiamati da una coroutine su IO: un flusso che non si apre è un errore di I/O, non un file vuoto
    private fun readText(uri: Uri): String =
        (contentResolver.openInputStream(uri) ?: throw IOException("flusso non disponibile")).use { it.readUtf8Bounded() }

    private fun writeText(uri: Uri, text: String) {
        (contentResolver.openOutputStream(uri, "wt") ?: throw IOException("flusso non disponibile"))
            .bufferedWriter(Charsets.UTF_8).use { it.write(text) }
    }

    // Il browser scarica l'APK; toccando il download Android chiede di installarlo sopra la versione attuale
    private fun openDownload(url: String) {
        updateViewModel.dismiss()
        try {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        } catch (_: ActivityNotFoundException) {
            viewModel.showMessage(getString(R.string.update_no_browser))
        }
    }

    private fun changeLanguage(language: String) {
        val prefs = UiPrefs(this)
        if (language == prefs.currentLanguage(applicationContext)) return
        prefs.savedLanguage = language
        // Le risorse si legano alla creazione dell'Activity: serve ricrearla per rileggerle
        recreate()
    }

    private fun copy(entry: Entry) {
        val clipboard = getSystemService(ClipboardManager::class.java)
        clipboard.setPrimaryClip(ClipData.newPlainText(entry.name, entry.content))
        viewModel.markCopied(entry.uuid)
        if (!hasCopied) {
            hasCopied = true
            getSharedPreferences(UI_PREFS, Context.MODE_PRIVATE).edit().putBoolean(KEY_HAS_COPIED, true).apply()
        }
        // Da Android 13 il sistema mostra già la sua conferma: un secondo avviso sarebbe un doppione
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            viewModel.showMessage(getString(R.string.copied))
        }
    }
}
