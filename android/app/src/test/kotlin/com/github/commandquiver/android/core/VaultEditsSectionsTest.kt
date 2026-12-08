package com.github.commandquiver.android.core

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class VaultEditsSectionsTest {

    private val oldStamp = "2026-12-01 09:00:00"
    private val nowStamp = "2026-12-08T10:00:00.000000+00:00"

    private fun section(uuid: String, name: String, position: Int, isDefault: Int = 0) = JSONObject()
        .put("uuid", uuid).put("name", name).put("icon", "folder").put("position", position)
        .put("is_default", isDefault).put("updated_at", oldStamp).put("future_field", "x")

    private fun entry(uuid: String, sectionUuid: String) = JSONObject()
        .put("uuid", uuid).put("name", "voce $uuid").put("content", "ls").put("type", "command")
        .put("tags", "").put("section_uuid", sectionUuid).put("created_at", oldStamp).put("updated_at", oldStamp)

    private fun state() = JSONObject().put("format_version", 1)
        .put("sections", JSONArray(listOf(section("s0", "Generale", 0, 1), section("s1", "Server", 3))))
        .put("entries", JSONArray(listOf(entry("e1", "s1"), entry("e2", "s0"))))
        .put("tombstones", JSONArray())

    private fun sectionOf(vault: JSONObject, uuid: String): JSONObject {
        val array = vault.getJSONArray("sections")
        return (0 until array.length()).map { array.getJSONObject(it) }.first { it.getString("uuid") == uuid }
    }

    @Test
    fun deleteSection_updatedAtInTheFuture_tombstoneStillWinsTheMerge() {
        val remote = state()
        sectionOf(remote, "s1").put("updated_at", "2027-01-01T00:00:00.000000+00:00")
        val deleted = VaultEdits.deleteSection(working = remote, uuid = "s1", now = nowStamp)

        val merged = SyncMerge.mergeStates(local = deleted, remote = remote, now = nowStamp, localZone = java.time.ZoneOffset.UTC)

        val names = (0 until merged.getJSONArray("sections").length()).map { merged.getJSONArray("sections").getJSONObject(it).getString("uuid") }
        assertEquals(listOf("s0"), names)
    }

    @Test
    fun createSection_appendsAtMaxPlusOneWithDesktopFields() {
        val base = state()
        val result = VaultEdits.createSection(working = base, uuid = "s9", name = "  Docker ", now = nowStamp)
        val created = sectionOf(result, "s9")
        assertEquals("Docker", created.getString("name"))
        assertEquals("folder", created.getString("icon"))
        assertEquals(4, created.getInt("position"))
        assertEquals(0, created.getInt("is_default"))
        assertEquals(nowStamp, created.getString("updated_at"))
        assertEquals(setOf("s9"), VaultEdits.changedUuids(base = base, working = result))
        assertEquals(2, base.getJSONArray("sections").length())
    }

    @Test
    fun createSection_blankName_throws() {
        try {
            VaultEdits.createSection(working = state(), uuid = "s9", name = "  ", now = nowStamp)
            fail("Expected IllegalArgumentException")
        } catch (_: IllegalArgumentException) {
        }
    }

    @Test
    fun renameSection_changesNameAndUpdatedAtKeepingUnknownFields() {
        val result = VaultEdits.renameSection(working = state(), uuid = "s1", name = " Rete ", now = nowStamp)
        val renamed = sectionOf(result, "s1")
        assertEquals("Rete", renamed.getString("name"))
        assertEquals(nowStamp, renamed.getString("updated_at"))
        assertEquals("x", renamed.getString("future_field"))
        assertEquals(3, renamed.getInt("position"))
        assertEquals("Generale", sectionOf(result, "s0").getString("name"))
    }

    @Test
    fun renameSection_clockBehindPrevious_staysMonotonic() {
        val future = "2027-01-01T00:00:00.000000+00:00"
        val working = state()
        sectionOf(working, "s1").put("updated_at", future)
        val result = VaultEdits.renameSection(working = working, uuid = "s1", name = "Rete", now = nowStamp)
        val updatedAt = Timestamps.parse(sectionOf(result, "s1").getString("updated_at"))
        assertTrue(updatedAt.isAfter(Timestamps.parse(future)))
    }

    @Test
    fun renameSection_unknownUuid_throws() {
        try {
            VaultEdits.renameSection(working = state(), uuid = "zz", name = "Rete", now = nowStamp)
            fail("Expected IllegalArgumentException")
        } catch (_: IllegalArgumentException) {
        }
    }

    @Test
    fun deleteSection_removesSectionAddsSectionTombstoneAndKeepsEntries() {
        val base = state()
        val result = VaultEdits.deleteSection(working = base, uuid = "s1", now = nowStamp)
        assertEquals(listOf("s0"), (0 until result.getJSONArray("sections").length()).map {
            result.getJSONArray("sections").getJSONObject(it).getString("uuid")
        })
        val tomb = result.getJSONArray("tombstones").getJSONObject(0)
        assertEquals("s1", tomb.getString("uuid"))
        assertEquals("section", tomb.getString("entity_type"))
        assertEquals(nowStamp, tomb.getString("deleted_at"))
        assertEquals(base.getJSONArray("entries").toString(), result.getJSONArray("entries").toString())
        assertTrue("s1" in VaultEdits.changedUuids(base = base, working = result))
    }

    @Test
    fun deleteSection_entriesOfDeletedSectionLandInDefault() {
        val result = VaultEdits.deleteSection(working = state(), uuid = "s1", now = nowStamp)
        val library = VaultCodec.parseLibrary(VaultCodec.encodeVault(result))
        val inDefault = LibraryFilter.apply(library = library, query = "", sectionUuid = "s0").map { it.uuid }
        assertEquals(setOf("e1", "e2"), inDefault.toSet())
    }

    @Test
    fun deleteSection_defaultSection_throws() {
        try {
            VaultEdits.deleteSection(working = state(), uuid = "s0", now = nowStamp)
            fail("Expected IllegalArgumentException")
        } catch (_: IllegalArgumentException) {
        }
    }

    @Test
    fun deleteSection_unknownUuid_throws() {
        try {
            VaultEdits.deleteSection(working = state(), uuid = "zz", now = nowStamp)
            fail("Expected IllegalArgumentException")
        } catch (_: IllegalArgumentException) {
        }
    }
}
