package com.github.commandquiver.android.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class LibraryViewTest {

    private fun entry(uuid: String, name: String, section: String = "s-1", tags: String = "") = Entry(
        uuid = uuid, name = name, content = "", type = EntryType.PROMPT, tags = tags,
        sectionUuid = section, createdAt = "", updatedAt = "",
    )

    private val library = Library(
        sections = listOf(Section("s-1", "Generale", 0, true), Section("s-2", "Server", 1, false)),
        entries = listOf(
            entry("z", "zsh"),
            entry("a", "awk", tags = "testo"),
            entry("b", "bash", section = "s-2"),
            entry("c", "curl", section = "s-2", tags = "rete"),
        ),
    )

    private fun names(entries: List<Entry>) = entries.map { it.name }

    @Test
    fun all_listsEveryEntryAsTodayWithNoFavoritesGroup() {
        val groups = LibraryView.groups(library, ListRequest(query = "", selection = LibrarySelection.All), favorites = setOf("z"))

        assertEquals(emptyList<String>(), names(groups.favorites))
        assertEquals(listOf("awk", "bash", "curl", "zsh"), names(groups.others))
        assertFalse(groups.headed)
    }

    @Test
    fun section_filtersBySectionAsLibraryFilter() {
        val request = ListRequest(query = "", selection = LibrarySelection.Section("s-2"))

        assertEquals(listOf("bash", "curl"), names(LibraryView.groups(library, request, favorites = emptySet()).others))
    }

    @Test
    fun favorites_listsOnlyExistingStarredEntriesSorted() {
        val request = ListRequest(query = "", selection = LibrarySelection.Favorites, sort = SortMode.NAME_DESC)

        val groups = LibraryView.groups(library, request, favorites = setOf("a", "c", "gone"))

        assertEquals(listOf("curl", "awk"), names(groups.favorites))
        assertEquals(emptyList<String>(), names(groups.others))
    }

    @Test
    fun favorites_noStarsIsEmpty() {
        val groups = LibraryView.groups(library, ListRequest(query = "", selection = LibrarySelection.Favorites), favorites = emptySet())

        assertEquals(emptyList<String>(), names(groups.favorites + groups.others))
    }

    @Test
    fun favorites_queryFiltersTheStarredEntries() {
        val request = ListRequest(query = "#rete", selection = LibrarySelection.Favorites)

        assertEquals(listOf("curl"), names(LibraryView.groups(library, request, favorites = setOf("a", "c")).favorites))
    }
}
