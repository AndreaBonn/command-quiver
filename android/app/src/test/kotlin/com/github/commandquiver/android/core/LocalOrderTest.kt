package com.github.commandquiver.android.core

import org.junit.Assert.assertEquals
import org.junit.Test

class LocalOrderTest {

    private fun entry(uuid: String, name: String, createdAt: String = "") = Entry(
        uuid = uuid, name = name, content = "", type = EntryType.PROMPT, tags = "",
        sectionUuid = "s-1", createdAt = createdAt, updatedAt = "",
    )

    private val entries = listOf(
        entry("1", "zeta", createdAt = "2026-12-02T10:00:00+00:00"),
        entry("2", "Alfa", createdAt = "2026-12-03 10:00:00"),
        entry("3", "beta", createdAt = "2026-12-01T10:00:00+00:00"),
    )

    private fun names(mode: SortMode, positions: Map<String, Int> = emptyMap(), list: List<Entry> = entries) =
        LocalOrder.sort(entries = list, mode = mode, positions = positions).map { it.name }

    @Test
    fun nameAsc_ignoresCase() {
        assertEquals(listOf("Alfa", "beta", "zeta"), names(SortMode.NAME_ASC))
    }

    @Test
    fun nameDesc_isTheReverse() {
        assertEquals(listOf("zeta", "beta", "Alfa"), names(SortMode.NAME_DESC))
    }

    @Test
    fun recent_putsNewestFirstAcrossFormats() {
        assertEquals(listOf("Alfa", "zeta", "beta"), names(SortMode.RECENT))
    }

    @Test
    fun oldest_putsOldestFirst() {
        assertEquals(listOf("beta", "zeta", "Alfa"), names(SortMode.OLDEST))
    }

    @Test
    fun recent_missingDateIsTheOldest() {
        val list = entries + entry("4", "senzadata")
        assertEquals("senzadata", names(SortMode.RECENT, list = list).last())
        assertEquals("senzadata", names(SortMode.OLDEST, list = list).first())
    }

    @Test
    fun recent_sameDateFallsBackToName() {
        val list = listOf(entry("1", "b", "2026-12-01T10:00:00+00:00"), entry("2", "a", "2026-12-01T10:00:00+00:00"))
        assertEquals(listOf("a", "b"), names(SortMode.RECENT, list = list))
    }

    @Test
    fun personal_sortsByPositionThenUnpositionedByName() {
        val positions = mapOf("1" to 0, "3" to 1)
        assertEquals(listOf("zeta", "beta", "Alfa"), names(SortMode.PERSONAL, positions))
    }

    @Test
    fun personal_samePositionFallsBackToName() {
        val positions = mapOf("1" to 5, "2" to 5, "3" to 5)
        assertEquals(listOf("Alfa", "beta", "zeta"), names(SortMode.PERSONAL, positions))
    }

    @Test
    fun personal_withoutPositionsIsAlphabetical() {
        assertEquals(listOf("Alfa", "beta", "zeta"), names(SortMode.PERSONAL))
    }

    @Test
    fun sort_doesNotMutateInput() {
        val copy = entries.toList()
        LocalOrder.sort(entries = entries, mode = SortMode.NAME_DESC, positions = emptyMap())
        assertEquals(copy, entries)
    }

    @Test
    fun libraryFilter_appliesModeAndPositions() {
        val library = Library(sections = listOf(Section("s-1", "Generale", 0, true)), entries = entries)
        val result = LibraryFilter.apply(
            library = library, query = "", sectionUuid = null,
            sort = SortMode.PERSONAL, positions = mapOf("3" to 0, "1" to 1),
        )
        assertEquals(listOf("beta", "zeta", "Alfa"), result.map { it.name })
    }

    @Test
    fun libraryFilter_defaultIsNameAsc() {
        val library = Library(sections = listOf(Section("s-1", "Generale", 0, true)), entries = entries)
        assertEquals(listOf("Alfa", "beta", "zeta"), LibraryFilter.apply(library, query = "", sectionUuid = null).map { it.name })
    }
}
