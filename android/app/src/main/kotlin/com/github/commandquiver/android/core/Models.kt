package com.github.commandquiver.android.core

/** Tipo di voce, con il valore scritto in vault.json dall'app desktop. */
enum class EntryType(val wire: String) {
    PROMPT("prompt"),
    SHELL("shell");

    companion object {
        // Come l'import del desktop: un tipo sconosciuto diventa prompt invece di far fallire la lettura
        fun fromWire(value: String?): EntryType = entries.firstOrNull { it.wire == value } ?: PROMPT
    }
}

/** Sezione condivisa col desktop, identificata dall'uuid. */
data class Section(
    val uuid: String,
    val name: String,
    val position: Int,
    val isDefault: Boolean,
)

/** Voce condivisa col desktop: i campi sono quelli che il sync del PC legge. */
data class Entry(
    val uuid: String,
    val name: String,
    val content: String,
    val type: EntryType,
    val tags: String,
    val sectionUuid: String,
    val createdAt: String,
    val updatedAt: String,
)

/** Libreria letta da vault.json, già senza le entità cancellate. */
data class Library(
    val sections: List<Section>,
    val entries: List<Entry>,
) {
    companion object {
        val EMPTY = Library(sections = emptyList(), entries = emptyList())
    }
}

/** vault.json non leggibile o in un formato più recente di quello che l'app conosce. */
class VaultFormatException(message: String, cause: Throwable? = null) : Exception(message, cause)
