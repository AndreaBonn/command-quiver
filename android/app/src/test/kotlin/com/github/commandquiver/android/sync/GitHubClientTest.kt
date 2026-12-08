package com.github.commandquiver.android.sync

import com.github.commandquiver.android.sync.FakeGitHub.Companion.TARGET
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

class GitHubClientTest {

    private val github = FakeGitHub()
    private val client = GitHubClient(baseUrl = github.baseUrl, token = FakeGitHub.TOKEN)

    @After
    fun tearDown() = github.close()

    private fun assertFailsWith(kind: GitHubErrorKind, block: () -> Unit) {
        try {
            block()
            fail("attesa GitHubException $kind")
        } catch (err: GitHubException) {
            assertEquals(kind, err.kind)
        }
    }

    @Test
    fun getFile_missingFileReturnsNull() {
        assertNull(client.getFile(TARGET))
    }

    @Test
    fun getFile_decodesMultilineBase64Utf8() {
        val content = "{\"name\": \"perché ↵ " + "x".repeat(200) + "\"}"
        github.write("vault.json", content)
        val file = client.getFile(TARGET)!!
        assertEquals(content, file.content)
        assertEquals("sha-1", file.sha)
    }

    @Test
    fun putFile_createsThenUpdatesWithCurrentSha() {
        val created = client.putFile(TARGET, content = "uno", sha = "", message = "m")
        val updated = client.putFile(TARGET, content = "due", sha = created, message = "m")
        assertEquals("due", github.files["vault.json"])
        assertEquals("sha-2", updated)
    }

    @Test
    fun putFile_staleShaIsConflict() {
        github.write("vault.json", "uno")
        github.write("vault.json", "due")
        assertFailsWith(GitHubErrorKind.CONFLICT) { client.putFile(TARGET, content = "tre", sha = "sha-1", message = "m") }
        assertEquals("due", github.files["vault.json"])
    }

    @Test
    fun putFile_missingShaOnExistingFileIsConflict() {
        github.write("vault.json", "uno")
        assertFailsWith(GitHubErrorKind.CONFLICT) { client.putFile(TARGET, content = "due", sha = "", message = "m") }
    }

    @Test
    fun wrongTokenIsBadToken() {
        val stranger = GitHubClient(baseUrl = github.baseUrl, token = "sbagliato")
        assertFailsWith(GitHubErrorKind.BAD_TOKEN) { stranger.getFile(TARGET) }
    }

    @Test
    fun checkRepo_unknownRepoIsNotFound() {
        client.checkRepo(TARGET)
        assertFailsWith(GitHubErrorKind.NOT_FOUND) { client.checkRepo(TARGET.copy(repo = "altro")) }
    }

    @Test
    fun putFile_redirectIsMovedRepoNotSilentGet() {
        github.write("vault.json", "uno")
        github.nextResponse = Triple(301, mapOf("Location" to "${github.baseUrl}/repos/bonn/vault/contents/vault.json"), "")
        assertFailsWith(GitHubErrorKind.MOVED) { client.putFile(TARGET, content = "due", sha = "sha-1", message = "m") }
        assertEquals("uno", github.files["vault.json"])
    }

    @Test
    fun forbiddenTooLargeIsTooLarge() {
        github.nextResponse = Triple(403, emptyMap(), "{\"errors\":[{\"code\":\"too_large\"}]}")
        assertFailsWith(GitHubErrorKind.TOO_LARGE) { client.getFile(TARGET) }
    }

    @Test
    fun forbiddenWithExhaustedQuotaIsRateLimited() {
        github.nextResponse = Triple(403, mapOf("X-RateLimit-Remaining" to "0"), "{}")
        assertFailsWith(GitHubErrorKind.RATE_LIMITED) { client.getFile(TARGET) }
        github.nextResponse = Triple(429, mapOf("Retry-After" to "60"), "{}")
        assertFailsWith(GitHubErrorKind.RATE_LIMITED) { client.getFile(TARGET) }
    }

    @Test
    fun plainForbiddenIsForbidden() {
        github.nextResponse = Triple(403, emptyMap(), "{\"message\":\"Resource not accessible\"}")
        assertFailsWith(GitHubErrorKind.FORBIDDEN) { client.getFile(TARGET) }
    }

