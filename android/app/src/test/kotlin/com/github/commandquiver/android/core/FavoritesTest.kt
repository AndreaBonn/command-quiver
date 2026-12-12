package com.github.commandquiver.android.core

import org.junit.Assert.assertEquals
import org.junit.Test

class FavoritesTest {

    private fun entry(uuid: String) = Entry(
        uuid = uuid, name = uuid, content = "", type = EntryType.PROMPT, tags = "",
        sectionUuid = "s-1", createdAt = "", updatedAt = "",
    )

    private val library = Library(sections = emptyList(), entries = listOf(entry("a"), entry("b"), entry("c")))

    @Test
    fun present_keepsOnlyFavoritesOfExistingEntries() {
        assertEquals(setOf("a", "c"), Favorites.present(favorites = setOf("a", "c", "gone"), library = library))
    }

    @Test
    fun present_noFavoritesIsEmpty() {
        assertEquals(emptySet<String>(), Favorites.present(favorites = emptySet(), library = library))
    }

    @Test
    fun present_emptyLibraryDropsEveryFavorite() {
        assertEquals(emptySet<String>(), Favorites.present(favorites = setOf("a"), library = Library.EMPTY))
    }

    @Test
    fun startSelection_isFavoritesWithAtLeastOneStar() {
        assertEquals(LibrarySelection.Favorites, Favorites.startSelection(present = setOf("a")))
    }

    @Test
    fun startSelection_isAllWithoutStars() {
        assertEquals(LibrarySelection.All, Favorites.startSelection(present = emptySet()))
    }
}
