package com.github.commandquiver.android.update

import android.util.Log
import com.github.commandquiver.android.core.ReleaseInfo
import com.github.commandquiver.android.core.isCheckDue
import com.github.commandquiver.android.core.parseLatestRelease
import com.github.commandquiver.android.core.readUtf8Bounded
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URI

private const val LOG_TAG = "UpdateChecker"

// Repo pubblico: la release più recente si legge senza token (quota anonima 60 richieste/ora, qui una al giorno)
private const val LATEST_RELEASE_URL = "https://api.github.com/repos/AndreaBonn/command-quiver/releases/latest"
private const val TIMEOUT_MS = 10_000
// Una release con note lunghe pesa pochi kB: il tetto ferma una risposta anomala prima della memoria
private const val MAX_RESPONSE_BYTES = 512 * 1024
private const val USER_AGENT = "CommandQuiver-Android"

/** Dove si ricorda l'ultimo controllo riuscito: un confine sottile, così il checker gira su JVM. */
interface UpdateCheckStore {
    var lastCheckMs: Long
}

/**
 * Confronta l'ultima release di GitHub con la versione installata, al massimo una volta ogni 24 ore.
 * Un fallimento di rete non conta come controllo: al prossimo avvio si riprova.
 */
class UpdateChecker(
    private val fetch: () -> String? = ::fetchLatestReleaseJson,
    private val store: UpdateCheckStore,
    private val now: () -> Long = System::currentTimeMillis,
) {

    /** La release da proporre, o null se non è ora di controllare, se fallisce o se non è più nuova. Bloccante. */
    fun check(currentVersionCode: Int): ReleaseInfo? {
        val nowMs = now()
        if (!isCheckDue(lastCheckMs = store.lastCheckMs, nowMs = nowMs)) return null
        val json = fetch() ?: return null
        store.lastCheckMs = nowMs
        return parseLatestRelease(json)?.takeIf { it.versionCode > currentVersionCode }
    }
}

/** Corpo di `releases/latest`, o null per rete assente, risposta non 200 o corpo troppo grande. */
fun fetchLatestReleaseJson(): String? {
    val connection = try {
        URI.create(LATEST_RELEASE_URL).toURL().openConnection() as HttpURLConnection
    } catch (err: IOException) {
        Log.w(LOG_TAG, "Connessione non aperta: ${err.message}")
        return null
    }
    return try {
        connection.connectTimeout = TIMEOUT_MS
        connection.readTimeout = TIMEOUT_MS
        connection.setRequestProperty("Accept", "application/vnd.github+json")
        connection.setRequestProperty("User-Agent", USER_AGENT)
        val status = connection.responseCode
        if (status == HttpURLConnection.HTTP_OK) {
            connection.inputStream.use { it.readUtf8Bounded(maxBytes = MAX_RESPONSE_BYTES) }
        } else {
            Log.w(LOG_TAG, "GitHub ha risposto $status al controllo aggiornamenti")
            null
        }
    } catch (err: IOException) {
        Log.w(LOG_TAG, "Controllo aggiornamenti fallito: ${err.message}")
        null
    } finally {
        connection.disconnect()
    }
}
