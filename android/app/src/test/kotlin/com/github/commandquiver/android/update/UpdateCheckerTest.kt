package com.github.commandquiver.android.update

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class UpdateCheckerTest {

    private val day = 24 * 60 * 60 * 1000L

    private class MemoryStore(override var lastCheckMs: Long = 0L) : UpdateCheckStore

    private fun releaseJson(tag: String): String = JSONObject()
        .put("tag_name", tag)
        .put("body", "note")
        .put(
            "assets",
            JSONArray().put(
                JSONObject().put(
                    "browser_download_url",
                    "https://github.com/AndreaBonn/command-quiver/releases/download/$tag/command-quiver.apk",
                ),
            ),
        ).toString()

    private fun checker(store: UpdateCheckStore, now: Long, response: String?, calls: IntArray = IntArray(1)) =
        UpdateChecker(fetch = { calls[0] += 1; response }, store = store, now = { now })

    @Test
    fun check_newerRelease_returnsItAndRecordsTheCheck() {
        val store = MemoryStore()
        val info = checker(store, now = 5 * day, response = releaseJson("v2.6.0")).check(currentVersionCode = 20500)
        assertEquals(20600, info?.versionCode)
        assertEquals(5 * day, store.lastCheckMs)
    }

    @Test
    fun check_sameOrOlderRelease_returnsNullButRecordsTheCheck() {
        val store = MemoryStore()
        assertNull(checker(store, now = 5 * day, response = releaseJson("v2.5.0")).check(currentVersionCode = 20500))
        assertEquals(5 * day, store.lastCheckMs)
    }

    @Test
    fun check_withinTwentyFourHours_doesNotCallGitHub() {
        val calls = IntArray(1)
        val store = MemoryStore(lastCheckMs = 5 * day)
        val info = checker(store, now = 5 * day + 1_000, response = releaseJson("v9.0.0"), calls = calls).check(20500)
        assertNull(info)
        assertEquals(0, calls[0])
    }

    @Test
    fun check_networkFailure_leavesLastCheckSoNextLaunchRetries() {
        val store = MemoryStore(lastCheckMs = 1L)
        assertNull(checker(store, now = 5 * day, response = null).check(currentVersionCode = 20500))
        assertEquals(1L, store.lastCheckMs)
    }
}
