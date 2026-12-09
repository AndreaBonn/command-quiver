package com.github.commandquiver.android.core

import java.io.File
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Contratto col desktop: il file che il telefono esporta è quello che legge
 * tests/core/test_android_contract.py, che lo passa a `parse_import` del PC.
 * Con CQ_UPDATE_GOLDEN=1 il test riscrive il file atteso invece di confrontarlo.
 */
class LibraryIoExportTest {

    private val golden = File("../../tests/fixtures/android/export_from_phone.json")

    private val general = Section(uuid = "s-general", name = "Generale", position = 0, isDefault = true)
    private val server = Section(uuid = "s-server", name = "Server", position = 1, isDefault = false)

    private fun entry(uuid: String, name: String, sectionUuid: String, createdAt: String, type: EntryType = EntryType.PROMPT) = Entry(
        uuid = uuid,
        name = name,
        content = "contenuto di $name\n# perché \"così\" / ok",
        type = type,
        tags = "uno, due",
        sectionUuid = sectionUuid,
        createdAt = createdAt,
        updatedAt = createdAt,
    )

    // Create in ordine inverso a quello della lista: l'export le ordina per data di creazione, come il PC
    private val library = Library(
        sections = listOf(general, server),
        entries = listOf(
            entry("e3", "Orfana", "s-cancellata", "2026-12-03T10:00:00.000000+00:00"),
            entry("e2", "Log nginx", "s-server", "2026-12-02T10:00:00.000000+00:00", EntryType.SHELL),
            entry("e1", "Riassunto", "s-general", "2026-12-01 09:00:00"),
        ),
    )

    @Test
    fun serializeExport_matchesTheFileThePcTestReads() {
        val produced = LibraryIo.serializeExport(library = library)
        if (System.getenv("CQ_UPDATE_GOLDEN") == "1") golden.writeText(produced)
        assertEquals(
            "il file esportato dal telefono è cambiato: rigenera con CQ_UPDATE_GOLDEN=1 e rilancia il test Python",
            plain(JSONObject(golden.readText())),
            plain(JSONObject(produced)),
        )
    }

    @Test
    fun serializeExport_hasHeaderIndentAndFinalNewline() {
        val produced = LibraryIo.serializeExport(library = library)

        assertTrue(produced.endsWith("}\n"))
        assertTrue(produced.contains("\n  \"format\": \"command-quiver-export\""))
        assertEquals(1, JSONObject(produced).getInt("version"))
    }

    @Test
    fun serializeExport_oldestEntryFirstAndOrphanGoesToTheDefaultSection() {
        val entries = JSONObject(LibraryIo.serializeExport(library = library)).getJSONArray("entries")

        assertEquals(listOf("Riassunto", "Log nginx", "Orfana"), (0 until entries.length()).map { entries.getJSONObject(it).getString("name") })
        assertEquals("Server", entries.getJSONObject(1).getString("section_name"))
        assertEquals("Generale", entries.getJSONObject(2).getString("section_name"))
    }

    @Test
    fun serializeExport_orphanUsesTheRenamedDefaultSectionName() {
        val renamed = library.copy(sections = listOf(general.copy(name = "Principale"), server))

        val entries = JSONObject(LibraryIo.serializeExport(library = renamed)).getJSONArray("entries")

        assertEquals("Principale", entries.getJSONObject(2).getString("section_name"))
    }

    @Test
    fun serializeExport_roundTripsThroughParseImport() {
        val imported = LibraryIo.parseImport(text = LibraryIo.serializeExport(library = library))

        assertEquals(listOf("Riassunto", "Log nginx", "Orfana"), imported.map { it.name })
        assertEquals(EntryType.SHELL, imported[1].type)
        assertEquals("uno, due", imported[1].tags)
    }

    // Confronto semantico: l'ordine delle chiavi non fa parte del contratto
    private fun plain(value: Any?): Any? = when (value) {
        is JSONObject -> value.keys().asSequence().associateWith { plain(value.get(it)) }
        is JSONArray -> (0 until value.length()).map { plain(value.get(it)) }
        else -> value
    }
}
