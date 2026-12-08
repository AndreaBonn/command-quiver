package com.github.commandquiver.android.core

/**
 * Funzioni pure di presentazione, allineate a `command_quiver/core/presentation.py` e `repo_ref.py`.
 *
 * Divergenze note e accettate: `lines()` non spezza sui separatori Unicode rari che `splitlines`
 * riconosce, e i tag duplicati si confrontano con `lowercase` invece di `casefold`.
 */
object Presentation {

    const val NAME_MAX_LENGTH = 100
    const val PREVIEW_MAX_LENGTH = 90
    private const val ELLIPSIS = "…"
    private const val LINE_BREAK_MARK = " ↵ "

    // Regole GitHub: owner senza punti, così "github.com/owner" non passa per owner/repo
    private const val OWNER = "[A-Za-z0-9-]+"
    private const val NAME = "[A-Za-z0-9_.-]+"
    private val REPO_PATTERNS = listOf(
        Regex("^(?:https?://)?(?:www\\.)?github\\.com/($OWNER)/($NAME)(?:/.*)?$"),
        Regex("^git@github\\.com:($OWNER)/($NAME)$"),
        Regex("^($OWNER)/($NAME)$"),
    )

    // Lunghezze in code point come le stringhe Python: un'emoji conta uno e non viene spezzata
    private fun truncate(text: String, maxLength: Int): String {
        if (text.codePointCount(0, text.length) <= maxLength) return text
        return text.substring(0, text.offsetByCodePoints(0, maxLength - 1)) + ELLIPSIS
    }

    /** Prima riga non vuota, usata come nome quando l'utente non lo scrive. */
    fun nameFromContent(content: String): String =
        content.lines().map { it.trim() }.firstOrNull { it.isNotEmpty() }
            ?.let { truncate(text = it, maxLength = NAME_MAX_LENGTH) }
            .orEmpty()

    /** Anteprima su una riga: righe unite dal simbolo di a capo, poi troncata. */
    fun preview(content: String, maxLength: Int = PREVIEW_MAX_LENGTH): String =
        truncate(
            text = content.trim().lines().map { it.trim() }.filter { it.isNotEmpty() }
                .joinToString(LINE_BREAK_MARK),
            maxLength = maxLength,
        )

    /** Tag da stringa separata da virgole: senza vuoti e senza duplicati (maiuscole ignorate). */
    fun splitTags(text: String): List<String> {
        val seen = mutableSetOf<String>()
        return text.split(",").map { it.trim() }
            .filter { it.isNotEmpty() && seen.add(it.lowercase()) }
    }

    fun joinTags(tags: List<String>): String = tags.joinToString(", ")

    /** Owner e nome del repo da "owner/repo", URL https o indirizzo SSH; null se non è un repo. */
    fun parseRepoRef(text: String): Pair<String, String>? {
        val cleaned = text.trim().trimEnd('/')
        for (pattern in REPO_PATTERNS) {
            val match = pattern.matchEntire(cleaned) ?: continue
            val repo = match.groupValues[2].removeSuffix(".git")
            return if (repo.isEmpty()) null else match.groupValues[1] to repo
        }
        return null
    }
}
