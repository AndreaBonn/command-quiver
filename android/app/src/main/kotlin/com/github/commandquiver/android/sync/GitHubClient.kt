package com.github.commandquiver.android.sync

import java.io.IOException
import java.net.HttpURLConnection
import java.net.URI
import java.net.URLEncoder
import java.util.Base64
import org.json.JSONException
import org.json.JSONObject

/** Contenuto di un file del repo con lo sha richiesto per aggiornarlo. */
data class RemoteFile(val content: String, val sha: String)

/** Causa di un errore GitHub, una per ogni cosa che l'utente o il sync possono correggere. */
enum class GitHubErrorKind { BAD_TOKEN, FORBIDDEN, NOT_FOUND, MOVED, CONFLICT, RATE_LIMITED, NETWORK, TOO_LARGE, UNKNOWN }

class GitHubException(val kind: GitHubErrorKind, message: String, cause: Throwable? = null) :
    Exception(message, cause)

/** Coordinate del file di sync, le stesse impostate nell'app desktop. */
data class RepoTarget(val owner: String, val repo: String, val path: String)

/**
 * Client minimo della Contents API di GitHub, come `command_quiver/core/github_client.py`:
 * leggere vault.json con il suo sha e riscriverlo solo se nessuno l'ha cambiato nel frattempo.
 */
