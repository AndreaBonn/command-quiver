package com.github.commandquiver.android.sync

import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import java.net.InetSocketAddress
import java.util.Base64
import org.json.JSONObject

/**
 * Finto GitHub su HTTP vero: la Contents API di un solo repo, con lo sha che cambia a ogni
 * scrittura e il 409 quando lo sha inviato non è quello corrente, come il servizio reale.
 */
class FakeGitHub(private val token: String = TOKEN) : AutoCloseable {

    val files = mutableMapOf<String, String>()
    var lastHeaders: Map<String, String> = emptyMap()
    var lastMessage: String? = null
    var putResponse: Triple<Int, Map<String, String>, String>? = null
    var onRequest: (() -> Unit)? = null

    /** Falso = repo inesistente o senza accesso per il token: GitHub risponde 404 su ogni indirizzo. */
    var repoExists = true
    var putCount = 0
        private set

    /** PUT ricevuti, anche quelli rifiutati per sha superato. */
    var putAttempts = 0
        private set

    /** Risposta forzata alla prossima richiesta: status, header e body come li manderebbe GitHub. */
    var nextResponse: Triple<Int, Map<String, String>, String>? = null

    /** Prima di rispondere a un PUT, simula un'altra scrittura arrivata nel frattempo. */
    var beforePut: (() -> Unit)? = null

    private var revision = 0
    private var lastBody = ByteArray(0)
    private val shas = mutableMapOf<String, String>()
    private val server: HttpServer = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)

    val baseUrl: String get() = "http://127.0.0.1:${server.address.port}"

    init {
        server.createContext("/") { handle(it) }
        server.start()
    }

    /** Scrittura fatta da un altro dispositivo, fuori dal client sotto test. */
    fun write(path: String, content: String) {
        files[path] = content
        shas[path] = "sha-${++revision}"
    }

    fun delete(path: String) {
        files.remove(path)
        shas.remove(path)
    }

    // Un solo thread alla volta, come la serializzazione degli sha su GitHub
    @Synchronized
    private fun handle(exchange: HttpExchange) {
        lastBody = exchange.requestBody.readBytes()
        lastHeaders = exchange.requestHeaders.entries.associate { it.key.lowercase() to it.value.first() }
        onRequest?.invoke()
        nextResponse?.also { nextResponse = null }?.let { (status, headers, body) ->
            headers.forEach { (name, value) -> exchange.responseHeaders.add(name, value) }
            return reply(exchange, status = status, body = body)
        }
        if (exchange.requestHeaders.getFirst("Authorization") != "Bearer $token") {
            return reply(exchange, status = 401, body = "{\"message\":\"Bad credentials\"}")
        }
        val path = exchange.requestURI.path
        if (!repoExists) return reply(exchange, status = 404, body = "{\"message\":\"Not Found\"}")
        val contents = Regex("^/repos/$OWNER/$REPO/contents/(.+)$").find(path)?.groupValues?.get(1)
        when {
            path == "/repos/$OWNER/$REPO" -> reply(exchange, status = 200, body = "{\"id\":1}")
            contents == null -> reply(exchange, status = 404, body = "{}")
            exchange.requestMethod == "GET" -> get(exchange, contents)
            exchange.requestMethod == "PUT" -> put(exchange, contents)
            else -> reply(exchange, status = 405, body = "{}")
        }
    }

    private fun get(exchange: HttpExchange, path: String) {
        val content = files[path] ?: return reply(exchange, status = 404, body = "{}")
        // GitHub spezza il base64 su righe da 60 caratteri
        val encoded = Base64.getEncoder().encodeToString(content.toByteArray()).chunked(60).joinToString("\n")
        val body = JSONObject().put("content", encoded).put("encoding", "base64").put("sha", shas[path])
        reply(exchange, status = 200, body = body.toString())
    }

    private fun put(exchange: HttpExchange, path: String) {
        putAttempts++
        putResponse?.also { putResponse = null }?.let { (status, headers, body) ->
            headers.forEach { (name, value) -> exchange.responseHeaders.add(name, value) }
            return reply(exchange, status = status, body = body)
        }
        beforePut?.also { beforePut = null }?.invoke()
        val request = JSONObject(String(lastBody))
        lastMessage = request.getString("message")
        val sent = request.optString("sha")
        val current = shas[path]
        if (current == null && sent.isNotEmpty()) return reply(exchange, status = 404, body = "{}")
        if (current != null && sent.isEmpty()) {
            return reply(exchange, status = 422, body = "{\"message\":\"Invalid request.\\n\\n\\\"sha\\\" wasn't supplied.\"}")
        }
        if (current != null && sent != current) return reply(exchange, status = 409, body = "{}")
        putCount++
        write(path, String(Base64.getMimeDecoder().decode(request.getString("content"))))
        reply(exchange, status = 200, body = JSONObject().put("content", JSONObject().put("sha", shas[path])).toString())
    }

    private fun reply(exchange: HttpExchange, status: Int, body: String) {
        val bytes = body.toByteArray()
        exchange.sendResponseHeaders(status, if (bytes.isEmpty()) -1 else bytes.size.toLong())
        exchange.responseBody.use { it.write(bytes) }
    }

    override fun close() = server.stop(0)

    companion object {
        const val TOKEN = "test-token"
        const val OWNER = "bonn"
        const val REPO = "vault"
        val TARGET = RepoTarget(owner = OWNER, repo = REPO, path = "vault.json")
    }
}
