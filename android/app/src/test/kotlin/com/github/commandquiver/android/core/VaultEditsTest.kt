package com.github.commandquiver.android.core

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class VaultEditsTest {

    private fun entry(uuid: String, name: String = "voce", updatedAt: String = "2026-12-01T10:00:00+00:00") =
        JSONObject().put("uuid", uuid).put("name", name).put("updated_at", updatedAt)

    private fun section(uuid: String, icon: String = "folder") =
        JSONObject().put("uuid", uuid).put("name", "sezione").put("icon", icon)
            .put("updated_at", "2026-12-01T10:00:00+00:00")

    private fun tombstone(uuid: String) = JSONObject().put("uuid", uuid).put("deleted_at", "2026-12-02T10:00:00+00:00")

    private fun state(
        sections: List<JSONObject> = emptyList(),
        entries: List<JSONObject> = emptyList(),
        tombstones: List<JSONObject> = emptyList(),
    ) = JSONObject()
        .put("format_version", 1)
        .put("sections", JSONArray(sections))
        .put("entries", JSONArray(entries))
        .put("tombstones", JSONArray(tombstones))

    // changedUuids

    @Test
    fun changedUuids_identicalStates_isEmpty() {
        val base = state(sections = listOf(section("s1")), entries = listOf(entry("e1")))
        val working = state(sections = listOf(section("s1")), entries = listOf(entry("e1")))
        assertEquals(emptySet<String>(), VaultEdits.changedUuids(base = base, working = working))
    }

    @Test
    fun changedUuids_keyOrderDifferentButSameContent_isNotAChange() {
        val reordered = JSONObject().put("updated_at", "2026-12-01T10:00:00+00:00").put("name", "voce").put("uuid", "e1")
        val base = state(entries = listOf(entry("e1")))
        assertEquals(emptySet<String>(), VaultEdits.changedUuids(base = base, working = state(entries = listOf(reordered))))
    }

    @Test
    fun changedUuids_modifiedNewAndTombstonedAreReported() {
        val base = state(
            sections = listOf(section("s1")),
            entries = listOf(entry("e1"), entry("e2"), entry("e3")),
        )
        val working = state(
            sections = listOf(section("s1", icon = "star")),
            entries = listOf(entry("e1", name = "rinominata"), entry("e2"), entry("e4")),
            tombstones = listOf(tombstone("e3")),
        )
        assertEquals(setOf("s1", "e1", "e4", "e3"), VaultEdits.changedUuids(base = base, working = working))
    }

    @Test
    fun changedUuids_tombstoneAlreadyInBase_isNotAChange() {
        val base = state(tombstones = listOf(tombstone("e9")))
        val working = state(tombstones = listOf(tombstone("e9")))
        assertEquals(emptySet<String>(), VaultEdits.changedUuids(base = base, working = working))
    }

    @Test
    fun changedUuids_entityMissingFromWorkingWithoutTombstone_isNotReported() {
        val base = state(entries = listOf(entry("e1")))
        assertEquals(emptySet<String>(), VaultEdits.changedUuids(base = base, working = state()))
    }

    // checkNoSilentLoss

    @Test
    fun checkNoSilentLoss_everythingKeptOrAdded_passes() {
        val remote = state(sections = listOf(section("s1")), entries = listOf(entry("e1")))
        val merged = state(sections = listOf(section("s1")), entries = listOf(entry("e1"), entry("e2")))
        VaultEdits.checkNoSilentLoss(remote = remote, merged = merged)
    }

    @Test
    fun checkNoSilentLoss_entryRemovedWithoutTombstone_throws() {
        val remote = state(entries = listOf(entry("e1"), entry("e2")))
        val merged = state(entries = listOf(entry("e1")))
        try {
            VaultEdits.checkNoSilentLoss(remote = remote, merged = merged)
            fail("Expected VaultFormatException")
        } catch (err: VaultFormatException) {
            assertTrue(err.message!!.contains("e2"))
        }
    }

    @Test
    fun checkNoSilentLoss_sectionRemovedWithoutTombstone_throws() {
        val remote = state(sections = listOf(section("s1")))
        try {
            VaultEdits.checkNoSilentLoss(remote = remote, merged = state())
            fail("Expected VaultFormatException")
        } catch (err: VaultFormatException) {
            assertTrue(err.message!!.contains("s1"))
        }
    }

    @Test
    fun checkNoSilentLoss_entryRemovedWithTombstone_passes() {
        val remote = state(entries = listOf(entry("e1"), entry("e2")))
        val merged = state(entries = listOf(entry("e1")), tombstones = listOf(tombstone("e2")))
        VaultEdits.checkNoSilentLoss(remote = remote, merged = merged)
    }

    @Test
    fun checkNoSilentLoss_removalAlreadyDecidedByRemoteTombstone_passes() {
        // Il merge toglie le tombstone scadute: se il vault remoto la conteneva già, la perdita non è nostra
        val remote = state(entries = listOf(entry("e1")), tombstones = listOf(tombstone("e1")))
        VaultEdits.checkNoSilentLoss(remote = remote, merged = state())
    }

    // updateEntry / deleteEntry

    private val oldStamp = "2026-12-01T10:00:00.000000+00:00"
    private val nowStamp = "2026-12-08T10:00:00.000000+00:00"

    private fun fullEntry(uuid: String = "e1", updatedAt: String = oldStamp) = JSONObject()
        .put("uuid", uuid).put("name", "Disco").put("content", "df -h").put("type", "shell")
        .put("tags", "x").put("created_at", oldStamp).put("updated_at", updatedAt)
        .put("section_uuid", "s1").put("icon", "unknown-field")

    private fun draft(content: String = "du -sh", name: String = "Spazio", tags: String = " a, A ,b ") =
        EntryDraft(name = name, content = content, type = EntryType.PROMPT, tags = tags, sectionUuid = "s2")

    private fun entryOf(working: JSONObject, uuid: String): JSONObject =
        working.getJSONArray("entries").let { a -> (0 until a.length()).map { a.getJSONObject(it) }.first { it.getString("uuid") == uuid } }

    @Test
    fun updateEntry_normalEdit_replacesFieldsKeepsIdentityAndBumpsUpdatedAt() {
        val working = state(entries = listOf(fullEntry()))
        val result = VaultEdits.updateEntry(working = working, uuid = "e1", draft = draft(), now = nowStamp)
        val e = entryOf(result, "e1")
        assertEquals("du -sh", e.getString("content"))
        assertEquals("Spazio", e.getString("name"))
        assertEquals("prompt", e.getString("type"))
        assertEquals("a, b", e.getString("tags"))
        assertEquals("s2", e.getString("section_uuid"))
        assertEquals(oldStamp, e.getString("created_at"))
        assertEquals(nowStamp, e.getString("updated_at"))
    }

    @Test
    fun updateEntry_doesNotMutateArgument() {
        val working = state(entries = listOf(fullEntry()))
        VaultEdits.updateEntry(working = working, uuid = "e1", draft = draft(), now = nowStamp)
        assertEquals("df -h", entryOf(working, "e1").getString("content"))
    }

    @Test
    fun updateEntry_blankName_fallsBackToContent() {
        val result = VaultEdits.updateEntry(
            working = state(entries = listOf(fullEntry())), uuid = "e1", draft = draft(name = "  "), now = nowStamp,
        )
        assertEquals(Presentation.nameFromContent("du -sh"), entryOf(result, "e1").getString("name"))
    }

    @Test
    fun updateEntry_clockBehindOldUpdatedAt_usesOldPlusOneMillisecond() {
        val future = "2027-01-01T00:00:00.000000+00:00"
        val result = VaultEdits.updateEntry(
            working = state(entries = listOf(fullEntry(updatedAt = future))), uuid = "e1", draft = draft(), now = nowStamp,
        )
        assertEquals("2027-01-01T00:00:00.001000+00:00", entryOf(result, "e1").getString("updated_at"))
    }

    @Test
    fun updateEntry_unknownField_isKept() {
        val result = VaultEdits.updateEntry(
            working = state(entries = listOf(fullEntry())), uuid = "e1", draft = draft(), now = nowStamp,
        )
        assertEquals("unknown-field", entryOf(result, "e1").getString("icon"))
    }

    @Test
    fun updateEntry_otherEntriesUntouched() {
        val result = VaultEdits.updateEntry(
            working = state(entries = listOf(fullEntry("e1"), fullEntry("e2"))), uuid = "e1", draft = draft(), now = nowStamp,
        )
        assertEquals("df -h", entryOf(result, "e2").getString("content"))
        assertEquals(oldStamp, entryOf(result, "e2").getString("updated_at"))
    }

    @Test
    fun updateEntry_unknownUuid_throws() {
        try {
            VaultEdits.updateEntry(working = state(entries = listOf(fullEntry())), uuid = "zz", draft = draft(), now = nowStamp)
            fail("Expected IllegalArgumentException")
        } catch (err: IllegalArgumentException) {
            assertTrue(err.message!!.contains("zz"))
        }
    }

    @Test
    fun updateEntry_blankContent_throws() {
        try {
            VaultEdits.updateEntry(working = state(entries = listOf(fullEntry())), uuid = "e1", draft = draft(content = "  "), now = nowStamp)
            fail("Expected IllegalArgumentException")
        } catch (_: IllegalArgumentException) {
        }
    }

    @Test
    fun deleteEntry_removesEntryAddsTombstoneAndIsReportedAsChange() {
        val base = state(entries = listOf(fullEntry("e1"), fullEntry("e2")))
        val result = VaultEdits.deleteEntry(working = base, uuid = "e1", now = nowStamp)
        val library = VaultCodec.parseLibrary(VaultCodec.encodeVault(result))
        assertEquals(listOf("e2"), library.entries.map { it.uuid })
        val tomb = result.getJSONArray("tombstones").getJSONObject(0)
        assertEquals("e1", tomb.getString("uuid"))
        assertEquals("entry", tomb.getString("entity_type"))
        assertEquals(nowStamp, tomb.getString("deleted_at"))
        assertTrue("e1" in VaultEdits.changedUuids(base = base, working = result))
        assertEquals(2, base.getJSONArray("entries").length())
    }

    @Test
    fun deleteEntry_updatedAtInTheFuture_tombstoneStillWinsTheMerge() {
        val future = "2027-01-01T00:00:00.000000+00:00"
        val remote = state(entries = listOf(fullEntry(updatedAt = future)))
        val deleted = VaultEdits.deleteEntry(working = remote, uuid = "e1", now = nowStamp)

        val merged = SyncMerge.mergeStates(local = deleted, remote = remote, now = nowStamp, localZone = java.time.ZoneOffset.UTC)

        assertEquals(0, merged.getJSONArray("entries").length())
        assertEquals("2027-01-01T00:00:00.001000+00:00", merged.getJSONArray("tombstones").getJSONObject(0).getString("deleted_at"))
    }

    @Test
    fun deleteEntry_unknownUuid_throws() {
        try {
            VaultEdits.deleteEntry(working = state(entries = listOf(fullEntry())), uuid = "zz", now = nowStamp)
            fail("Expected IllegalArgumentException")
        } catch (_: IllegalArgumentException) {
        }
    }

    @Test
    fun deleteEntry_replacesOlderTombstoneOfSameUuid() {
        val working = state(entries = listOf(fullEntry("e1")), tombstones = listOf(tombstone("e1")))
        val result = VaultEdits.deleteEntry(working = working, uuid = "e1", now = nowStamp)
        assertEquals(1, result.getJSONArray("tombstones").length())
        assertEquals(nowStamp, result.getJSONArray("tombstones").getJSONObject(0).getString("deleted_at"))
    }
}