class GitHubClient(
    private val baseUrl: String,
    private val token: String,
    private val timeoutMs: Int = DEFAULT_TIMEOUT_MS,
) {

    /** Il file e il suo sha, o null se nel repo non esiste ancora. */
    fun getFile(target: RepoTarget): RemoteFile? {
        val response = request(method = "GET", path = contentsPath(target), body = null)
        if (response.status == HttpURLConnection.HTTP_NOT_FOUND) return null
        val json = parseObject(response = response)
        // Oltre 1 MB la Contents API non manda il contenuto: servirebbe un'altra API
        if (json.optString("encoding") != "base64") {
            throw GitHubException(GitHubErrorKind.TOO_LARGE, "${target.path} supera 1 MB")
        }
        return readField {
            val bytes = Base64.getMimeDecoder().decode(json.getString("content"))
            RemoteFile(content = String(bytes, Charsets.UTF_8), sha = json.getString("sha"))
        }
    }

    /** Scrive il file; [sha] vuoto solo per crearlo. Restituisce lo sha nuovo. */
    fun putFile(target: RepoTarget, content: String, sha: String, message: String): String {
        val body = JSONObject()
            .put("message", message)
            .put("content", Base64.getEncoder().encodeToString(content.toByteArray(Charsets.UTF_8)))
        if (sha.isNotEmpty()) body.put("sha", sha)
        val response = request(method = "PUT", path = contentsPath(target), body = body.toString())
        if (response.status == HttpURLConnection.HTTP_NOT_FOUND) {
            // Con uno sha il file c'era: cancellato nel frattempo, si rilegge e si ricrea
            if (sha.isNotEmpty()) throw GitHubException(GitHubErrorKind.CONFLICT, "${target.path} non c'è più")
            throw GitHubException(GitHubErrorKind.NOT_FOUND, "Repository non trovato o senza accesso")
        }
        val json = parseObject(response = response)
        return readField { json.getJSONObject("content").getString("sha") }
    }

    /** Verifica che token e repo funzionino, senza toccare il file. */
    fun checkRepo(target: RepoTarget) {
        val response = request(method = "GET", path = "/repos/${target.owner}/${target.repo}", body = null)
        if (response.status == HttpURLConnection.HTTP_NOT_FOUND) {
            throw GitHubException(GitHubErrorKind.NOT_FOUND, "Repository non trovato o senza accesso")
        }
    }

    private fun contentsPath(target: RepoTarget): String {
        val encoded = target.path.split("/").joinToString("/") {
            URLEncoder.encode(it, Charsets.UTF_8.name()).replace("+", "%20")
        }
        return "/repos/${target.owner}/${target.repo}/contents/$encoded"
    }

    private data class Response(val status: Int, val body: String, val headers: Map<String, String>)

    private fun request(method: String, path: String, body: String?): Response {
        val connection = openConnection(path = path)
        try {
            // Un redirect su PUT diventerebbe un GET senza corpo: va riconosciuto, non seguito
            connection.instanceFollowRedirects = false
            connection.requestMethod = method
            connection.connectTimeout = timeoutMs
            connection.readTimeout = timeoutMs
            connection.setRequestProperty("Authorization", "Bearer $token")
            connection.setRequestProperty("Accept", "application/vnd.github+json")
            connection.setRequestProperty("X-GitHub-Api-Version", API_VERSION)
            connection.setRequestProperty("User-Agent", USER_AGENT)
            if (body != null) {
                connection.doOutput = true
                connection.setRequestProperty("Content-Type", "application/json")
                connection.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            }
            val status = connection.responseCode
            val stream = if (status >= HttpURLConnection.HTTP_BAD_REQUEST) connection.errorStream else connection.inputStream
            val text = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
            val headers = connection.headerFields.filterKeys { it != null }
                .mapKeys { it.key.lowercase() }.mapValues { it.value.firstOrNull().orEmpty() }
            return Response(status = status, body = text, headers = headers)
                .also { checkStatus(response = it, method = method) }
        } catch (err: IOException) {
            throw GitHubException(GitHubErrorKind.NETWORK, "Rete non raggiungibile: ${err.message}", err)
        } finally {
            connection.disconnect()
        }
    }

    private fun openConnection(path: String): HttpURLConnection {
        val connection = try {
            URI.create(baseUrl.trimEnd('/') + path).toURL().openConnection()
        } catch (err: IllegalArgumentException) {
            throw GitHubException(GitHubErrorKind.UNKNOWN, "Indirizzo non valido: $path", err)
        } catch (err: IOException) {
            throw GitHubException(GitHubErrorKind.UNKNOWN, "Indirizzo non valido: $path", err)
        }
        return connection as? HttpURLConnection
            ?: throw GitHubException(GitHubErrorKind.UNKNOWN, "Indirizzo non HTTP: $baseUrl")
    }

    private fun checkStatus(response: Response, method: String) {
        val status = response.status
        if (status in HTTP_OK_RANGE || status == HttpURLConnection.HTTP_NOT_FOUND) return
        throw GitHubException(classify(response = response), "GitHub $method ha risposto $status")
    }

    private fun classify(response: Response): GitHubErrorKind = when (response.status) {
        HttpURLConnection.HTTP_UNAUTHORIZED -> GitHubErrorKind.BAD_TOKEN
        // Repo rinominato o trasferito: GitHub risponde col nuovo indirizzo
        in HTTP_REDIRECTS -> GitHubErrorKind.MOVED
        HTTP_TOO_MANY_REQUESTS -> GitHubErrorKind.RATE_LIMITED
        // Il 403 copre tre cause diverse: quota esaurita, file oltre 1 MB, permessi del token
        HttpURLConnection.HTTP_FORBIDDEN -> when {
            response.headers["x-ratelimit-remaining"] == "0" || "retry-after" in response.headers ->
                GitHubErrorKind.RATE_LIMITED
            "too_large" in response.body -> GitHubErrorKind.TOO_LARGE
            else -> GitHubErrorKind.FORBIDDEN
        }
        // 409: sha superato da un'altra scrittura
        HttpURLConnection.HTTP_CONFLICT -> GitHubErrorKind.CONFLICT
        // 422 è conflitto solo per lo sha mancante su un file creato nel frattempo; il resto è validazione
        HTTP_UNPROCESSABLE -> if ("sha" in response.body) GitHubErrorKind.CONFLICT else GitHubErrorKind.UNKNOWN
        else -> GitHubErrorKind.UNKNOWN
    }

    private fun <T> readField(read: () -> T): T = try {
        read()
    } catch (err: JSONException) {
        throw GitHubException(GitHubErrorKind.UNKNOWN, "Risposta GitHub incompleta", err)
    } catch (err: IllegalArgumentException) {
        throw GitHubException(GitHubErrorKind.UNKNOWN, "Contenuto base64 non valido", err)
    }

    private fun parseObject(response: Response): JSONObject = try {
        JSONObject(response.body)
    } catch (err: JSONException) {
        throw GitHubException(GitHubErrorKind.UNKNOWN, "Risposta GitHub non valida", err)
    }

    companion object {
        const val DEFAULT_TIMEOUT_MS = 30_000
        private const val API_VERSION = "2022-11-28"
        private const val USER_AGENT = "CommandQuiver-Android/0.1"
        private const val HTTP_UNPROCESSABLE = 422
        private const val HTTP_TOO_MANY_REQUESTS = 429
        private val HTTP_REDIRECTS = setOf(301, 302, 303, 307, 308)
        private val HTTP_OK_RANGE = 200..299
    }
}
