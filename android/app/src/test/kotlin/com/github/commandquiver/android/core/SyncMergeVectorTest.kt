package com.github.commandquiver.android.core

import java.io.File
import java.time.ZoneId
import java.time.ZoneOffset
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.Parameterized

/**
 * Vector condivisi col desktop: gli stessi file li esegue tests/core/test_sync_vectors.py
 * contro `merge_states` di Python, quindi i due merge non possono divergere in silenzio.
 */
@RunWith(Parameterized::class)
class SyncMergeVectorTest(private val name: String, private val file: File) {

    @Test
    fun mergeStates_matchesVector() {
        val vector = JSONObject(file.readText())
        val merged = SyncMerge.mergeStates(
            local = vector.getJSONObject("local"),
            remote = vector.getJSONObject("remote"),
            now = vector.getString("now"),
            // Stessa regola del runner Python: senza zona dichiarata, UTC
            localZone = if (vector.has("local_zone")) ZoneId.of(vector.getString("local_zone")) else ZoneOffset.UTC,
        )
        assertEquals(vector.getString("description"), canonical(vector.getJSONObject("expected")), canonical(merged))
    }

    // Entità e tombstone ordinate per uuid: l'ordine delle liste non fa parte del contratto
    private fun canonical(state: JSONObject): Map<String, Any?> = state.keys().asSequence().associateWith { key ->
        val value = state.get(key)
        if (value is JSONArray) {
            (plain(value) as List<*>).sortedBy { (it as Map<*, *>)["uuid"] as String }
        } else {
            plain(value)
        }
    }

    private fun plain(value: Any?): Any? = when (value) {
        is JSONObject -> value.keys().asSequence().associateWith { plain(value.get(it)) }
        is JSONArray -> (0 until value.length()).map { plain(value.get(it)) }
        else -> value
    }

    companion object {
        private val vectors = File("../../tests/fixtures/sync_vectors")

        @JvmStatic
        @Parameterized.Parameters(name = "{0}")
        fun cases(): List<Array<Any>> =
            (vectors.listFiles { f -> f.extension == "json" } ?: emptyArray())
                .sortedBy { it.name }
                .map { arrayOf(it.nameWithoutExtension, it) }
    }
}

class SyncMergeVectorDirectoryTest {
    @Test
    fun vectorDirectory_hasTheSharedCases() {
        val files = File("../../tests/fixtures/sync_vectors").listFiles { f -> f.extension == "json" }
        assertTrue("vector assenti: la cartella dovrebbe avere almeno 14 casi", (files?.size ?: 0) >= 14)
    }
}
