package com.github.commandquiver.android.core

import java.io.File
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.Parameterized

/**
 * Vector condivisi col desktop: gli stessi file li esegue tests/core/test_library_io_vectors.py
 * contro `parse_import` e `normalize_import_item` di Python, quindi i due import non possono
 * divergere in silenzio.
 */
@RunWith(Parameterized::class)
class LibraryIoVectorTest(private val name: String, private val file: File) {

    @Test
    fun parseImport_matchesVector() {
        val vector = JSONObject(file.readText())
        val description = vector.getString("description")
        val input = vector.getString("input")
        if (vector.has("error")) {
            try {
                LibraryIo.parseImport(text = input)
                fail("$description: atteso l'errore ${vector.getString("error")}")
            } catch (err: InvalidExportException) {
                assertEquals(description, vector.getString("error"), err.kind.wire)
            }
        } else {
            assertEquals(description, plainList(vector.getJSONArray("expected")), toPlain(LibraryIo.parseImport(text = input)))
        }
    }

    private fun toPlain(entries: List<ImportedEntry>): List<Map<String, Any?>> = entries.map {
        mapOf(
            "name" to it.name,
            "content" to it.content,
            "type" to it.type.wire,
            "tags" to it.tags,
            "section_name" to it.sectionName,
        )
    }

    private fun plainList(array: JSONArray): List<Map<String, Any?>> = (0 until array.length()).map { index ->
        val item = array.getJSONObject(index)
        item.keys().asSequence().associateWith { item.get(it) }
    }

    companion object {
        private val vectors = File("../../tests/fixtures/library_io")

        @JvmStatic
        @Parameterized.Parameters(name = "{0}")
        fun cases(): List<Array<Any>> =
            (vectors.listFiles { f -> f.extension == "json" } ?: emptyArray())
                .sortedBy { it.name }
                .map { arrayOf(it.nameWithoutExtension, it) }
    }
}

class LibraryIoVectorDirectoryTest {
    @Test
    fun vectorDirectory_hasTheSharedCases() {
        val files = File("../../tests/fixtures/library_io").listFiles { f -> f.extension == "json" }
        assertTrue("vector assenti: la cartella dovrebbe avere almeno 20 casi", (files?.size ?: 0) >= 20)
    }
}
