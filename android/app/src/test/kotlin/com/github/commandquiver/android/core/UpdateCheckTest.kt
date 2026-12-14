package com.github.commandquiver.android.core

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdateCheckTest {

    private val apkUrl = "https://github.com/AndreaBonn/command-quiver/releases/download/v2.6.0/command-quiver-2.6.0.apk"

    private fun release(
        tag: String = "v2.6.0",
        body: String? = "Novità",
        assets: List<Pair<String, String>> = listOf(
            "command-quiver_2.6.0_all.deb" to apkUrl.replace("command-quiver-2.6.0.apk", "command-quiver_2.6.0_all.deb"),
            "command-quiver-2.6.0.apk" to apkUrl,
        ),
    ): String {
        val json = JSONObject().put("tag_name", tag)
        if (body != null) json.put("body", body)
        val array = JSONArray()
        assets.forEach { (name, url) -> array.put(JSONObject().put("name", name).put("browser_download_url", url)) }
        return json.put("assets", array).toString()
    }

    @Test
    fun versionCodeOf_tag_matchesGradleFormula() {
        assertEquals(20500, versionCodeOf("v2.5.0"))
        assertEquals(31207, versionCodeOf("3.12.7"))
    }

    @Test
    fun versionCodeOf_malformedOrOutOfRange_returnsNull() {
        assertNull(versionCodeOf("v2.5"))
        assertNull(versionCodeOf("v2.5.0-beta"))
        assertNull(versionCodeOf("v2.100.0"))
        assertNull(versionCodeOf(""))
    }

    @Test
    fun parseLatestRelease_validRelease_picksApkAsset() {
        val info = parseLatestRelease(release())
        assertEquals(ReleaseInfo(versionName = "2.6.0", versionCode = 20600, apkUrl = apkUrl, notes = "Novità"), info)
    }

    @Test
    fun parseLatestRelease_missingBody_givesEmptyNotes() {
        assertEquals("", parseLatestRelease(release(body = null))?.notes)
    }

    @Test
    fun parseLatestRelease_withoutApkAsset_returnsNull() {
        assertNull(parseLatestRelease(release(assets = emptyList())))
    }

    @Test
    fun parseLatestRelease_apkFromUntrustedHost_returnsNull() {
        val evil = "https://evil.example/AndreaBonn/command-quiver/releases/download/v2.6.0/x.apk"
        assertNull(parseLatestRelease(release(assets = listOf("x.apk" to evil))))
    }

    @Test
    fun parseLatestRelease_malformedJsonOrTag_returnsNull() {
        assertNull(parseLatestRelease("not json"))
        assertNull(parseLatestRelease(release(tag = "nightly")))
    }

    @Test
    fun isAllowedApkUrl_onlyHttpsReleaseDownloadsOfThisRepo() {
        assertTrue(isAllowedApkUrl(apkUrl))
        assertFalse(isAllowedApkUrl(apkUrl.replace("https://", "http://")))
        assertFalse(isAllowedApkUrl("https://github.com/someone/command-quiver/releases/download/v1/x.apk"))
        assertFalse(isAllowedApkUrl("https://github.com/AndreaBonn/command-quiver/releases/download/../../x/y.apk"))
        assertFalse(isAllowedApkUrl(apkUrl.removeSuffix(".apk") + ".deb"))
        assertFalse(isAllowedApkUrl("::not a url"))
        assertFalse(isAllowedApkUrl(apkUrl.replace("github.com", "github.com:8443")))
        assertFalse(isAllowedApkUrl(apkUrl.replace("https://", "https://user@")))
    }

    @Test
    fun isCheckDue_respectsTwentyFourHours() {
        val day = 24 * 60 * 60 * 1000L
        assertTrue(isCheckDue(lastCheckMs = 0L, nowMs = day))
        assertTrue(isCheckDue(lastCheckMs = 1_000L, nowMs = 1_000L + day))
        assertFalse(isCheckDue(lastCheckMs = 1_000L, nowMs = 1_000L + day - 1))
    }

    @Test
    fun plainReleaseNotes_markdown_becomesReadableText() {
        val markdown = "## Favorites\n\n- **A star** on every `entry`.\n* __Bold__ too\n\nPlain line"
        assertEquals("Favorites\n\n• A star on every entry.\n• Bold too\n\nPlain line", plainReleaseNotes(markdown))
    }

    @Test
    fun plainReleaseNotes_plainText_isUnchanged() {
        assertEquals("Fix crash on start", plainReleaseNotes("Fix crash on start"))
    }

    @Test
    fun isCheckDue_clockMovedBack_checksAgain() {
        assertTrue(isCheckDue(lastCheckMs = 10_000L, nowMs = 5_000L))
    }
}
