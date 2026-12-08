package com.github.commandquiver.android.ui

import androidx.test.platform.app.InstrumentationRegistry
import com.github.commandquiver.android.core.VaultFormatException
import com.github.commandquiver.android.sync.GitHubErrorKind
import com.github.commandquiver.android.sync.GitHubException
import com.github.commandquiver.android.sync.SyncNotConfiguredException
import org.junit.Assert.assertEquals
import org.junit.Test

class ErrorMessagesTest {

    private val resources = InstrumentationRegistry.getInstrumentation().targetContext.resources

    private fun messageFor(kind: GitHubErrorKind): String =
        errorMessage(resources, GitHubException(kind, "dettaglio tecnico"))

    @Test
    fun badToken_saysTokenIsInvalidOrExpired() {
        assertEquals("Token GitHub non valido o scaduto", messageFor(GitHubErrorKind.BAD_TOKEN))
    }

    @Test
    fun forbidden_saysContentsPermissionIsMissing() {
        assertEquals(
            "Il token non ha il permesso Contents su questo repository",
            messageFor(GitHubErrorKind.FORBIDDEN),
        )
    }

    @Test
    fun notFound_saysRepositoryIsNotVisible() {
        assertEquals("Repository non trovato, o il token non lo vede", messageFor(GitHubErrorKind.NOT_FOUND))
    }

    @Test
    fun moved_saysRepositoryWasRenamed() {
        assertEquals(
            "Il repository è stato rinominato o spostato: aggiorna le impostazioni",
            messageFor(GitHubErrorKind.MOVED),
        )
    }

    @Test
    fun conflict_saysDesktopIsWriting() {
        assertEquals(
            "Il PC sta scrivendo nello stesso momento: riprova tra poco",
            messageFor(GitHubErrorKind.CONFLICT),
        )
    }

    @Test
    fun rateLimited_saysTooManyRequests() {
        assertEquals(
            "Troppe richieste a GitHub: riprova tra qualche minuto",
            messageFor(GitHubErrorKind.RATE_LIMITED),
        )
    }

    @Test
    fun network_saysEntriesStayOnPhone() {
        assertEquals("Nessuna connessione: le voci restano sul telefono", messageFor(GitHubErrorKind.NETWORK))
    }

    @Test
    fun tooLarge_saysSyncFileExceedsOneMegabyte() {
        assertEquals(
            "Il file di sync supera 1 MB, GitHub non lo restituisce",
            messageFor(GitHubErrorKind.TOO_LARGE),
        )
    }

    @Test
    fun unknownKind_includesTechnicalDetail() {
        assertEquals("Errore imprevisto: dettaglio tecnico", messageFor(GitHubErrorKind.UNKNOWN))
    }

    @Test
    fun notConfigured_saysSyncIsNotConfigured() {
        assertEquals("Il sync non è configurato", errorMessage(resources, SyncNotConfiguredException()))
    }

    @Test
    fun formatError_saysFileIsNotReadable() {
        assertEquals(
            "Il file di sync non è leggibile o è di una versione più nuova dell'app",
            errorMessage(resources, VaultFormatException("x")),
        )
    }

    @Test
    fun otherThrowable_isReportedAsUnexpectedWithItsMessage() {
        assertEquals("Errore imprevisto: boom", errorMessage(resources, IllegalStateException("boom")))
    }
}
