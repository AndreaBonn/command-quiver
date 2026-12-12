package com.github.commandquiver.android.ui

import com.github.commandquiver.android.core.Entry
import com.github.commandquiver.android.core.EntryType
import com.github.commandquiver.android.core.Library
import com.github.commandquiver.android.core.LibrarySelection
import org.junit.Assert.assertEquals
import org.junit.Test

class StartSelectionTest {

    private val library = Library(
        sections = emptyList(),
        entries = listOf(Entry(uuid = "a", name = "a", content = "", type = EntryType.PROMPT, tags = "", sectionUuid = "", createdAt = "", updatedAt = "")),
    )

    @Test
    fun startChoice_realLibraryWithAStar_opensFavoritesAndPrunes() {
        val choice = LibraryUiState(loaded = true, library = library).startChoice(favorites = setOf("a"))

        assertEquals(StartChoice(selection = LibrarySelection.Favorites, existing = setOf("a")), choice)
    }

    @Test
    fun startChoice_onTheDemoLibrary_staysOnAllAndDoesNotPrune() {
        val choice = LibraryUiState(loaded = true, library = library, showingDemo = true).startChoice(favorites = setOf("a"))

        assertEquals(StartChoice(selection = LibrarySelection.All, existing = null), choice)
    }

    @Test
    fun startChoice_withAPendingDelete_keepsThatEntryAmongTheExisting() {
        val choice = LibraryUiState(loaded = true, library = library, pendingDeleteUuid = "b").startChoice(favorites = setOf("b"))

        assertEquals(setOf("a", "b"), choice.existing)
    }
}
