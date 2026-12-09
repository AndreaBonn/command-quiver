package com.github.commandquiver.android.ui

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.espresso.Espresso
import com.github.commandquiver.android.core.Entry
import com.github.commandquiver.android.core.EntryType
import com.github.commandquiver.android.core.Library
import com.github.commandquiver.android.core.Section
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/** Comportamenti introdotti dalle proposte UX, osservati sulle schermate vere. */
class UxScreensTest {

    @get:Rule
    val compose = createComposeRule()

    private val section = Section(uuid = "s-1", name = "Generale", position = 0, isDefault = true)
    private val disk = Entry(
        uuid = "e-1", name = "Disco", content = "df -h", type = EntryType.SHELL, tags = "sistema",
        sectionUuid = "s-1", createdAt = "", updatedAt = "",
    )
    private val library = Library(sections = listOf(section), entries = listOf(disk))

    private class Calls {
        val copied = mutableListOf<Entry>()
        val queries = mutableListOf<String>()
        val newWith = mutableListOf<String>()
    }

    private fun showLibrary(state: LibraryUiState, calls: Calls = Calls(), showCopyHint: Boolean = false): Calls {
        compose.setItalianContent {
            AppTheme {
                LibraryScreen(
                    state = state,
                    actions = LibraryActions(
                        onQuery = { calls.queries += it }, onSection = {}, onSync = {}, onCopy = { calls.copied += it },
                        onNewEntry = {}, onNewEntryWith = { calls.newWith += it }, onSettings = {}, onDemo = {},
                        onMessageShown = {},
                    ),
                    showCopyHint = showCopyHint,
                )
            }
        }
        return calls
    }

    // --- libreria ---

    @Test
    fun tapOnTheEntryName_copiesTheEntry() {
        val calls = showLibrary(LibraryUiState(loaded = true, library = library))
        // Il nodo del nome, non la card intera: il centro della card può cadere su un tag, che filtra invece di copiare
        compose.onNodeWithText("Disco", useUnmergedTree = true).performClick()
        assertEquals(listOf(disk), calls.copied)
    }

    @Test
    fun copiedEntry_showsCopiedOnlyOnThatEntry() {
        val other = disk.copy(uuid = "e-2", name = "Rete", content = "ip a")
        showLibrary(LibraryUiState(loaded = true, library = library.copy(entries = listOf(disk, other)), copiedUuid = "e-1"))
        assertEquals(1, compose.onAllNodes(hasText("✓ Copiato")).fetchSemanticsNodes().size)
    }

    @Test
    fun tagTap_filtersByThatTag() {
        val calls = showLibrary(LibraryUiState(loaded = true, library = library))
        compose.onNodeWithText("#sistema").performClick()
        assertEquals(listOf("#sistema"), calls.queries)
    }

    @Test
    fun firstRun_showsWelcomeWithoutSearch() {
        showLibrary(LibraryUiState(loaded = true))
        compose.onNodeWithText("I tuoi prompt e comandi del PC, sul telefono").assertIsDisplayed()
        compose.onNodeWithText("Collega il PC").assertIsDisplayed()
        // Caso negativo appaiato al positivo sotto: la ricerca c'è appena la libreria ha voci
        assertEquals(0, compose.onAllNodes(hasText("Cerca per nome, contenuto o tag")).fetchSemanticsNodes().size)
    }

    @Test
    fun libraryWithEntries_showsSearch() {
        showLibrary(LibraryUiState(loaded = true, library = library))
        assertEquals(1, compose.onAllNodes(hasText("Cerca per nome, contenuto o tag")).fetchSemanticsNodes().size)
    }

    @Test
    fun noResults_offersToCreateTheEntryFromTheQuery() {
        val calls = showLibrary(LibraryUiState(loaded = true, library = library, query = "kubectl"))
        compose.onNodeWithText("Crea la voce «kubectl»").performClick()
        assertEquals(listOf("kubectl"), calls.newWith)
    }

    @Test
    fun copyHint_isShownOnlyWhenRequested() {
        showLibrary(LibraryUiState(loaded = true, library = library), showCopyHint = true)
        compose.onNodeWithText("Tocca una voce per copiarla", substring = true).assertIsDisplayed()
    }

    // --- nuova voce ---

    private fun showEditor(start: EditorStart = EditorStart(sectionUuid = null)): MutableList<Boolean> {
        val back = mutableListOf<Boolean>()
        compose.setItalianContent {
            AppTheme { EntryEditorScreen(library = library, start = start, saving = false, onSave = {}, onBack = { back += true }) }
        }
        return back
    }

    @Test
    fun backWithTypedText_asksBeforeDiscarding() {
        val back = showEditor()
        compose.onNode(hasText("Contenuto") and hasSetTextAction()).performTextInput("docker ps")
        Espresso.closeSoftKeyboard()
        Espresso.pressBack()
        compose.onNodeWithText("Scartare la nuova voce?").assertIsDisplayed()
        assertTrue(back.isEmpty())
        compose.onNodeWithText("Scarta").performClick()
        assertEquals(listOf(true), back)
    }

    @Test
    fun backWithOnlyThePrefilledText_leavesWithoutAsking() {
        val back = showEditor(EditorStart(sectionUuid = null, content = "kubectl"))
        Espresso.closeSoftKeyboard()
        Espresso.pressBack()
        assertEquals(listOf(true), back)
    }

    @Test
    fun usedTag_isAddedByTappingIt() {
        showEditor()
        Espresso.closeSoftKeyboard()
        compose.onNodeWithText("#sistema").performClick()
        compose.onNode(hasText("sistema") and hasSetTextAction()).assertIsDisplayed()
    }

    // --- collegamento ---

    private fun showSettings(state: SettingsUiState, edited: MutableList<Boolean> = mutableListOf()): MutableList<Boolean> {
        compose.setItalianContent {
            AppTheme {
                SettingsScreen(
                    state = state,
                    library = LibraryUiState(loaded = true),
                    actions = SettingsActions(onSave = { _, _, _ -> }, onEdited = { edited += true }, onBack = {}),
                )
            }
        }
        return edited
    }

    @Test
    fun tokenError_isShownUnderTheTokenField() {
        showSettings(SettingsUiState(repo = "bonn/vault", error = "Token GitHub non valido o scaduto", errorField = SettingsField.TOKEN))
        compose.onNodeWithText("Token GitHub non valido o scaduto").assertIsDisplayed()
        // Sotto il campo sostituisce l'aiuto: i due testi non compaiono insieme
        assertEquals(0, compose.onAllNodes(hasText("Token fine-grained", substring = true)).fetchSemanticsNodes().size)
    }

    @Test
    fun editingAFieldAfterAnError_clearsIt() {
        val edited = showSettings(SettingsUiState(error = "Scrivi utente/repo", errorField = SettingsField.REPO))
        compose.onNode(hasText("Repository (utente/repo o URL)") and hasSetTextAction()).performTextInput("bonn/vault")
        assertTrue(edited.isNotEmpty())
    }

    @Test
    fun connectButton_namesTheResult() {
        showSettings(SettingsUiState())
        compose.onNodeWithText("Collega e sincronizza").assertIsDisplayed()
    }
}
