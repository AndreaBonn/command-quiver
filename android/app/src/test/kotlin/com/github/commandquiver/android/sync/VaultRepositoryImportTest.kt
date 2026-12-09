package com.github.commandquiver.android.sync

import com.github.commandquiver.android.core.EntryType
import com.github.commandquiver.android.core.ImportedEntry
import com.github.commandquiver.android.core.InvalidExportException
import com.github.commandquiver.android.core.LibraryIo
import com.github.commandquiver.android.core.VaultFormatException
import java.io.File
import java.nio.file.Files
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class VaultRepositoryImportTest {

    private val dir: File = Files.createTempDirectory("cq-import").toFile()
    private val counter = java.util.concurrent.atomic.AtomicInteger()

    private fun repository() = VaultRepository(
        store = FileStore(dir),
        connect = { null },
        target = { null },
        now = { "2026-12-08T10:00:00.000000+00:00" },
        newUuid = { "imp-${counter.incrementAndGet()}" },
    )

    private val workingFile get() = File(dir, "working.json")

    private fun item(name: String, section: String) =
        ImportedEntry(name = name, content = "contenuto $name", type = EntryType.PROMPT, tags = "", sectionName = section)

    @After
    fun tearDown() {
        dir.deleteRecursively()
    }

    @Test
    fun importEntries_threeEntriesNewSection_addsThreeEntriesAndOneSection() {
        val repo = repository()
        val before = repo.library()

        val imported = repo.importEntries(listOf(item("a", "Docker"), item("b", "Docker"), item("c", "Docker")))

        val after = repo.library()
        assertEquals(3, imported)
        assertEquals(before.entries.size + 3, after.entries.size)
        assertEquals(before.sections.size + 1, after.sections.size)
        assertEquals(3, repo.pendingUuids().size)
    }

    @Test
    fun importEntries_existingSectionWithDifferentCase_noDuplicateSection() {
        val repo = repository()
        val existing = repo.createSection("Git")
        val sectionsBefore = repo.library().sections.size

        repo.importEntries(listOf(item("a", "GIT")))

        val library = repo.library()
        assertEquals(sectionsBefore, library.sections.size)
        assertEquals(existing.uuid, library.entries.single { it.name == "a" }.sectionUuid)
    }

    @Test
    fun importEntries_invalidFile_workingStaysByteIdentical() {
        val repo = repository()
        repo.library()
        val before = workingFile.readBytes()

        try {
            repo.importEntries(LibraryIo.parseImport("non è json"))
            fail("atteso InvalidExportException")
        } catch (_: InvalidExportException) {
        }

        assertArrayEquals(before, workingFile.readBytes())
    }

    @Test
    fun importEntries_unreadableWorking_throwsAndLeavesFileUntouched() {
        val repo = repository()
        repo.library()
        workingFile.writeText("{rotto")
        val before = workingFile.readBytes()

        try {
            repo.importEntries(listOf(item("a", "Docker")))
            fail("atteso VaultFormatException")
        } catch (_: VaultFormatException) {
        }

        assertArrayEquals(before, workingFile.readBytes())
    }

    @Test
    fun importEntries_overTheLimit_importsOnlyThePrefixLikeTheDesktop() {
        val repo = repository()
        val items = (1..MAX + 3).map { item("v$it", "Docker") }

        val imported = repo.importEntries(items)

        assertEquals(MAX, imported)
        assertEquals(MAX, repo.library().entries.size)
        assertTrue(repo.library().entries.none { it.name == "v${MAX + 1}" })
    }

    private companion object {
        const val MAX = 10_000
    }
}
