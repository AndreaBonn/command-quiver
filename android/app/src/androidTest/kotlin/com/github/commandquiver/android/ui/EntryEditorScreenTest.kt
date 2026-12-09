package com.github.commandquiver.android.ui

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.test.espresso.Espresso
import com.github.commandquiver.android.core.EntryType
import com.github.commandquiver.android.core.Library
import com.github.commandquiver.android.core.EntryDraft
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.onNodeWithContentDescription
import com.github.commandquiver.android.core.Entry
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class EntryEditorScreenTest {

    @get:Rule
    val compose = createComposeRule()

    private val saved = mutableListOf<EntryDraft>()
    private val requiredMessage = "Scrivi il prompt o il comando da salvare"

    // Due «Salva»: in alto nella barra e in fondo al modulo; questi test usano quello in fondo
    private val bottomSave = hasText("Salva") and hasAnyAncestor(hasScrollAction())

    private fun showEditor() {
        compose.setItalianContent {
            // Come LibraryViewModel.editorSave: dopo l'invio il salvataggio è in corso
            var saving by remember { mutableStateOf(false) }
            EntryEditorScreen(
                library = Library.EMPTY,
                start = EditorStart(sectionUuid = null),
                saving = saving,
                onSave = { draft ->
                    saved += draft
                    saving = true
                },
                onBack = {},
            )
        }
    }

    private fun typeContent(text: String) {
        compose.onNode(hasText("Contenuto") and hasSetTextAction()).performTextInput(text)
        // Typing opens the keyboard, and while it animates imePadding keeps moving "Salva":
        // close it and wait, so the clicks below hit a button that stays put.
        Espresso.closeSoftKeyboard()
        compose.waitForIdle()
    }

    // The column scrolls: without scrolling first, "Salva" can sit outside the viewport.
    private fun tapSave() {
        compose.onNode(bottomSave).performScrollTo().performClick()
    }

    @Test
    fun save_withEmptyContent_showsErrorAndDoesNotSave() {
        showEditor()
        tapSave()
        compose.waitUntil(timeoutMillis = 5_000) {
            compose.onAllNodesWithText(requiredMessage).fetchSemanticsNodes().size == 1
        }
        compose.onNodeWithText(requiredMessage).assertIsDisplayed()
        assertEquals(emptyList<EntryDraft>(), saved)
    }

    @Test
    fun save_withBlankContent_doesNotSave() {
        showEditor()
        typeContent("   ")
        tapSave()
        compose.onNodeWithText(requiredMessage).assertIsDisplayed()
        assertEquals(emptyList<EntryDraft>(), saved)
    }

    @Test
    fun save_withValidContent_passesDraftAndShowsNoError() {
        showEditor()
        typeContent("df -h")
        tapSave()
        compose.waitUntil(timeoutMillis = 5_000) { saved.size == 1 }
        assertEquals(
            listOf(EntryDraft(name = "", content = "df -h", type = EntryType.PROMPT, tags = "", sectionUuid = "")),
            saved,
        )
        assertEquals(0, compose.onAllNodesWithText(requiredMessage).fetchSemanticsNodes().size)
    }

    @Test
    fun save_tappedTwiceQuickly_callsOnSaveOnce() {
        showEditor()
        typeContent("df -h")
        compose.onNode(bottomSave).performScrollTo()
        val save = compose.onNode(bottomSave)
        save.performClick()
        save.performClick()
        compose.waitForIdle()
        assertEquals(1, saved.size)
    }

    private val existing = Entry(
        uuid = "e-1", name = "Disco", content = "df -h", type = EntryType.SHELL, tags = "disco",
        sectionUuid = "", createdAt = "", updatedAt = "",
    )

    @Test
    fun edit_changedContent_cardShowsTheNewText() {
        compose.setItalianContent {
            AppTheme {
                var entry by remember { mutableStateOf(existing) }
                var editing by remember { mutableStateOf(false) }
                if (editing) {
                    EntryEditorScreen(
                        library = Library(sections = emptyList(), entries = listOf(entry)),
                        start = EditorStart(sectionUuid = null, entry = entry),
                        saving = false,
                        onSave = { draft ->
                            entry = entry.copy(content = draft.content, name = draft.name)
                            editing = false
                        },
                        onBack = { editing = false },
                    )
                } else {
                    LibraryScreen(
                        state = LibraryUiState(loaded = true, library = Library(sections = emptyList(), entries = listOf(entry))),
                        actions = LibraryActions(
                            onQuery = {}, onSection = {}, onSync = {}, onCopy = {}, onNewEntry = {}, onNewEntryWith = {},
                            onSettings = {}, onDemo = {}, onMessageShown = {}, onEdit = { editing = true },
                        ),
                        showCopyHint = false,
                    )
                }
            }
        }
        compose.onNodeWithContentDescription("Modifica Disco").performClick()
        compose.onNodeWithText("Modifica voce").assertIsDisplayed()
        compose.onNode(hasSetTextAction() and hasText("df -h")).assertIsDisplayed()
        compose.onNode(hasSetTextAction() and hasText("df -h")).performTextInput(" -x tmpfs")
        Espresso.closeSoftKeyboard()
        compose.waitForIdle()
        compose.onNode(bottomSave).performScrollTo().performClick()
        compose.waitUntil(timeoutMillis = 5_000) { compose.onAllNodesWithText("df -h -x tmpfs").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("df -h -x tmpfs").assertIsDisplayed()
    }
}
