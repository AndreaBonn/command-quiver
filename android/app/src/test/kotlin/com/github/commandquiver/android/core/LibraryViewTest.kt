package com.github.commandquiver.android.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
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
    fun all_putsFavoritesFirstEachGroupInTheChosenOrder() {
        val groups = LibraryView.groups(library, ListRequest(query = "", selection = LibrarySelection.All), favorites = setOf("z"))

        assertEquals(listOf("zsh"), names(groups.favorites))
        assertEquals(listOf("awk", "bash", "curl"), names(groups.others))
        assertEquals(listOf("zsh", "awk", "bash", "curl"), names(groups.all))
        assertFalse(groups.headed)
    }

    @Test
    fun all_withoutFavorites_listsEverythingAsLibraryFilter() {
        val groups = LibraryView.groups(library, ListRequest(query = "", selection = LibrarySelection.All), favorites = emptySet())

        assertEquals(names(LibraryFilter.apply(library, query = "", sectionUuid = null)), names(groups.all))
    }

    @Test
    fun section_favoritesFirstOnlyAmongItsEntries() {
        val request = ListRequest(query = "", selection = LibrarySelection.Section("s-2"), sort = SortMode.NAME_DESC)

        val groups = LibraryView.groups(library, request, favorites = setOf("b", "z"))

        assertEquals(listOf("bash", "curl"), names(groups.all))
    }

    @Test
    fun recent_sortsInsideEachGroup() {
        val dated = Library(
            sections = library.sections,
            entries = listOf(
                entry("1", "old-fav").copy(createdAt = "2026-12-01T10:00:00+00:00"),
                entry("2", "new-fav").copy(createdAt = "2026-12-03T10:00:00+00:00"),
                entry("3", "newest").copy(createdAt = "2026-12-04T10:00:00+00:00"),
                entry("4", "oldest").copy(createdAt = "2026-11-01T10:00:00+00:00"),
            ),
        )
        val request = ListRequest(query = "", selection = LibrarySelection.All, sort = SortMode.RECENT)

        assertEquals(listOf("new-fav", "old-fav", "newest", "oldest"), names(LibraryView.groups(dated, request, favorites = setOf("1", "2")).all))
    }

    @Test
    fun personal_aNonFavoriteAtPositionZeroStaysBelowTheFavorites() {
        val request = ListRequest(query = "", selection = LibrarySelection.All, sort = SortMode.PERSONAL, positions = mapOf("a" to 0, "c" to 1, "z" to 2))

        assertEquals(listOf("curl", "zsh", "awk", "bash"), names(LibraryView.groups(library, request, favorites = setOf("c", "z")).all))
    }

    @Test
    fun visible_pinnedNewEntryRisesOnlyInsideItsGroup() {
        val groups = LibraryView.groups(library, ListRequest(query = "", selection = LibrarySelection.All), favorites = setOf("z"))

        assertEquals(listOf("zsh", "curl", "awk", "bash"), names(LibraryView.visible(groups, pinned = "c")))
        assertEquals(listOf("zsh", "awk", "bash", "curl"), names(LibraryView.visible(groups, pinned = null)))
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
    fun favoritesSearch_returnsStarredMatchesThenTheOtherMatches() {
        val request = ListRequest(query = "a", selection = LibrarySelection.Favorites)

        val groups = LibraryView.groups(library, request, favorites = setOf("b"))

        assertEquals(listOf("bash"), names(groups.favorites))
        assertEquals(listOf("awk"), names(groups.others))
        assertTrue(groups.headed)
    }

    @Test
    fun favoritesSearch_searchesEverySectionWithoutDuplicates() {
        val request = ListRequest(query = "", selection = LibrarySelection.Favorites)
        val searched = request.copy(query = "s")
        val everywhere = LibraryFilter.apply(library, query = "s", sectionUuid = null)

        val groups = LibraryView.groups(library, searched, favorites = setOf("z"))

        assertEquals(names(everywhere).sorted(), names(groups.all).sorted())
        assertEquals(groups.all.size, groups.all.map { it.uuid }.toSet().size)
        assertEquals(listOf("zsh"), names(LibraryView.groups(library, request, favorites = setOf("z")).all))
    }

    @Test
    fun favoritesSearch_tagQueryAndSortApplyToEachGroup() {
        val request = ListRequest(query = "#rete", selection = LibrarySelection.Favorites, sort = SortMode.NAME_DESC)

        val groups = LibraryView.groups(library, request, favorites = setOf("a", "c"))

        assertEquals(listOf("curl"), names(groups.favorites))
        assertEquals(emptyList<String>(), names(groups.others))
    }

    @Test
    fun sectionSearch_hasNoHeadersAndTheSameEntriesAsLibraryFilter() {
        val request = ListRequest(query = "a", selection = LibrarySelection.Section("s-2"))

        val groups = LibraryView.groups(library, request, favorites = setOf("b"))

        assertFalse(groups.headed)
        assertEquals(names(LibraryFilter.apply(library, query = "a", sectionUuid = "s-2")).sorted(), names(groups.all).sorted())
    }
}
