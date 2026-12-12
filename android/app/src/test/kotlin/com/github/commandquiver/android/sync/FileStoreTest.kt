package com.github.commandquiver.android.sync

import com.github.commandquiver.android.core.Entry
import com.github.commandquiver.android.core.EntryType
import com.github.commandquiver.android.core.VaultFormatException
import java.io.File
import java.nio.file.Files
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.json.JSONObject
import org.junit.Assert.fail
import org.junit.Test

class FileStoreTest {
    private val dir = Files.createTempDirectory("cq-store").toFile()
    private val store = FileStore(dir)
    private val entry = Entry(
        uuid = "phone-1", name = "Hello", content = "echo hello", type = EntryType.SHELL,
        tags = "shell", sectionUuid = "s-1", createdAt = "2026-12-08T10:00:00+00:00",
        updatedAt = "2026-12-08T10:00:00+00:00",
    )

    @After
    fun tearDown() { dir.deleteRecursively() }

    @Test
    fun pending_roundTripAndAtomicWrite() {
        store.writePending(listOf(entry))
        assertEquals(listOf(entry), store.readPending())
        assertEquals(listOf("pending.json"), dir.list()!!.sorted())
        assertFalse(File(dir, "pending.json.tmp").exists())
        store.writePending(emptyList())
        assertEquals(emptyList<Entry>(), store.readPending())
    }

    @Test
    fun pending_corruptFileReportsFormatError() {
        store.writePending(listOf(entry))
        assertEquals(listOf(entry), store.readPending())
        File(dir, "pending.json").writeText("{broken")
        try {
            store.readPending()
            fail("Expected VaultFormatException")
        } catch (err: VaultFormatException) {
            org.junit.Assert.assertTrue(err.message!!.isNotBlank())
        }
    }

    private val baseVault = """
        {"format_version": 1, "last_modified": "2026-12-01T10:00:00+00:00", "sections": [],
         "entries": [{"uuid": "pc-1", "name": "Dal PC", "content": "ls", "type": "shell", "tags": "",
                      "created_at": "2026-12-01T09:00:00+00:00", "updated_at": "2026-12-01T09:00:00+00:00",
                      "section_uuid": "s-1"}],
         "tombstones": []}
    """.trimIndent()

    private fun entryNames(json: String): List<String> = JSONObject(json).getJSONArray("entries").let { array ->
        (0 until array.length()).map { array.getJSONObject(it).getString("uuid") }
    }

    @Test
    fun working_oldInstallation_isBuiltFromBaseAndPendingAndKeepsPendingFile() {
        store.writeVault(baseVault)
        store.writePending(listOf(entry))

        val working = store.readWorking(now = "2026-12-08T11:00:00+00:00")

        assertEquals(listOf("pc-1", "phone-1"), entryNames(working))
        assertEquals(working, File(dir, "working.json").readText())
        assertEquals(baseVault, store.readVault())
        assertEquals(listOf(entry), store.readPending())
    }

    @Test
    fun working_newInstallation_isAnEmptyVaultAndNoPendingFileAppears() {
        val working = store.readWorking(now = "2026-12-08T11:00:00+00:00")

        assertEquals(emptyList<String>(), entryNames(working))
        assertEquals(1, JSONObject(working).getInt("format_version"))
        assertEquals(listOf("working.json"), dir.list()!!.sorted())
    }

    @Test
    fun working_alreadyPresentWithPendingStillThere_isNotMigratedAgain() {
        store.writeVault(baseVault)
        store.writePending(listOf(entry))
        // Il telefono ha già migrato e poi modificato la voce: la coda vecchia non deve riportare l'originale
        val edited = JSONObject(store.readWorking(now = "2026-12-08T11:00:00+00:00"))
        edited.getJSONArray("entries").getJSONObject(1).put("name", "Modificata")
        store.writeWorking(edited.toString())

        val working = store.readWorking(now = "2026-12-08T12:00:00+00:00")

        assertEquals(listOf("pc-1", "phone-1"), entryNames(working))
        assertEquals("Modificata", JSONObject(working).getJSONArray("entries").getJSONObject(1).getString("name"))
        assertTrue(File(dir, "pending.json").exists())
    }

    @Test
    fun working_writeIsAtomicAndRoundTrips() {
        store.writeWorking(baseVault)
        assertEquals(baseVault, store.readWorking())
        assertFalse(File(dir, "working.json.tmp").exists())
    }

    @Test
    fun writeWorking_concurrentWritersNeverCorruptOrFail() {
        val stores = listOf(FileStore(dir), FileStore(dir))
        val errors = java.util.concurrent.ConcurrentLinkedQueue<Throwable>()
        val workers = stores.mapIndexed { index, writer ->
            Thread {
                repeat(300) { n ->
                    try {
                        writer.writeWorking("{\"writer\": $index, \"n\": $n}")
                    } catch (err: Throwable) {
                        errors += err
                    }
                }
            }
        }
        workers.forEach(Thread::start)
        workers.forEach { it.join() }
        assertEquals(emptyList<Throwable>(), errors.toList())
        assertEquals(299, JSONObject(File(dir, "working.json").readText()).getInt("n"))
    }

    @Test
    fun favorites_roundTripIsSortedAndAtomic() {
        store.writeFavorites(setOf("b-2", "a-1"))

        assertEquals(setOf("a-1", "b-2"), store.readFavorites())
        assertEquals("[\"a-1\",\"b-2\"]", File(dir, "favorites.json").readText())
        assertFalse(File(dir, "favorites.json.tmp").exists())
    }

    @Test
    fun favorites_missingFileIsEmpty() {
        assertEquals(emptySet<String>(), store.readFavorites())
    }

    @Test
    fun favorites_brokenOrNonArrayFileIsEmpty() {
        File(dir, "favorites.json").writeText("[broken")
        assertEquals(emptySet<String>(), store.readFavorites())
        File(dir, "favorites.json").writeText("{\"a-1\": 1}")
        assertEquals(emptySet<String>(), store.readFavorites())
    }

    @Test
    fun favorites_nonStringElementsAreSkipped() {
        File(dir, "favorites.json").writeText("[\"a-1\", 3, null, {\"x\": 1}, \"b-2\"]")

        assertEquals(setOf("a-1", "b-2"), store.readFavorites())
    }

    @Test
    fun favorites_writeLeavesVaultAndWorkingBytesUntouched() {
        store.writeVault(baseVault)
        store.writeWorking(baseVault)
        val vaultBefore = File(dir, "vault.json").readBytes()
        val workingBefore = File(dir, "working.json").readBytes()

        store.writeFavorites(setOf("pc-1"))

        assertTrue(vaultBefore.contentEquals(File(dir, "vault.json").readBytes()))
        assertTrue(workingBefore.contentEquals(File(dir, "working.json").readBytes()))
        // Caso appaiato: una scrittura del working cambia davvero quei byte, quindi il confronto può fallire
        store.writeWorking("{}")
        assertFalse(workingBefore.contentEquals(File(dir, "working.json").readBytes()))
    }
}
