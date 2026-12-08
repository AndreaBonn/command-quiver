package com.github.commandquiver.android.core

import java.time.Duration
import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LibraryOverviewTest {

    private fun entry(uuid: String, name: String, content: String = "x", tags: String = "", section: String = "s-1") =
        Entry(
            uuid = uuid, name = name, content = content, type = EntryType.SHELL, tags = tags,
            sectionUuid = section, createdAt = "", updatedAt = "",
        )

    private val library = Library(
        sections = listOf(
            Section("s-1", "Generale", 0, true),
            Section("s-2", "Git", 1, false),
            Section("s-3", "Rete", 2, false),
        ),
        entries = listOf(
            entry("1", "zeta", tags = "Disco, sistema"),
            entry("2", "alfa", tags = "disco", section = "s-3"),
            entry("3", "orfana", section = "sparita"),
        ),
    )

    @Test
    fun sectionCounts_countsOrphansInTheDefaultSection() {
        assertEquals(mapOf("s-1" to 2, "s-2" to 0, "s-3" to 1), LibraryOverview.sectionCounts(library))
    }

    @Test
    fun orderedSections_keepsPositionButMovesEmptySectionsLast() {
        assertEquals(listOf("Generale", "Rete", "Git"), LibraryOverview.orderedSections(library).map { it.name })
    }

    @Test
    fun knownTags_mergesCaseVariantsAndSortsThem() {
        assertEquals(listOf("Disco", "sistema"), LibraryOverview.knownTags(library))
    }

    @Test
    fun knownTags_emptyLibraryHasNoTags() {
        assertEquals(emptyList<String>(), LibraryOverview.knownTags(Library.EMPTY))
    }

    @Test
    fun pinnedFirst_movesTheJustAddedEntryToTheTop() {
        val sorted = LibraryFilter.apply(library, query = "", sectionUuid = null)
        assertEquals(listOf("zeta", "alfa", "orfana"), LibraryOverview.pinnedFirst(sorted, pinned = "1").map { it.name })
    }

    @Test
    fun pinnedFirst_withoutPinnedOrWithUnknownUuidKeepsOrder() {
        val sorted = LibraryFilter.apply(library, query = "", sectionUuid = null)
        assertEquals(sorted, LibraryOverview.pinnedFirst(sorted, pinned = null))
        assertEquals(sorted, LibraryOverview.pinnedFirst(sorted, pinned = "nessuna"))
    }

    @Test
    fun contentRepeatsName_trueWhenNameWasDerivedFromContent() {
        assertTrue(LibraryOverview.contentRepeatsName(entry("1", "docker ps -a", content = "docker ps -a\n")))
    }

    @Test
    fun contentRepeatsName_falseForADistinctName() {
        assertFalse(LibraryOverview.contentRepeatsName(entry("1", "Contenitori", content = "docker ps -a")))
    }

    @Test
    fun contentRepeatsName_falseWhenContentHasMoreLines() {
        assertFalse(LibraryOverview.contentRepeatsName(entry("1", "docker ps", content = "docker ps\ndocker images")))
    }

    @Test
    fun trimmedContent_dropsTrailingBlankLinesOnly() {
        assertEquals("  Riassumi:\n\nfine", LibraryOverview.trimmedContent("  Riassumi:\n\nfine\n\n\n"))
    }

    @Test
    fun ageOf_bucketsMinutesHoursAndDays() {
        val now = Instant.parse("2026-12-08T12:00:00Z")
        assertEquals(Age.JustNow, LibraryOverview.ageOf(now.minusSeconds(30), now))
        assertEquals(Age.Minutes(2), LibraryOverview.ageOf(now.minus(Duration.ofMinutes(2)), now))
        assertEquals(Age.Hours(3), LibraryOverview.ageOf(now.minus(Duration.ofMinutes(200)), now))
        assertEquals(Age.Days(2), LibraryOverview.ageOf(now.minus(Duration.ofHours(49)), now))
    }

    @Test
    fun ageOf_futureTimestampCountsAsJustNow() {
        val now = Instant.parse("2026-12-08T12:00:00Z")
        assertEquals(Age.JustNow, LibraryOverview.ageOf(now.plusSeconds(600), now))
    }

    @Test
    fun samples_areSixUnsyncableDemoEntriesInOneSection() {
        val demo = DemoLibrary.library
        assertEquals(6, demo.entries.size)
        assertEquals(1, demo.sections.size)
        assertTrue(demo.entries.all { it.sectionUuid == demo.sections.single().uuid })
        assertEquals(3, demo.entries.count { it.type == EntryType.PROMPT })
        assertEquals(3, demo.entries.count { it.type == EntryType.SHELL })
    }
}
