package com.github.commandquiver.android.sync

import com.github.commandquiver.android.core.Entry
import com.github.commandquiver.android.core.EntryType
import com.github.commandquiver.android.core.VaultFormatException
import java.io.File
import java.nio.file.Files
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
}
