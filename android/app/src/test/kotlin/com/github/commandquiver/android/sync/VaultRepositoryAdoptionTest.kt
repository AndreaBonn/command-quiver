package com.github.commandquiver.android.sync

import com.github.commandquiver.android.core.VaultCodec
import java.io.File
import java.nio.file.Files
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** R12: una sezione creata offline con un nome già sul remoto si fonde con quella, senza doppioni. */
class VaultRepositoryAdoptionTest {

    private val github = FakeGitHub()
    private val dir: File = Files.createTempDirectory("cq-adopt").toFile()

    private fun repository() = VaultRepository(
        store = FileStore(dir),
        connect = { GitHubClient(baseUrl = github.baseUrl, token = FakeGitHub.TOKEN) },
        target = { FakeGitHub.TARGET },
        now = { "2026-12-08T10:00:00.000000+00:00" },
        newUuid = { "phone-1" },
    )

    private val pcVault = """
        {"format_version": 1, "last_modified": "",
         "sections": [{"uuid": "s-1", "name": "Generale", "icon": "folder", "position": 1, "is_default": 1,
                       "updated_at": "2026-12-01 09:00:00"}],
         "entries": [{"uuid": "pc-1", "name": "Disco", "content": "df -h", "type": "shell", "tags": "",
                      "created_at": "2026-12-01 09:00:00", "updated_at": "2026-12-01 09:00:00",
                      "section_uuid": "s-1"}],
         "tombstones": []}
    """.trimIndent()

    @After
    fun tearDown() {
        github.close()
        dir.deleteRecursively()
    }

    private fun section(uuid: String, name: String) = JSONObject()
        .put("uuid", uuid).put("name", name).put("icon", "folder").put("position", 2)
        .put("is_default", 0).put("updated_at", "2026-12-07 10:00:00")

    /** Il working del telefono: la base più una sezione creata offline, con o senza una voce dentro. */
    private fun phoneWorking(sectionName: String, withEntry: Boolean): String {
        val state = JSONObject(pcVault)
        state.getJSONArray("sections").put(section(uuid = "phone-s", name = sectionName))
        if (withEntry) {
            state.getJSONArray("entries").put(
                JSONObject().put("uuid", "phone-e").put("name", "Log").put("content", "tail").put("type", "shell")
                    .put("tags", "").put("section_uuid", "phone-s")
                    .put("created_at", "2026-12-08 09:00:00").put("updated_at", "2026-12-08 09:00:00"),
            )
        }
        return VaultCodec.encodeVault(state)
    }

    private fun pcVaultWithServer(): String {
        val state = JSONObject(pcVault)
        state.getJSONArray("sections").put(section(uuid = "pc-server", name = "Server"))
        return state.toString()
    }

    private fun remoteState() = JSONObject(github.files.getValue("vault.json"))

    private fun remoteSectionNames(): List<String> {
        val sections = remoteState().getJSONArray("sections")
        return (0 until sections.length()).map { sections.getJSONObject(it).getString("name") }
    }

    private fun remoteEntrySection(uuid: String): String {
        val entries = remoteState().getJSONArray("entries")
        return (0 until entries.length()).map { entries.getJSONObject(it) }
            .first { it.getString("uuid") == uuid }.getString("section_uuid")
    }

    private fun syncedBaseThenOfflineWorking(sectionName: String, withEntry: Boolean, remote: String): VaultRepository {
        github.write("vault.json", pcVault)
        repository().sync()
        FileStore(dir).writeWorking(phoneWorking(sectionName = sectionName, withEntry = withEntry))
        github.write("vault.json", remote)
        return repository()
    }

    @Test
    fun sync_sectionCreatedOfflineWithAnExistingRemoteName_isAdoptedNotDuplicated() {
        val repo = syncedBaseThenOfflineWorking(sectionName = "Server", withEntry = true, remote = pcVaultWithServer())

        repo.sync()

        assertEquals(listOf("Generale", "Server"), remoteSectionNames())
        assertEquals("pc-server", remoteEntrySection("phone-e"))
        assertEquals(listOf("Generale", "Server"), repo.library().sections.map { it.name })
        assertEquals("pc-server", repo.library().entries.first { it.uuid == "phone-e" }.sectionUuid)
        assertTrue(repo.pendingUuids().isEmpty())
    }

    @Test
    fun sync_emptySectionCreatedOfflineWithAnExistingRemoteName_leavesNoDuplicateLocally() {
        val repo = syncedBaseThenOfflineWorking(sectionName = "server", withEntry = false, remote = pcVaultWithServer())

        repo.sync()

        assertEquals(listOf("Generale", "Server"), repo.library().sections.map { it.name })
        assertEquals(0, github.putCount)
    }

    @Test
    fun sync_sectionCreatedOfflineWithADifferentName_staysAndIsPushed() {
        val repo = syncedBaseThenOfflineWorking(sectionName = "Docker", withEntry = true, remote = pcVaultWithServer())

        repo.sync()

        assertEquals(listOf("Generale", "Server", "Docker"), remoteSectionNames())
        assertEquals("phone-s", remoteEntrySection("phone-e"))
    }
}