    @Test
    fun unprocessableWithoutShaIsNotConflict() {
        github.nextResponse = Triple(422, emptyMap(), "{\"message\":\"Invalid request. content is not valid Base64\"}")
        assertFailsWith(GitHubErrorKind.UNKNOWN) { client.putFile(TARGET, content = "x", sha = "", message = "m") }
    }

    @Test
    fun putWithShaOnDeletedFileIsConflict() {
        assertFailsWith(GitHubErrorKind.CONFLICT) { client.putFile(TARGET, content = "x", sha = "sha-9", message = "m") }
    }

    @Test
    fun serverErrorIsUnknown() {
        github.nextResponse = Triple(502, emptyMap(), "")
        assertFailsWith(GitHubErrorKind.UNKNOWN) { client.getFile(TARGET) }
    }

    @Test
    fun nonHttpBaseUrlIsUnknownNotRawException() {
        val broken = GitHubClient(baseUrl = "ftp://127.0.0.1", token = FakeGitHub.TOKEN)
        assertFailsWith(GitHubErrorKind.UNKNOWN) { broken.getFile(TARGET) }
        val malformed = GitHubClient(baseUrl = "nonunurl", token = FakeGitHub.TOKEN)
        assertFailsWith(GitHubErrorKind.UNKNOWN) { malformed.getFile(TARGET) }
    }

    @Test
    fun unreachableServerIsNetwork() {
        val port = github.baseUrl.substringAfterLast(':')
        github.close()
        val offline = GitHubClient(baseUrl = "http://127.0.0.1:$port", token = FakeGitHub.TOKEN, timeoutMs = 2_000)
        assertFailsWith(GitHubErrorKind.NETWORK) { offline.getFile(TARGET) }
    }

    @Test
    fun getFile_unresponsiveServerTimesOut() {
        val entered = CountDownLatch(1)
        val release = CountDownLatch(1)
        github.onRequest = { entered.countDown(); release.await() }
        val executor = Executors.newSingleThreadExecutor()
        try {
            val result = executor.submit<GitHubErrorKind> {
                try {
                    GitHubClient(github.baseUrl, FakeGitHub.TOKEN, timeoutMs = 200).getFile(TARGET)
                    throw AssertionError("Expected network error")
                } catch (err: GitHubException) { err.kind }
            }
            assertTrue(entered.await(2, TimeUnit.SECONDS))
            assertEquals(GitHubErrorKind.NETWORK, result.get(3, TimeUnit.SECONDS))
        } finally {
            release.countDown()
            executor.shutdownNow()
        }
    }

    @Test
    fun getFile_nonBase64EncodingIsTooLarge() {
        github.nextResponse = Triple(200, emptyMap(), """{"encoding":"none","content":"eA==","sha":"s"}""")
        assertFailsWith(GitHubErrorKind.TOO_LARGE) { client.getFile(TARGET) }
        github.write("vault.json", "x")
        assertEquals("x", client.getFile(TARGET)!!.content)
    }

    @Test
    fun getFile_invalidResponsesAreUnknown() {
        val bodies = listOf("<html>bad</html>",
            """{"encoding":"base64","content":"a","sha":"s"}""",
            """{"encoding":"base64","content":"eA=="}""")
        bodies.forEach { body ->
            github.nextResponse = Triple(200, emptyMap(), body)
            assertFailsWith(GitHubErrorKind.UNKNOWN) { client.getFile(TARGET) }
        }
        github.write("vault.json", "x")
        assertEquals("x", client.getFile(TARGET)!!.content)
    }

    @Test
    fun forbiddenWithRetryAfterIsRateLimited() {
        github.nextResponse = Triple(403, mapOf("Retry-After" to "60"), "{}")
        assertFailsWith(GitHubErrorKind.RATE_LIMITED) { client.getFile(TARGET) }
        github.nextResponse = Triple(403, emptyMap(), "{}")
        assertFailsWith(GitHubErrorKind.FORBIDDEN) { client.getFile(TARGET) }
    }

    @Test
    fun redirectsAreReportedAsMoved() {
        listOf(301, 307, 308).forEach { status ->
            github.nextResponse = Triple(status, mapOf("Location" to github.baseUrl), "")
            assertFailsWith(GitHubErrorKind.MOVED) { client.getFile(TARGET) }
        }
    }

    @Test
    fun requestsSendGitHubHeaders() {
        client.checkRepo(TARGET)
        assertEquals("CommandQuiver-Android/0.1", github.lastHeaders["user-agent"])
        assertEquals("application/vnd.github+json", github.lastHeaders["accept"])
    }
}
