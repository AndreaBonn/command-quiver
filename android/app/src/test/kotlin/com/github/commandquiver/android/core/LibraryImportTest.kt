package com.github.commandquiver.android.core

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Test

class LibraryImportTest {

    private val nowStamp = "2026-12-08T10:00:00.000000+00:00"
    private val oldStamp = "2026-12-01 09:00:00"

    private fun working() = JSONObject().put("format_version", 1)
        .put(
            "sections",
            JSONArray().put(
                JSONObject().put("uuid", "s0").put("name", "Generale").put("icon", "folder")
                    .put("position", 0).put("is_default", 1).put("updated_at", oldStamp),
            ).put(
                JSONObject().put("uuid", "s1").put("name", "Git").put("icon", "folder")
                    .put("position", 1).put("is_default", 0).put("updated_at", oldStamp),
            ),
        )
        .put("entries", JSONArray())
        .put("tombstones", JSONArray())

    private fun item(name: String, section: String, type: EntryType = EntryType.PROMPT) =
        ImportedEntry(name = name, content = "contenuto $name", type = type, tags = "a,b", sectionName = section)

    private fun counter(): () -> String {
        var next = 0
        return { "new-${++next}" }
    }

    private fun apply(state: JSONObject, items: List<ImportedEntry>) =
        LibraryImport.apply(working = state, items = items, newUuid = counter(), now = nowStamp)

    private fun names(state: JSONObject, category: String): List<String> =
        (0 until state.getJSONArray(category).length()).map { state.getJSONArray(category).getJSONObject(it).getString("name") }

    @Test
    fun apply_newSectionName_createsSectionOnceAndFillsEntries() {
        val result = apply(working(), listOf(item("a", "Docker"), item("b", "Docker"), item("c", "Docker", EntryType.SHELL)))

        assertEquals(3, result.imported)
        assertEquals(listOf("Generale", "Git", "Docker"), names(result.state, "sections"))
        val docker = result.state.getJSONArray("sections").getJSONObject(2)
        assertEquals(2, docker.getInt("position"))
        assertEquals(0, docker.getInt("is_default"))
        val entries = result.state.getJSONArray("entries")
        assertEquals(listOf("new-2", "new-3", "new-4"), (0 until 3).map { entries.getJSONObject(it).getString("uuid") })
        assertEquals(setOf(docker.getString("uuid")), (0 until 3).map { entries.getJSONObject(it).getString("section_uuid") }.toSet())
        assertEquals("shell", entries.getJSONObject(2).getString("type"))
        assertEquals(nowStamp, entries.getJSONObject(0).getString("created_at"))
        assertEquals(nowStamp, entries.getJSONObject(0).getString("updated_at"))
        assertEquals("a,b", entries.getJSONObject(0).getString("tags"))
    }

    @Test
    fun apply_existingSectionWithDifferentCase_reusesIt() {
        val result = apply(working(), listOf(item("a", "GIT"), item("b", "git")))

        assertEquals(2, result.imported)
        assertEquals(listOf("Generale", "Git"), names(result.state, "sections"))
        val entries = result.state.getJSONArray("entries")
        assertEquals("s1", entries.getJSONObject(0).getString("section_uuid"))
        assertEquals("s1", entries.getJSONObject(1).getString("section_uuid"))
    }

    @Test
    fun apply_sameNewNameWithDifferentCase_createsOneSection() {
        val result = apply(working(), listOf(item("a", "Docker"), item("b", "DOCKER")))

        assertEquals(listOf("Generale", "Git", "Docker"), names(result.state, "sections"))
    }

    @Test
    fun apply_doesNotMutateArgument() {
        val original = working()
        val before = original.toString()
        apply(original, listOf(item("a", "Docker")))
        assertEquals(before, original.toString())
    }

    @Test
    fun apply_emptyList_returnsZeroAndSameContent() {
        val original = working()
        val result = apply(original, emptyList())
        assertEquals(0, result.imported)
        assertEquals(original.toString(), result.state.toString())
    }

    @Test
    fun apply_overTheLimit_importsTheFirstMaxEntriesLikeTheDesktop() {
        val items = (1..LibraryImport.MAX_IMPORT_ENTRIES + 5).map { item("v$it", "Git") }
        val result = apply(working(), items)

        assertEquals(LibraryImport.MAX_IMPORT_ENTRIES, result.imported)
        val entries = result.state.getJSONArray("entries")
        assertEquals(LibraryImport.MAX_IMPORT_ENTRIES, entries.length())
        assertEquals("v10000", entries.getJSONObject(LibraryImport.MAX_IMPORT_ENTRIES - 1).getString("name"))
    }
}
