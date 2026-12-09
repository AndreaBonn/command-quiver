package com.github.commandquiver.android.core

import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import org.json.JSONTokener

/** Perché un file non è un export leggibile; `wire` è la categoria scritta nei vector condivisi. */
enum class ImportErrorKind(val wire: String) {
    INVALID_JSON("invalid_json"),
    UNKNOWN_FORMAT("unknown_format"),
    NOT_A_LIST("not_a_list"),
    NO_VALID_ENTRIES("no_valid_entries"),
}

/** Il file non è un export di Command Quiver leggibile. */
class InvalidExportException(val kind: ImportErrorKind, cause: Throwable? = null) : Exception(kind.wire, cause)

/** Voce letta da un file di export, già normalizzata come fa l'import del desktop. */
data class ImportedEntry(
    val name: String,
    val content: String,
    val type: EntryType,
    val tags: String,
    val sectionName: String,
)

/**
 * File di import/export della libreria, nello stesso formato del desktop
 * (`command_quiver/core/library_io.py` e `db/entry_import.py`).
 *
 * Le regole di lettura sono fissate dai vector in tests/fixtures/library_io, che esegue anche pytest.
 */
object LibraryIo {

    const val EXPORT_FORMAT = "command-quiver-export"
    const val EXPORT_VERSION = 1
    const val MAX_FIELD_LENGTH = 100_000
    const val DEFAULT_SECTION_NAME = "Generale"
    private const val JSON_INDENT = 2

    /**
     * Voci di un file di export; accetta anche una lista nuda di voci.
     *
     * @throws InvalidExportException JSON non valido, formato sconosciuto o nessuna voce con nome e contenuto.
     */
    fun parseImport(text: String): List<ImportedEntry> {
        val items = itemsOf(root = parseJson(text))
        val entries = (0 until items.length()).mapNotNull { normalize(items.opt(it)) }
        if (entries.isEmpty()) throw InvalidExportException(ImportErrorKind.NO_VALID_ENTRIES)
        return entries
    }

    /** Testo del file di export, con le voci dalla più vecchia alla più recente come fa il PC. */
    fun serializeExport(library: Library): String {
        val defaultName = library.sections.firstOrNull { it.isDefault }?.name ?: DEFAULT_SECTION_NAME
        val sectionNames = library.sections.associate { it.uuid to it.name }
        val entries = JSONArray()
        library.entries.sortedBy { Timestamps.parse(value = it.createdAt) }.forEach { entry ->
            entries.put(
                JSONObject()
                    .put("name", entry.name)
                    .put("content", entry.content)
                    .put("type", entry.type.wire)
                    .put("tags", entry.tags)
                    // Una voce con la sezione sparita non si perde: va nella predefinita, come il LEFT JOIN del PC
                    .put("section_name", sectionNames[entry.sectionUuid] ?: defaultName),
            )
        }
        val payload = JSONObject()
            .put("format", EXPORT_FORMAT)
            .put("version", EXPORT_VERSION)
            .put("entries", entries)
        return payload.toString(JSON_INDENT) + "\n"
    }

    private fun parseJson(text: String): Any {
        try {
            val tokener = JSONTokener(text)
            val value = tokener.nextValue()
            // Come json.loads: dopo il documento può esserci solo spazio bianco
            if (tokener.nextClean() != Char.MIN_VALUE) throw JSONException("testo dopo il documento")
            // Una parola nuda (o un numero malformato) JSONTokener la legge come stringa, json.loads no
            if (value is String && !text.trimStart().startsWith('"')) throw JSONException("stringa senza virgolette")
            return value
        } catch (err: JSONException) {
            throw InvalidExportException(ImportErrorKind.INVALID_JSON, err)
        }
    }

    private fun itemsOf(root: Any): JSONArray {
        val data = if (root is JSONObject) {
            if (root.opt("format") != EXPORT_FORMAT) throw InvalidExportException(ImportErrorKind.UNKNOWN_FORMAT)
            root.opt("entries")
        } else {
            root
        }
        return data as? JSONArray ?: throw InvalidExportException(ImportErrorKind.NOT_A_LIST)
    }

    /** Null se la voce non ha nome e contenuto testuali non vuoti. */
    private fun normalize(item: Any?): ImportedEntry? {
        if (item !is JSONObject) return null
        val name = (item.opt("name") as? String)?.trim().orEmpty()
        val content = (item.opt("content") as? String)?.trim().orEmpty()
        if (name.isEmpty() || content.isEmpty()) return null
        return ImportedEntry(
            name = truncate(name),
            content = truncate(content),
            type = EntryType.fromWire(item.opt("type") as? String),
            // I tag non si ripuliscono; un valore non testuale non ha una forma comune ai due linguaggi
            tags = truncate((item.opt("tags") as? String).orEmpty()),
            sectionName = (item.opt("section_name") as? String)?.trim().orEmpty().ifEmpty { DEFAULT_SECTION_NAME },
        )
    }

    // Python taglia per punti di codice: così un carattere fuori dal piano base non si spezza a metà
    private fun truncate(text: String): String =
        if (text.codePointCount(0, text.length) <= MAX_FIELD_LENGTH) {
            text
        } else {
            text.substring(0, text.offsetByCodePoints(0, MAX_FIELD_LENGTH))
        }
}
