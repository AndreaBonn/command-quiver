package com.github.commandquiver.android.core

import java.net.URI
import org.json.JSONException
import org.json.JSONObject

/** Ultima release pubblicata su GitHub, ridotta a ciò che serve per proporre l'aggiornamento. */
data class ReleaseInfo(val versionName: String, val versionCode: Int, val apkUrl: String, val notes: String)

/** Tra un controllo riuscito e il successivo: chi apre l'app più volte al giorno non rivede lo stesso avviso. */
const val UPDATE_CHECK_INTERVAL_MS: Long = 24 * 60 * 60 * 1000L

private val TAG_PATTERN = Regex("^v?(\\d+)\\.(\\d+)\\.(\\d+)$")
private const val VERSION_PART_LIMIT = 100
private const val MAJOR_WEIGHT = 10_000

// Solo gli APK allegati alle release di questo repo: un JSON alterato non può mandare a scaricare altro
private const val APK_HOST = "github.com"
private const val APK_PATH_PREFIX = "/andreabonn/command-quiver/releases/download/"
private const val APK_SUFFIX = ".apk"

/**
 * versionCode del tag `vX.Y.Z`, con la stessa formula di `app/build.gradle.kts` (2.5.0 -> 20500).
 * Null per tag che la build rifiuterebbe: pre-release, parti mancanti, minor o patch oltre 99.
 */
fun versionCodeOf(tag: String): Int? {
    val parts = TAG_PATTERN.matchEntire(tag)?.groupValues?.drop(1)?.map { it.toIntOrNull() ?: return null } ?: return null
    val (major, minor, patch) = parts
    if (minor >= VERSION_PART_LIMIT || patch >= VERSION_PART_LIMIT) return null
    return major * MAJOR_WEIGHT + minor * VERSION_PART_LIMIT + patch
}

/** Risposta di `GET /repos/{owner}/{repo}/releases/latest`; null se manca un tag valido o un APK fidato. */
fun parseLatestRelease(json: String): ReleaseInfo? = try {
    val release = JSONObject(json)
    val tag = release.getString("tag_name")
    val assets = release.optJSONArray("assets")
    val apkUrl = (0 until (assets?.length() ?: 0))
        .map { assets!!.getJSONObject(it).optString("browser_download_url") }
        .firstOrNull(::isAllowedApkUrl)
    val code = versionCodeOf(tag)
    if (apkUrl == null || code == null) {
        null
    } else {
        ReleaseInfo(versionName = tag.removePrefix("v"), versionCode = code, apkUrl = apkUrl, notes = release.optString("body"))
    }
} catch (_: JSONException) {
    null
}

/** HTTPS, github.com, un APK fra i download delle release di questo repo, senza segmenti `..`. */
fun isAllowedApkUrl(url: String): Boolean = try {
    val uri = URI(url)
    val path = uri.path.orEmpty().lowercase()
    uri.scheme == "https" &&
        uri.host?.lowercase() == APK_HOST &&
        // Porta e credenziali nell'URL non servono mai a un download GitHub: se ci sono, l'URL non è quello atteso
        uri.port == -1 &&
        uri.userInfo == null &&
        path.startsWith(APK_PATH_PREFIX) &&
        path.endsWith(APK_SUFFIX) &&
        path.split('/').none { it == "." || it == ".." }
} catch (_: Exception) {
    false
}

/** Vero se l'ultimo controllo riuscito ha almeno 24 ore, o se l'orologio è tornato indietro. */
fun isCheckDue(lastCheckMs: Long, nowMs: Long): Boolean =
    nowMs < lastCheckMs || nowMs - lastCheckMs >= UPDATE_CHECK_INTERVAL_MS

private val HEADING_MARK = Regex("^#{1,6}\\s+")
private val LIST_MARK = Regex("^\\s*[-*]\\s+")
private val EMPHASIS_MARK = Regex("\\*\\*|__|`")
private const val BULLET = "• "

/** Note di release in testo semplice: il dialog non rende Markdown, e `##` o `**` letti grezzi sono rumore. */
fun plainReleaseNotes(markdown: String): String = markdown.lines().joinToString("\n") { line ->
    val text = line.replace(EMPHASIS_MARK, "")
    when {
        HEADING_MARK.containsMatchIn(text) -> text.replace(HEADING_MARK, "")
        LIST_MARK.containsMatchIn(text) -> text.replace(LIST_MARK, BULLET)
        else -> text
    }
}
