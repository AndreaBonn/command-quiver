package com.github.commandquiver.android.sync

import com.github.commandquiver.android.core.EntryDraft
import com.github.commandquiver.android.core.EntryType
import com.github.commandquiver.android.core.VaultCodec
import java.io.File
import java.nio.file.Files
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class VaultRepositoryTest {

    private val github = FakeGitHub()
    private val dir: File = Files.createTempDirectory("cq-repo").toFile()
    private val uuidCounter = java.util.concurrent.atomic.AtomicInteger()
    private var online = true

    private fun repository(store: File = dir) = VaultRepository(
        store = FileStore(store),
        connect = {
            if (online) GitHubClient(baseUrl = github.baseUrl, token = FakeGitHub.TOKEN) else null
        },
        target = { FakeGitHub.TARGET },
        now = { "2026-12-08T10:00:00.000000+00:00" },
        newUuid = { "phone-${uuidCounter.incrementAndGet()}" },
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

    private fun draft(content: String = "echo ciao", name: String = "Saluto") =
        EntryDraft(name = name, content = content, type = EntryType.SHELL, tags = " a, A ,b ", sectionUuid = "s-1")

    private fun remoteUuids(): List<String> {
        val entries = JSONObject(github.files.getValue("vault.json")).getJSONArray("entries")
        return (0 until entries.length()).map { entries.getJSONObject(it).getString("uuid") }
    }

    private companion object {
        const val ENTRIES_PER_THREAD = 25
    }

    @After
    fun tearDown() {
        github.close()
        dir.deleteRecursively()
    }

    @Test
    fun sync_pullsPcEntriesIntoCacheWithoutWriting() {
        github.write("vault.json", pcVault)
        val outcome = repository().sync()
        assertEquals(0, outcome.pushed)
        assertEquals(0, github.putCount)
        // Una seconda istanza sullo stesso store vede la copia locale anche senza rete
        online = false
        assertEquals(listOf("pc-1"), repository().library().entries.map { it.uuid })
    }

    @Test
    fun addEntry_isVisibleAtOnceAndMarkedPending() {
        github.write("vault.json", pcVault)
        val repo = repository().also { it.sync() }
        val entry = repo.addEntry(draft())
        assertEquals(listOf("pc-1", entry.uuid), repo.library().entries.map { it.uuid })
        assertEquals(setOf(entry.uuid), repo.pendingUuids())
        assertEquals("a, b", entry.tags)
        assertEquals("2026-12-08T10:00:00.000000+00:00", entry.createdAt)
    }

    @Test
    fun addEntry_blankNameUsesFirstContentLine() {
        val entry = repository().addEntry(draft(name = "  ", content = "\n git status \n ls"))
        assertEquals("git status", entry.name)
    }

    @Test(expected = IllegalArgumentException::class)
    fun addEntry_blankContentIsRejected() {
        repository().addEntry(draft(content = " \n "))
    }

    @Test
    fun sync_pushesPendingEntryAndClearsQueue() {
        github.write("vault.json", pcVault)
        val repo = repository()
        val entry = repo.addEntry(draft())
        val outcome = repo.sync()
        assertEquals(1, outcome.pushed)
        assertEquals(listOf("pc-1", entry.uuid), remoteUuids())
        assertTrue(repo.pendingUuids().isEmpty())
        assertEquals(listOf("pc-1", entry.uuid), repo.library().entries.map { it.uuid })
    }

    @Test
    fun sync_createsVaultWhenRepoHasNoFileYet() {
        val repo = repository()
        val entry = repo.addEntry(draft())
        repo.sync()
        assertEquals(listOf(entry.uuid), remoteUuids())
    }

    @Test
    fun sync_emptyQueueOnMissingOrInaccessibleRepoFailsWithNotFound() {
        github.repoExists = false
        try {
            repository().sync()
            fail("un repo inesistente o inaccessibile non è un sync riuscito")
        } catch (err: GitHubException) {
            assertEquals(GitHubErrorKind.NOT_FOUND, err.kind)
        }
    }

    @Test
    fun sync_emptyQueueOnExistingRepoWithoutVaultSucceeds() {
        val outcome = repository().sync()

        assertEquals(0, outcome.pushed)
        assertEquals(0, github.putCount)
    }

    @Test
    fun sync_retriesOnConflictKeepingTheOtherDeviceWrite() {
        github.write("vault.json", pcVault)
        val repo = repository()
        val entry = repo.addEntry(draft())
        github.beforePut = { github.write("vault.json", pcVault.replace("\"pc-1\"", "\"pc-2\"")) }
        repo.sync()
        assertEquals(listOf("pc-2", entry.uuid), remoteUuids())
    }

    @Test
    fun sync_givesUpAfterRepeatedConflictsAndKeepsQueue() {
        github.write("vault.json", pcVault)
        val repo = repository()
        repo.addEntry(draft())
        lateinit var conflict: () -> Unit
        conflict = {
            github.write("vault.json", pcVault)
            github.beforePut = conflict
        }
        github.beforePut = conflict
        try {
            repo.sync()
            fail("attesa GitHubException CONFLICT")
        } catch (err: GitHubException) {
            assertEquals(GitHubErrorKind.CONFLICT, err.kind)
        }
        assertEquals(1, repo.pendingUuids().size)
        assertEquals(3, github.putAttempts)
    }

    @Test
    fun concurrentAddsAndSyncsFromTwoInstancesLoseAndDuplicateNothing() {
        github.write("vault.json", pcVault)
        val repos = listOf(repository(), repository())
        val workers = repos.mapIndexed { index, repo ->
            Thread {
                repeat(ENTRIES_PER_THREAD) { n ->
                    repo.addEntry(draft(content = "voce $index-$n"))
                    if (n % 5 == 0) runCatching { repo.sync() }
                }
            }
        }
        workers.forEach(Thread::start)
        workers.forEach { it.join() }
        repos.first().sync()
        val uuids = remoteUuids()
        assertEquals(1 + 2 * ENTRIES_PER_THREAD, uuids.size)
        assertEquals(uuids.size, uuids.toSet().size)
        assertTrue(repos.first().pendingUuids().isEmpty())
        assertEquals(uuids, repos.last().library().entries.map { it.uuid })
    }

    @Test
    fun sync_entryAddedDuringSyncStaysQueued() {
        github.write("vault.json", pcVault)
        val repo = repository()
        val first = repo.addEntry(draft())
        lateinit var second: String
        github.beforePut = { second = repo.addEntry(draft(content = "ls")).uuid }
        repo.sync()
        assertEquals(setOf(second), repo.pendingUuids())
        assertEquals(listOf("pc-1", first.uuid), remoteUuids())
    }

    @Test
    fun sync_networkFailureKeepsQueue() {
        val repo = repository()
        repo.addEntry(draft())
        github.close()
        try {
            repo.sync()
            fail("attesa GitHubException")
        } catch (err: GitHubException) {
            assertEquals(GitHubErrorKind.NETWORK, err.kind)
        }
        assertEquals(1, repo.pendingUuids().size)
    }

    @Test
    fun lastSyncAt_isRecordedOnlyBySuccessfulSyncsAndSurvivesANewInstance() {
        github.write("vault.json", pcVault)
        assertNull(repository().lastSyncAt())

        repository().sync()

        assertEquals("2026-12-08T10:00:00.000000+00:00", repository().lastSyncAt())
    }

    @Test
    fun lastSyncAt_unchangedWhenSyncFails() {
        val repo = repository()
        github.close()
        assertTrue(runCatching { repo.sync() }.isFailure)
        assertNull(repo.lastSyncAt())
    }

    @Test(expected = SyncNotConfiguredException::class)
    fun sync_withoutConfigurationFails() {
        online = false
        repository().sync()
    }

    @Test
    fun library_corruptCacheIsReportedNotHidden() {
        github.write("vault.json", pcVault)
        repository().sync()
        File(dir, FileStore.WORKING_FILE).writeText("{rotto")
        try {
            repository().library()
            fail("attesa VaultFormatException")
        } catch (_: com.github.commandquiver.android.core.VaultFormatException) {
            // atteso
        }
        assertEquals("{rotto", File(dir, FileStore.WORKING_FILE).readText())
    }

    @Test
    fun sync_corruptWorkingIsSetAsideAndRebuiltFromTheRemote() {
        github.write("vault.json", pcVault)
        repository().sync()
        File(dir, FileStore.WORKING_FILE).writeText("{rotto")
        val outcome = repository().sync()
        assertEquals(0, outcome.pushed)
        assertEquals(listOf("pc-1"), repository().library().entries.map { it.uuid })
        assertEquals("{rotto", File(dir, FileStore.CORRUPT_WORKING_FILE).readText())
    }

    @Test
    fun pendingQueueSurvivesRestart() {
        val entry = repository().addEntry(draft())
        val working = JSONObject(File(dir, FileStore.WORKING_FILE).readText()).getJSONArray("entries")
        assertEquals(listOf(entry.uuid), (0 until working.length()).map { working.getJSONObject(it).getString("uuid") })
        assertEquals(setOf(entry.uuid), repository().pendingUuids())
        assertEquals(listOf(entry.uuid), repository().library().entries.map { it.uuid })
    }

    @Test
    fun addEntry_writesWorkingDocumentAndLeavesLegacyQueueUntouched() {
        github.write("vault.json", pcVault)
        val repo = repository().also { it.sync() }
        val entry = repo.addEntry(draft())
        assertFalse(File(dir, FileStore.PENDING_FILE).exists())
        // La base resta quella del remoto: la voce nuova sta solo nel working
        assertEquals(listOf("pc-1"), VaultCodec.parseLibrary(File(dir, FileStore.VAULT_FILE).readText()).entries.map { it.uuid })
        assertEquals(setOf(entry.uuid), repo.pendingUuids())
    }

    @Test
    fun pendingUuids_listsOnlyEntriesNotSectionsOrTombstones() {
        github.write("vault.json", pcVault)
        val repo = repository().also { it.sync() }
        val entry = repo.addEntry(draft())
        val working = JSONObject(File(dir, FileStore.WORKING_FILE).readText())
        working.getJSONArray("sections").getJSONObject(0).put("name", "Rinominata")
        working.getJSONArray("tombstones").put(JSONObject().put("uuid", "gone-1").put("deleted_at", "2026-12-08 09:00:00"))
        File(dir, FileStore.WORKING_FILE).writeText(working.toString())
        assertEquals(setOf(entry.uuid), repo.pendingUuids())
    }
    @Test
    fun sync_badTokenStopsAfterOneWriteWhileConflictRetries() {
        github.write("vault.json", pcVault)
        val repo = repository()
        repo.addEntry(draft())
        github.putResponse = Triple(401, emptyMap(), "{}")
        try {
            repo.sync()
            fail("Expected BAD_TOKEN")
        } catch (err: GitHubException) {
            assertEquals(GitHubErrorKind.BAD_TOKEN, err.kind)
        }
        assertEquals(1, github.putAttempts)
        github.beforePut = { github.write("vault.json", pcVault) }
        assertEquals(1, repo.sync().pushed)
        assertEquals(3, github.putAttempts)
    }

    @Test
    fun sync_forbiddenWriteIsNotRetried() {
        val repo = repository()
        repo.addEntry(draft())
        github.putResponse = Triple(403, emptyMap(), "{}")
        try {
            repo.sync()
            fail("Expected FORBIDDEN")
        } catch (err: GitHubException) {
            assertEquals(GitHubErrorKind.FORBIDDEN, err.kind)
        }
        assertEquals(1, github.putAttempts)
        assertEquals(1, repo.sync().pushed)
        assertEquals(2, github.putAttempts)
    }

    @Test
    fun sync_corruptRemotePreservesCachedVault() {
        github.write("vault.json", pcVault)
        val repo = repository()
        repo.sync()
        github.write("vault.json", "{broken")
        try {
            repo.sync()
            fail("Expected VaultFormatException")
        } catch (_: com.github.commandquiver.android.core.VaultFormatException) {
            assertEquals(listOf("pc-1"), repo.library().entries.map { it.uuid })
        }
    }

    @Test
    fun sync_remoteNotAVaultWithPendingQueueWritesNothingAndKeepsQueue() {
        val foreign = """{"name": "altro-progetto", "version": 3}"""
        github.write("vault.json", foreign)
        val repo = repository()
        val entry = repo.addEntry(draft())
        try {
            repo.sync()
            fail("Expected VaultFormatException")
        } catch (_: com.github.commandquiver.android.core.VaultFormatException) {
            assertEquals(0, github.putAttempts)
            assertEquals(foreign, github.files.getValue("vault.json"))
            assertEquals(setOf(entry.uuid), repo.pendingUuids())
        }
    }

    @Test
    fun sync_singleEntryUsesExpectedCommitMessage() {
        val repo = repository()
        repo.addEntry(draft())
        repo.sync()
        assertEquals("sync: 1 change from Android", github.lastMessage)
    }

    @Test
    fun sync_threeChangesUseThePluralCommitMessage() {
        val repo = repository()
        repeat(3) { repo.addEntry(draft(content = "echo $it")) }
        repo.sync()
        assertEquals("sync: 3 changes from Android", github.lastMessage)
    }

    @Test
    fun sync_fileDeletedBeforePutIsRecreatedWithPendingEntry() {
        github.write("vault.json", pcVault)
        val repo = repository()
        val entry = repo.addEntry(draft())
        github.beforePut = { github.delete("vault.json") }
        assertEquals(1, repo.sync().pushed)
        assertEquals(2, github.putAttempts)
        assertEquals(listOf(entry.uuid), remoteUuids())
    }

    /** Il vault del PC dopo una modifica di pc-1 fatta là, con updated_at più recente della base. */
    private fun pcVaultEdited(content: String): String {
        val state = JSONObject(pcVault)
        state.getJSONArray("entries").getJSONObject(0).put("content", content).put("updated_at", "2026-12-07 09:00:00")
        return state.toString()
    }

    private fun remoteState() = JSONObject(github.files.getValue("vault.json"))

    private fun remoteEntry(uuid: String): JSONObject {
        val entries = remoteState().getJSONArray("entries")
        return (0 until entries.length()).map { entries.getJSONObject(it) }.first { it.getString("uuid") == uuid }
    }

    @Test
    fun sync_withoutLocalChangesPullsAndNeverWrites() {
        github.write("vault.json", pcVault)
        val repo = repository()
        repo.sync()
        github.write("vault.json", pcVaultEdited("df -H"))
        val outcome = repo.sync()
        assertEquals(0, outcome.pushed)
        assertEquals(0, github.putAttempts)
        assertEquals("df -H", repo.library().entries.single().content)
    }

    @Test
    fun sync_remoteEditArrivesWhileLocalEntryIsPushed() {
        github.write("vault.json", pcVault)
        val repo = repository().also { it.sync() }
        val entry = repo.addEntry(draft())
        github.write("vault.json", pcVaultEdited("df -H"))
        repo.sync()
        assertEquals(listOf("pc-1", entry.uuid), repo.library().entries.map { it.uuid })
        assertEquals("df -H", repo.library().entries.first().content)
        assertEquals("df -H", remoteEntry("pc-1").getString("content"))
        assertTrue(repo.pendingUuids().isEmpty())
    }

    @Test
    fun sync_remoteTombstoneRemovesTheEntryLocally() {
        github.write("vault.json", pcVault)
        val repo = repository().also { it.sync() }
        repo.addEntry(draft())
        val withTombstone = JSONObject(pcVault)
        withTombstone.put("tombstones", org.json.JSONArray().put(JSONObject().put("uuid", "pc-1").put("deleted_at", "2026-12-07 10:00:00")))
        github.write("vault.json", withTombstone.toString())
        repo.sync()
        assertEquals(listOf("phone-1"), repo.library().entries.map { it.uuid })
        assertEquals(listOf("phone-1"), remoteUuids())
    }

    @Test
    fun sync_conflictMergesWithTheNewRemoteStateInsteadOfOverwritingIt() {
        github.write("vault.json", pcVault)
        val repo = repository().also { it.sync() }
        val entry = repo.addEntry(draft())
        github.beforePut = { github.write("vault.json", pcVaultEdited("df -X")) }
        repo.sync()
        assertEquals(2, github.putAttempts)
        assertEquals(listOf("pc-1", entry.uuid), remoteUuids())
        assertEquals("df -X", remoteEntry("pc-1").getString("content"))
    }

    @Test
    fun sync_afterPushLocalFilesMatchTheRemoteAndLegacyQueueIsGone() {
        github.write("vault.json", pcVault)
        File(dir, FileStore.PENDING_FILE).writeText("[]")
        val repo = repository()
        repo.addEntry(draft())
        repo.sync()
        assertFalse(File(dir, FileStore.PENDING_FILE).exists())
        assertEquals(remoteUuids(), VaultCodec.parseLibrary(File(dir, FileStore.VAULT_FILE).readText()).entries.map { it.uuid })
        assertTrue(repo.pendingUuids().isEmpty())
    }

    @Test
    fun updateEntry_thenSync_putContainsNewVersion() {
        github.write("vault.json", pcVault)
        val repo = repository().also { it.sync() }
        val updated = repo.updateEntry(uuid = "pc-1", draft = draft(content = "df -hT", name = "Disco"))
        assertEquals("df -hT", updated.content)
        assertEquals("df -hT", repo.library().entries.single().content)
        assertEquals(setOf("pc-1"), repo.pendingUuids())
        assertEquals(1, repo.sync().pushed)
        val sent = JSONObject(github.files.getValue("vault.json")).getJSONArray("entries").getJSONObject(0)
        assertEquals("df -hT", sent.getString("content"))
        assertEquals("2026-12-01 09:00:00", sent.getString("created_at"))
        assertTrue(repo.pendingUuids().isEmpty())
    }

    @Test
    fun deleteEntry_thenSync_putContainsTombstone() {
        github.write("vault.json", pcVault)
        val repo = repository().also { it.sync() }
        repo.deleteEntry(uuid = "pc-1")
        assertTrue(repo.library().entries.isEmpty())
        assertEquals(1, repo.sync().pushed)
        val sent = JSONObject(github.files.getValue("vault.json"))
        assertEquals(0, sent.getJSONArray("entries").length())
        val tomb = sent.getJSONArray("tombstones").getJSONObject(0)
        assertEquals("pc-1", tomb.getString("uuid"))
        assertEquals("entry", tomb.getString("entity_type"))
    }

    @Test
    fun updateEntry_unknownUuid_throwsAndLeavesWorkingUntouched() {
        github.write("vault.json", pcVault)
        val repo = repository().also { it.sync() }
        try {
            repo.updateEntry(uuid = "nope", draft = draft())
            fail("Expected IllegalArgumentException")
        } catch (_: IllegalArgumentException) {
        }
        assertTrue(repo.pendingUuids().isEmpty())
    }
}
