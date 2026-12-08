package com.github.commandquiver.android.core

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VaultCodecTest {

    private val remote = """
        {
          "format_version": 1,
          "last_modified": "2026-12-01T10:00:00+00:00",
          "sections": [
            {"uuid": "s-2", "name": "Shell", "icon": "folder", "position": 2, "is_default": 0,
             "updated_at": "2026-12-01 09:00:00"},
            {"uuid": "s-1", "name": "Generale", "icon": "folder", "position": 1, "is_default": 1,
             "updated_at": "2026-12-01 09:00:00"}
          ],
          "entries": [
            {"uuid": "e-1", "name": "Disco", "content": "df -h", "type": "shell", "tags": "sistema",
             "created_at": "2026-12-01 09:00:00", "updated_at": "2026-12-01 09:00:00", "section_uuid": "s-2"},
            {"uuid": "e-2", "name": "Cancellata", "content": "x", "type": "prompt", "tags": "",
             "created_at": "2026-12-01 09:00:00", "updated_at": "2026-12-01 09:00:00", "section_uuid": "s-1"}
          ],
          "tombstones": [
            {"uuid": "e-2", "entity_type": "entry", "deleted_at": "2026-12-02T10:00:00+00:00"}
          ],
          "future_field": {"kept": true}
        }
    """.trimIndent()

    private fun pending(uuid: String) = Entry(
        uuid = uuid,
        name = "Nuova",
        content = "echo ciao",
        type = EntryType.SHELL,
        tags = "telefono",
        sectionUuid = "s-1",
        createdAt = "2026-12-08T10:00:00.000000+00:00",
        updatedAt = "2026-12-08T10:00:00.000000+00:00",
    )

    @Test
    fun parseLibrary_sortsSectionsByPosition() {
        val library = VaultCodec.parseLibrary(remote)
        assertEquals(listOf("Generale", "Shell"), library.sections.map { it.name })
        assertTrue(library.sections.first().isDefault)
    }

    @Test
    fun parseLibrary_dropsEntriesWithNewerTombstone() {
        val library = VaultCodec.parseLibrary(remote)
        assertEquals(listOf("e-1"), library.entries.map { it.uuid })
        assertEquals(EntryType.SHELL, library.entries.single().type)
    }

    @Test
    fun parseLibrary_keepsEntryEditedAfterItsTombstone() {
        val edited = remote.replace(
            "\"deleted_at\": \"2026-12-02T10:00:00+00:00\"",
            "\"deleted_at\": \"2026-11-30T10:00:00+00:00\"",
        )
        val library = VaultCodec.parseLibrary(edited)
        assertEquals(listOf("e-1", "e-2"), library.entries.map { it.uuid })
    }

    @Test
    fun parseLibrary_equalTombstoneKeepsEntry() {
        // sync_merge.py:59 uses a strict comparison, so the entity wins a tie.
        val tied = remote.replace("2026-12-02T10:00:00+00:00", "2026-12-01 09:00:00")
        val library = VaultCodec.parseLibrary(tied)
        assertEquals(listOf("e-1", "e-2"), library.entries.map { it.uuid })
    }

    @Test
    fun parseLibrary_duplicateTombstonesUseLatestInEitherOrder() {
        val older = """{"uuid":"e-2","entity_type":"entry","deleted_at":"2026-11-30T10:00:00+00:00"}"""
        val newer = """{"uuid":"e-2","entity_type":"entry","deleted_at":"2026-12-02T10:00:00+00:00"}"""
        val original = """{"uuid": "e-2", "entity_type": "entry", "deleted_at": "2026-12-02T10:00:00+00:00"}"""
        for (tombstones in listOf("$older, $newer", "$newer, $older")) {
            val library = VaultCodec.parseLibrary(remote.replace(original, tombstones))
            assertEquals(listOf("e-1"), library.entries.map { it.uuid })
        }
    }

    @Test
    fun parseLibrary_dropsSectionWithNewerTombstoneAndKeepsOtherSection() {
        val tombstone = """{"uuid": "s-2", "entity_type": "section", "deleted_at": "2026-12-02T10:00:00+00:00"}"""
        val library = VaultCodec.parseLibrary(remote.replace("\"tombstones\": [", "\"tombstones\": [$tombstone,"))
        assertEquals(listOf("s-1"), library.sections.map { it.uuid })
    }

    @Test
    fun parseLibrary_booleanDefaultRecognizedAlongsideFalseAndZero() {
        val json = """{"format_version":1,"entries":[],"sections":[
            {"uuid":"true","is_default":true},
            {"uuid":"false","is_default":false},
            {"uuid":"zero","is_default":0}
        ]}"""
        val defaults = VaultCodec.parseLibrary(json).sections.associate { it.uuid to it.isDefault }
        assertEquals(mapOf("true" to true, "false" to false, "zero" to false), defaults)
    }

    @Test
    fun parseLibrary_unknownTypeFallsBackToPrompt() {
        val library = VaultCodec.parseLibrary(remote.replace("\"type\": \"shell\"", "\"type\": \"ruby\""))
        assertEquals(EntryType.PROMPT, library.entries.first().type)
    }

    @Test(expected = VaultFormatException::class)
    fun parseLibrary_invalidJsonRaises() {
        VaultCodec.parseLibrary("not json")
    }

    @Test(expected = VaultFormatException::class)
    fun parseLibrary_newerFormatVersionRaises() {
        VaultCodec.parseLibrary(remote.replace("\"format_version\": 1", "\"format_version\": 2"))
    }

    @Test(expected = VaultFormatException::class)
    fun parseLibrary_vaultWithoutEntriesRaises() {
        VaultCodec.parseLibrary("""{"format_version": 1, "sections": [], "tombstones": []}""")
    }

    @Test(expected = VaultFormatException::class)
    fun parseLibrary_entriesNotAnArrayRaises() {
        VaultCodec.parseLibrary("""{"format_version": 1, "entries": {"uuid": "x"}}""")
    }

    @Test(expected = VaultFormatException::class)
    fun parseLibrary_vaultWithoutFormatVersionRaises() {
        VaultCodec.parseLibrary("""{"entries": [], "sections": [], "tombstones": []}""")
    }

    @Test
    fun parseLibrary_emptyDesktopLibraryIsAccepted() {
        val library = VaultCodec.parseLibrary(
            """{"format_version": 1, "last_modified": "", "sections": [], "entries": [], "tombstones": []}""",
        )
        assertTrue(library.entries.isEmpty())
        assertTrue(library.sections.isEmpty())
    }

    @Test(expected = VaultFormatException::class)
    fun mergePending_remoteWithoutEntriesRaisesInsteadOfWritingIntoIt() {
        VaultCodec.mergePending(remoteJson = """{"format_version": 1, "other": 1}""", pending = listOf(pending("p-1")), now = "n")
    }

    @Test
    fun mergePending_appendsNewEntryAndPreservesUnknownFields() {
        val merged = JSONObject(VaultCodec.mergePending(remote, listOf(pending("p-1")), NOW))
        val uuids = (0 until merged.getJSONArray("entries").length())
            .map { merged.getJSONArray("entries").getJSONObject(it).getString("uuid") }
        assertEquals(listOf("e-1", "e-2", "p-1"), uuids)
        assertTrue(merged.getJSONObject("future_field").getBoolean("kept"))
        assertEquals(1, merged.getJSONArray("tombstones").length())
        assertEquals(NOW, merged.getString("last_modified"))
    }

    @Test
    fun mergePending_writesEveryFieldThePcReads() {
        val merged = JSONObject(VaultCodec.mergePending(remote, listOf(pending("p-1")), NOW))
        val entry = merged.getJSONArray("entries").getJSONObject(2)
        assertEquals("Nuova", entry.getString("name"))
        assertEquals("echo ciao", entry.getString("content"))
        assertEquals("shell", entry.getString("type"))
        assertEquals("telefono", entry.getString("tags"))
        assertEquals("s-1", entry.getString("section_uuid"))
        assertEquals("2026-12-08T10:00:00.000000+00:00", entry.getString("created_at"))
        assertEquals("2026-12-08T10:00:00.000000+00:00", entry.getString("updated_at"))
    }

    @Test
    fun mergePending_isIdempotentWhenEntryAlreadyPushed() {
        val once = VaultCodec.mergePending(remote, listOf(pending("p-1")), NOW)
        val twice = JSONObject(VaultCodec.mergePending(once, listOf(pending("p-1")), NOW))
        assertEquals(3, twice.getJSONArray("entries").length())
    }

    @Test
    fun mergePending_skipsEntryAlreadyDeletedOnPc() {
        val withTombstone = remote.replace("\"uuid\": \"e-2\", \"entity_type\"", "\"uuid\": \"p-1\", \"entity_type\"")
        val merged = JSONObject(VaultCodec.mergePending(withTombstone, listOf(pending("p-1")), NOW))
        val uuids = (0 until merged.getJSONArray("entries").length())
            .map { merged.getJSONArray("entries").getJSONObject(it).getString("uuid") }
        assertFalse("p-1" in uuids)
    }

    @Test
    fun mergePending_createsFirstVaultWhenRemoteMissing() {
        val merged = JSONObject(VaultCodec.mergePending(null, listOf(pending("p-1")), NOW))
        assertEquals(1, merged.getInt("format_version"))
        assertEquals(0, merged.getJSONArray("sections").length())
        assertEquals(1, merged.getJSONArray("entries").length())
        assertEquals(0, merged.getJSONArray("tombstones").length())
    }

    @Test
    fun pendingRoundTrip_keepsAllFields() {
        val entries = listOf(pending("p-1"), pending("p-2").copy(type = EntryType.PROMPT, tags = ""))
        assertEquals(entries, VaultCodec.decodeEntries(VaultCodec.encodeEntries(entries)))
    }

    @Test(expected = VaultFormatException::class)
    fun mergePending_remoteEntryWithoutUuidRaisesFormatError() {
        VaultCodec.mergePending(remote.replace("\"uuid\": \"e-1\", ", ""), listOf(pending("p-1")), NOW)
    }

    private companion object {
        const val NOW = "2026-12-08T11:00:00.000000+00:00"
    }
}
