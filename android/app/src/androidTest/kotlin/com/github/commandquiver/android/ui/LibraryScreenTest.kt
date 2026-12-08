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

    private fun actions(onCopy: (Entry) -> Unit = {}, onMessageShown: () -> Unit = {}) = LibraryActions(
        onQuery = {}, onSection = {}, onSync = {}, onCopy = onCopy, onNewEntry = {}, onSettings = {},
        onMessageShown = onMessageShown,
    )

    @Test
    fun message_staysVisibleAfterBeingConsumed() {
        // Come il ViewModel: consumare il messaggio lo azzera nello stato
        var state by mutableStateOf(LibraryUiState(loaded = true, message = "Sincronizzato"))
        compose.setContent {
            LibraryScreen(state = state, actions = actions(onMessageShown = { state = state.copy(message = null) }))
        }
        compose.onNodeWithText("Sincronizzato").assertIsDisplayed()
    }

    @Test
    fun copyButton_copiesThatEntry() {
        val copied = mutableListOf<Entry>()
        val state = LibraryUiState(loaded = true, library = Library(sections = emptyList(), entries = listOf(entry)))
        compose.setContent { LibraryScreen(state = state, actions = actions(onCopy = { copied += it })) }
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
        compose.setContent { LibraryScreen(state = state, actions = actions()) }
        compose.onNodeWithText("Rete").assertIsDisplayed()
        // Caso positivo + negativo: un solo badge, quello della voce in coda, non uno per voce
        compose.onNodeWithText("Da inviare").assertIsDisplayed()
        assertEquals(1, compose.onAllNodesWithText("Da inviare").fetchSemanticsNodes().size)
    }

    @Test
    fun syncedEntry_hasNoPendingBadge() {
        val state = LibraryUiState(
            loaded = true,
            library = Library(sections = emptyList(), entries = listOf(entry)),
            pending = emptySet(),
        )
        compose.setContent { LibraryScreen(state = state, actions = actions()) }
        compose.onNodeWithText("Disco").assertIsDisplayed()
        compose.onNodeWithText("Da inviare").assertDoesNotExist()
    }
}
