package com.github.commandquiver.android.core

import java.time.ZoneOffset
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.fail
import org.junit.Test

/** Casi d'errore del merge, che i vector condivisi (solo stati attesi) non sanno esprimere. */
class SyncMergeTest {

    private val now = "2026-12-08T12:00:00+00:00"

    private fun stateWithTombstone(tombstone: JSONObject) = JSONObject()
        .put("format_version", 1)
        .put("sections", JSONArray())
        .put("entries", JSONArray())
        .put("tombstones", JSONArray().put(tombstone))

    private fun merge(local: JSONObject) =
        SyncMerge.mergeStates(local = local, remote = VaultCodec.emptyVault(), now = now, localZone = ZoneOffset.UTC)

    private fun tombstoneUuids(state: JSONObject): List<String> {
        val array = state.getJSONArray("tombstones")
        return (0 until array.length()).map { array.getJSONObject(it).getString("uuid") }
    }

    @Test
    fun mergeStates_tombstoneWithDeletedAt_isKept() {
        val merged = merge(stateWithTombstone(JSONObject().put("uuid", "e1").put("deleted_at", "2026-12-07T10:00:00+00:00")))

        assertEquals(listOf("e1"), tombstoneUuids(merged))
    }

    @Test
    fun mergeStates_tombstoneWithoutDeletedAt_failsLikePythonKeyError() {
        try {
            merge(stateWithTombstone(JSONObject().put("uuid", "e1")))
            fail("attesa VaultFormatException")
        } catch (_: VaultFormatException) {
            // atteso: Python solleva KeyError, la tombstone non deve sparire in silenzio
        }
    }

    @Test
    fun mergeStates_tombstoneWithNullDeletedAt_isOldestAndExpiresLikePython() {
        val merged = merge(stateWithTombstone(JSONObject().put("uuid", "e1").put("deleted_at", JSONObject.NULL)))

        assertEquals(emptyList<String>(), tombstoneUuids(merged))
    }
}
