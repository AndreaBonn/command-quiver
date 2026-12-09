package com.github.commandquiver.android.core

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class VaultEditsAdoptionTest {

    private val oldStamp = "2026-12-01 09:00:00"
    private val nowStamp = "2026-12-08T10:00:00.000000+00:00"

    private fun section(uuid: String, name: String, position: Int, isDefault: Int = 0) = JSONObject()
        .put("uuid", uuid).put("name", name).put("icon", "folder").put("position", position)
        .put("is_default", isDefault).put("updated_at", oldStamp)

    private fun entry(uuid: String, sectionUuid: String, updatedAt: String = oldStamp) = JSONObject()
        .put("uuid", uuid).put("name", "voce $uuid").put("content", "ls").put("type", "shell")
        .put("tags", "").put("section_uuid", sectionUuid).put("created_at", oldStamp).put("updated_at", updatedAt)

    private fun vault(sections: List<JSONObject>, entries: List<JSONObject> = emptyList()) = JSONObject()
        .put("format_version", 1).put("sections", JSONArray(sections)).put("entries", JSONArray(entries))
        .put("tombstones", JSONArray())

    private val general = section("s0", "Generale", 0, 1)

    private fun names(state: JSONObject) = (0 until state.getJSONArray("sections").length())
        .map { state.getJSONArray("sections").getJSONObject(it).getString("name") }

    private fun entryOf(state: JSONObject, uuid: String): JSONObject = (0 until state.getJSONArray("entries").length())
        .map { state.getJSONArray("entries").getJSONObject(it) }.first { it.getString("uuid") == uuid }

    @Test
    fun adopt_sameNameOnRemote_dropsLocalSectionAndMovesItsEntries() {
        val base = vault(listOf(general))
        val working = vault(listOf(general, section("phone-1", "Server", 1)), listOf(entry("e1", "phone-1")))
        val remote = vault(listOf(general, section("pc-9", "Server", 1)), listOf(entry("pc-e", "pc-9")))

        val adopted = VaultEdits.adoptSameNameSections(base = base, working = working, remote = remote, now = nowStamp)

        assertEquals(listOf("Generale"), names(adopted))
        assertEquals("pc-9", entryOf(adopted, "e1").getString("section_uuid"))
        assertEquals(nowStamp, entryOf(adopted, "e1").getString("updated_at"))
        assertTrue("e1" in VaultEdits.changedUuids(base = base, working = adopted))
        // Gli argomenti non si mutano
        assertEquals("phone-1", entryOf(working, "e1").getString("section_uuid"))
    }

    @Test
    fun adopt_afterMerge_leavesASingleServerWithBothDevicesEntries() {
        val base = vault(listOf(general))
        val working = vault(listOf(general, section("phone-1", "Server", 1)), listOf(entry("e1", "phone-1")))
        val remote = vault(listOf(general, section("pc-9", "Server", 1)), listOf(entry("pc-e", "pc-9")))

        val adopted = VaultEdits.adoptSameNameSections(base = base, working = working, remote = remote, now = nowStamp)
        val merged = SyncMerge.mergeStates(local = adopted, remote = remote, now = nowStamp, localZone = java.time.ZoneOffset.UTC)

        assertEquals(listOf("Generale", "Server"), names(merged).sorted())
        assertEquals("pc-9", entryOf(merged, "e1").getString("section_uuid"))
        assertEquals("pc-9", entryOf(merged, "pc-e").getString("section_uuid"))
    }

    @Test
    fun adopt_caseInsensitiveName_isAdopted() {
        val base = vault(listOf(general))
        val working = vault(listOf(general, section("phone-1", "SERVER", 1)), listOf(entry("e1", "phone-1")))
        val remote = vault(listOf(general, section("pc-9", "server", 1)))

        val adopted = VaultEdits.adoptSameNameSections(base = base, working = working, remote = remote, now = nowStamp)

        assertEquals(listOf("Generale"), names(adopted))
        assertEquals("pc-9", entryOf(adopted, "e1").getString("section_uuid"))
    }

    @Test
    fun adopt_differentName_changesNothing() {
        val base = vault(listOf(general))
        val working = vault(listOf(general, section("phone-1", "Docker", 1)), listOf(entry("e1", "phone-1")))
        val remote = vault(listOf(general, section("pc-9", "Server", 1)))

        val adopted = VaultEdits.adoptSameNameSections(base = base, working = working, remote = remote, now = nowStamp)

        assertEquals(listOf("Generale", "Docker"), names(adopted))
        assertEquals("phone-1", entryOf(adopted, "e1").getString("section_uuid"))
        assertEquals(oldStamp, entryOf(adopted, "e1").getString("updated_at"))
    }

    @Test
    fun adopt_sectionAlreadyInBaseRenamedToARemoteName_isNotTouched() {
        val base = vault(listOf(general, section("s1", "Vecchia", 1)))
        val working = vault(listOf(general, section("s1", "Server", 1)))
        val remote = vault(listOf(general, section("s1", "Vecchia", 1), section("pc-9", "Server", 2)))

        val adopted = VaultEdits.adoptSameNameSections(base = base, working = working, remote = remote, now = nowStamp)

        assertEquals(listOf("Generale", "Server"), names(adopted))
        assertEquals("s1", adopted.getJSONArray("sections").getJSONObject(1).getString("uuid"))
    }

    @Test
    fun adopt_sameUuidOnRemote_isNotAnAdoption() {
        val base = vault(listOf(general))
        val created = section("phone-1", "Server", 1)
        val working = vault(listOf(general, created), listOf(entry("e1", "phone-1")))
        // Un giro interrotto ha già inviato la sezione: stesso uuid sul remoto
        val remote = vault(listOf(general, created))

        val adopted = VaultEdits.adoptSameNameSections(base = base, working = working, remote = remote, now = nowStamp)

        assertEquals(listOf("Generale", "Server"), names(adopted))
        assertEquals("phone-1", entryOf(adopted, "e1").getString("section_uuid"))
    }

    @Test
    fun adopt_updatedAtIsMonotonicWhenTheEntryIsInTheFuture() {
        val base = vault(listOf(general))
        val future = "2027-01-01T00:00:00.000000+00:00"
        val working = vault(listOf(general, section("phone-1", "Server", 1)), listOf(entry("e1", "phone-1", future)))
        val remote = vault(listOf(general, section("pc-9", "Server", 1)))

        val adopted = VaultEdits.adoptSameNameSections(base = base, working = working, remote = remote, now = nowStamp)

        val stamp = Timestamps.parse(entryOf(adopted, "e1").getString("updated_at"))
        assertTrue(stamp.isAfter(Timestamps.parse(future)))
    }

    @Test
    fun adopt_remoteTwinDeletedLocally_isNotAdoptedAndTheNewSectionSurvivesTheMerge() {
        // "Foo" (R) è nella base e sul remoto; sul telefono la elimino e la ricreo con un uuid nuovo (P)
        val foo = section("R", "Foo", 1)
        val base = vault(listOf(general, foo))
        val remote = vault(listOf(general, foo))
        var working = VaultEdits.deleteSection(working = base, uuid = "R", now = nowStamp)
        working = VaultEdits.createSection(working = working, uuid = "P", name = "Foo", now = nowStamp)
        working.getJSONArray("entries").put(entry("e1", "P"))

        val adopted = VaultEdits.adoptSameNameSections(base = base, working = working, remote = remote, now = nowStamp)
        val merged = SyncMerge.mergeStates(local = adopted, remote = remote, now = nowStamp, localZone = java.time.ZoneOffset.UTC)

        assertEquals("P", entryOf(adopted, "e1").getString("section_uuid"))
        assertEquals(listOf("Foo", "Generale"), names(merged).sorted())
        assertEquals("P", entryOf(merged, "e1").getString("section_uuid"))
    }
}
