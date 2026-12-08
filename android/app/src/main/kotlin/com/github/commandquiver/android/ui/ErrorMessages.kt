package com.github.commandquiver.android.ui

import android.content.res.Resources
import com.github.commandquiver.android.R
import com.github.commandquiver.android.core.VaultFormatException
import com.github.commandquiver.android.sync.GitHubErrorKind
import com.github.commandquiver.android.sync.GitHubException
import com.github.commandquiver.android.sync.SyncNotConfiguredException

/** Messaggio per l'utente: una causa che può correggere, mai lo stack trace. */
fun errorMessage(resources: Resources, error: Throwable): String {
    val id = when (error) {
        is SyncNotConfiguredException -> R.string.error_not_configured
        is VaultFormatException -> R.string.error_format
        is GitHubException -> when (error.kind) {
            GitHubErrorKind.BAD_TOKEN -> R.string.error_bad_token
            GitHubErrorKind.FORBIDDEN -> R.string.error_forbidden
            GitHubErrorKind.NOT_FOUND -> R.string.error_not_found
            GitHubErrorKind.MOVED -> R.string.error_moved
            GitHubErrorKind.CONFLICT -> R.string.error_conflict
            GitHubErrorKind.RATE_LIMITED -> R.string.error_rate_limited
            GitHubErrorKind.NETWORK -> R.string.error_network
            GitHubErrorKind.TOO_LARGE -> R.string.error_too_large
            GitHubErrorKind.UNKNOWN -> null
        }
        else -> null
    }
    return if (id != null) resources.getString(id) else resources.getString(R.string.error_unknown, error.message.orEmpty())
}
