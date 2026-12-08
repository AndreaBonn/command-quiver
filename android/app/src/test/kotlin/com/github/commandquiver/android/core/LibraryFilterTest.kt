package com.github.commandquiver.android.core

import org.junit.Assert.assertEquals
import org.junit.Test

class LibraryFilterTest {

    private fun entry(uuid: String, name: String, content: String = "", tags: String = "", section: String = "s-1") =
        Entry(
            uuid = uuid, name = name, content = content, type = EntryType.PROMPT, tags = tags,
            sectionUuid = section, createdAt = "", updatedAt = "",
        )

    private val library = Library(
        sections = listOf(Section("s-1", "Generale", 0, true), Section("s-2", "Server", 1, false)),
        entries = listOf(
            entry("1", "zeta", content = "docker ps"),
            entry("2", "Alfa", tags = "Rete, git"),
            entry("3", "beta", content = "ssh pi", section = "s-2"),
            entry("4", "orfana", section = "sparita"),
        ),
    )

    @Test
    fun noFilter_returnsEverythingSortedByNameIgnoringCase() {
        assertEquals(listOf("Alfa", "beta", "orfana", "zeta"), LibraryFilter.apply(library, query = "", sectionUuid = null).map { it.name })
    }

    @Test
    fun noFilter_sortsLowercaseAlfaBeforeUppercaseBeta() {
        val mixedCase = Library(sections = emptyList(), entries = listOf(entry("1", "Beta"), entry("2", "alfa")))
        assertEquals(listOf("alfa", "Beta"), LibraryFilter.apply(mixedCase, query = "", sectionUuid = null).map { it.name })
    }

    @Test
    fun query_matchesNameContentAndTagsIgnoringCase() {
        assertEquals(listOf("zeta"), LibraryFilter.apply(library, query = "DOCKER", sectionUuid = null).map { it.name })
        assertEquals(listOf("Alfa"), LibraryFilter.apply(library, query = "rete", sectionUuid = null).map { it.name })
        assertEquals(listOf("beta"), LibraryFilter.apply(library, query = " bet ", sectionUuid = null).map { it.name })
    }

    @Test
    fun query_withoutMatchesIsEmpty() {
        assertEquals(emptyList<Entry>(), LibraryFilter.apply(library, query = "nessuno", sectionUuid = null))
    }

    @Test
    fun section_filtersByUuid() {
        assertEquals(listOf("beta"), LibraryFilter.apply(library, query = "", sectionUuid = "s-2").map { it.name })
    }

    @Test
    fun defaultSection_alsoCollectsEntriesWithUnknownSectionLikeThePc() {
        assertEquals(listOf("Alfa", "orfana", "zeta"), LibraryFilter.apply(library, query = "", sectionUuid = "s-1").map { it.name })
    }

    @Test
    fun sectionName_resolvesUnknownToDefault() {
        assertEquals("Server", LibraryFilter.sectionName(library, "s-2"))
        assertEquals("Generale", LibraryFilter.sectionName(library, "sparita"))
    }

    @Test
    fun hashQuery_matchesOnlyThatExactTag() {
        val withTags = Library(
            sections = emptyList(),
            entries = listOf(entry("1", "Disco pieno", tags = "sistema"), entry("2", "du", tags = "Disco, spazio"), entry("3", "x", tags = "dischi")),
        )
        assertEquals(listOf("du"), LibraryFilter.apply(withTags, query = "#disco", sectionUuid = null).map { it.name })
    }

    @Test
    fun plainQuery_stillMatchesNamesContainingTheWord() {
        val withTags = Library(sections = emptyList(), entries = listOf(entry("1", "Disco pieno", tags = "sistema")))
        assertEquals(listOf("Disco pieno"), LibraryFilter.apply(withTags, query = "disco", sectionUuid = null).map { it.name })
    }

    @Test
    fun hashQuery_alsoFindsTextThatStartsWithHash() {
        val shell = Library(sections = emptyList(), entries = listOf(entry("1", "Script", content = "#!/bin/bash\necho ok")))
        assertEquals(listOf("Script"), LibraryFilter.apply(shell, query = "#!/bin", sectionUuid = null).map { it.name })
    }
}
