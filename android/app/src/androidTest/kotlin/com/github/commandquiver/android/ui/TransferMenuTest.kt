package com.github.commandquiver.android.ui

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.github.commandquiver.android.core.Entry
import com.github.commandquiver.android.core.EntryType
import com.github.commandquiver.android.core.Library
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class TransferMenuTest {

    @get:Rule
    val compose = createComposeRule()

    private val entry = Entry(
        uuid = "e-1", name = "Disco", content = "df -h", type = EntryType.SHELL, tags = "",
        sectionUuid = "", createdAt = "", updatedAt = "",
    )

    private fun actions(onImport: () -> Unit = {}, onExport: () -> Unit = {}) = LibraryActions(
        onQuery = {}, onSection = {}, onSync = {}, onCopy = {}, onNewEntry = {}, onNewEntryWith = {},
        onSettings = {}, onDemo = {}, onMessageShown = {}, onImport = onImport, onExport = onExport,
    )

    private fun withEntry() = LibraryUiState(loaded = true, library = Library(sections = emptyList(), entries = listOf(entry)))

    @Test
    fun menu_offersImportAndExport_andCallsTheMatchingAction() {
        val calls = mutableListOf<String>()
        compose.setItalianContent {
            LibraryScreen(state = withEntry(), actions = actions({ calls += "import" }, { calls += "export" }), showCopyHint = false)
        }
        compose.onNodeWithContentDescription("Altre azioni").performClick()
        compose.onNodeWithText("Importa voci…").assertIsDisplayed()
        compose.onNodeWithText("Esporta voci…").assertIsEnabled().performClick()
        compose.onNodeWithContentDescription("Altre azioni").performClick()
        compose.onNodeWithText("Importa voci…").performClick()
        assertEquals(listOf("export", "import"), calls)
    }

    @Test
    fun emptyLibrary_offersImportButNotExport() {
        val calls = mutableListOf<String>()
        compose.setItalianContent {
            LibraryScreen(state = LibraryUiState(loaded = true), actions = actions({ calls += "import" }, { calls += "export" }), showCopyHint = false)
        }
        compose.onNodeWithContentDescription("Altre azioni").performClick()
        compose.onNodeWithText("Esporta voci…").assertIsNotEnabled()
        compose.onNodeWithText("Importa voci…").assertIsEnabled().performClick()
        assertEquals(listOf("import"), calls)
    }
}
