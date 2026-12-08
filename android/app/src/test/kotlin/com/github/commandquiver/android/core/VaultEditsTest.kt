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
}
