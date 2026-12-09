package com.github.commandquiver.android.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.github.commandquiver.android.core.Entry
import com.github.commandquiver.android.core.EntryType
import com.github.commandquiver.android.core.Library
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class LibraryScreenTest {

    @get:Rule
    val compose = createComposeRule()

    private val entry = Entry(
        uuid = "e-1", name = "Disco", content = "df -h", type = EntryType.SHELL, tags = "",
        sectionUuid = "", createdAt = "", updatedAt = "",
    )

    private fun actions(
        onCopy: (Entry) -> Unit = {},
        onMessageShown: () -> Unit = {},
        onQuery: (String) -> Unit = {},
        onNewEntryWith: (String) -> Unit = {},
        onDelete: (Entry) -> Unit = {},
        onUndoDelete: () -> Unit = {},
    ) = LibraryActions(
        onQuery = onQuery, onSection = {}, onSync = {}, onCopy = onCopy, onNewEntry = {}, onNewEntryWith = onNewEntryWith,
        onSettings = {}, onDemo = {}, onMessageShown = onMessageShown, onDelete = onDelete, onUndoDelete = onUndoDelete,
    )

    @Test
    fun message_staysVisibleAfterBeingConsumed() {
        // Come il ViewModel: consumare il messaggio lo azzera nello stato
        var state by mutableStateOf(LibraryUiState(loaded = true, message = "Sincronizzato"))
        compose.setItalianContent {
            LibraryScreen(state = state, actions = actions(onMessageShown = { state = state.copy(message = null) }), showCopyHint = false)
        }
        compose.onNodeWithText("Sincronizzato").assertIsDisplayed()
    }

    @Test
    fun copyButton_copiesThatEntry() {
        val copied = mutableListOf<Entry>()
        val state = LibraryUiState(loaded = true, library = Library(sections = emptyList(), entries = listOf(entry)))
        compose.setItalianContent { LibraryScreen(state = state, actions = actions(onCopy = { copied += it }), showCopyHint = false) }
        compose.onNodeWithContentDescription("Copia Disco").performClick()
        assertEquals(listOf(entry), copied)
    }

    @Test
    fun pendingEntry_showsBadgeOnlyOnQueuedEntry() {
        val synced = entry.copy(uuid = "e-2", name = "Rete")
        val state = LibraryUiState(
            loaded = true,
            library = Library(sections = emptyList(), entries = listOf(entry, synced)),
            pending = setOf("e-1"),
        )
        compose.setItalianContent { LibraryScreen(state = state, actions = actions(), showCopyHint = false) }
        compose.onNodeWithText("Rete").assertIsDisplayed()
        // Caso positivo + negativo: un solo badge, quello della voce in coda, non uno per voce
        compose.onNodeWithText("Da inviare", substring = true).assertIsDisplayed()
        assertEquals(1, compose.onAllNodesWithText("Da inviare", substring = true).fetchSemanticsNodes().size)
    }

    @Test
    fun syncedEntry_hasNoPendingBadge() {
        val state = LibraryUiState(
            loaded = true,
            library = Library(sections = emptyList(), entries = listOf(entry)),
            pending = emptySet(),
        )
        compose.setItalianContent { LibraryScreen(state = state, actions = actions(), showCopyHint = false) }
        compose.onNodeWithText("Disco").assertIsDisplayed()
        compose.onNodeWithText("Da inviare", substring = true).assertDoesNotExist()
    }

    @Test
    fun deleteButton_deletesThatEntry() {
        val deleted = mutableListOf<Entry>()
        val state = LibraryUiState(loaded = true, library = Library(sections = emptyList(), entries = listOf(entry)))
        compose.setItalianContent { LibraryScreen(state = state, actions = actions(onDelete = { deleted += it }), showCopyHint = false) }
        compose.onNodeWithContentDescription("Elimina Disco").performClick()
        assertEquals(listOf(entry), deleted)
    }

    @Test
    fun pendingDelete_showsUndoSnackbarAndUndoCallsBack() {
        var undone = 0
        val state = LibraryUiState(loaded = true, pendingDeleteUuid = "e-1")
        compose.setItalianContent { LibraryScreen(state = state, actions = actions(onUndoDelete = { undone++ }), showCopyHint = false) }
        compose.onNodeWithText("Eliminata").assertIsDisplayed()
        compose.onNodeWithText("Annulla").performClick()
        compose.waitUntil(timeoutMillis = 5_000) { undone == 1 }
    }

    @Test
    fun noPendingDelete_showsNoUndoSnackbar() {
        val state = LibraryUiState(loaded = true, library = Library(sections = emptyList(), entries = listOf(entry)))
        compose.setItalianContent { LibraryScreen(state = state, actions = actions(), showCopyHint = false) }
        compose.onNodeWithText("Disco").assertIsDisplayed()
        compose.onNodeWithText("Annulla").assertDoesNotExist()
    }

    @Test
    fun pendingDelete_whileMessageIsShown_showsUndoRightAway() {
        // Un messaggio breve (sync, «Copiato») è a schermo: l'Annulla non deve aspettare che scada
        var state by mutableStateOf(LibraryUiState(loaded = true, message = "Sincronizzato"))
        compose.setItalianContent {
            LibraryScreen(state = state, actions = actions(onMessageShown = { state = state.copy(message = null) }), showCopyHint = false)
        }
        compose.onNodeWithText("Sincronizzato").assertIsDisplayed()
        compose.mainClock.autoAdvance = false
        state = state.copy(pendingDeleteUuid = "e-1")
        compose.mainClock.advanceTimeBy(1_000)
        compose.onNodeWithText("Annulla").assertIsDisplayed()
    }
}
