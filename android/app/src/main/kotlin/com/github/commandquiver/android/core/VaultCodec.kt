package com.github.commandquiver.android.core

import java.time.Instant
import java.time.ZoneId
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

/**
 * Lettura e scrittura di vault.json, il file condiviso col sync del desktop
 * (`command_quiver/core/sync_merge.py`, FORMAT_VERSION = 1).
 *
 * Qui stanno lettura, validazione e scrittura del documento: l'unione fra stato locale e remoto
 * (last-write-wins, tombstone) è in [SyncMerge]. `mergePending` aggiunge una voce nuova a un
 * documento lasciando intatto il resto, campi sconosciuti compresi.
 */
object VaultCodec {

    const val FORMAT_VERSION = 1
    private const val JSON_INDENT = 2

    fun parseLibrary(json: String, localZone: ZoneId = ZoneId.systemDefault()): Library = try {
        readLibrary(root = parseRoot(json), localZone = localZone)
    } catch (err: JSONException) {
        // Un campo obbligatorio mancante (uuid) o del tipo sbagliato
        throw VaultFormatException("vault.json con voci o sezioni incomplete", err)
    }

    private fun readLibrary(root: JSONObject, localZone: ZoneId): Library {
        val tombstones = latestTombstones(root = root, localZone = localZone)
        fun isDeleted(uuid: String, updatedAt: String): Boolean {
            val deletedAt = tombstones[uuid] ?: return false
            // Come tombstone_wins del desktop: a parità vince l'entità
            return deletedAt > Timestamps.parse(value = updatedAt, localZone = localZone)
        }
        val sections = objects(root.optJSONArray("sections"))
            .filterNot { isDeleted(uuid = it.getString("uuid"), updatedAt = text(it, "updated_at")) }
            .map(::toSection)
            .sortedWith(compareBy<Section> { it.position }.thenBy { it.name.lowercase() })
        val entries = objects(root.optJSONArray("entries"))
            .map(::toEntry)
            .filterNot { isDeleted(uuid = it.uuid, updatedAt = it.updatedAt) }
        return Library(sections = sections, entries = entries)
    }

    /** vault.json con le voci in coda aggiunte; [remoteJson] null vuol dire che il file non esiste ancora. */
    fun mergePending(remoteJson: String?, pending: List<Entry>, now: String): String = try {
        appendPending(root = remoteJson?.let(::parseRoot) ?: emptyVault(), pending = pending, now = now)
    } catch (err: JSONException) {
        throw VaultFormatException("vault.json con voci o tombstone incomplete", err)
    }

    private fun appendPending(root: JSONObject, pending: List<Entry>, now: String): String {
        // parseRoot ha già garantito che "entries" sia un array
        val entries = root.getJSONArray("entries")
        val known = objects(entries).map { it.getString("uuid") }.toMutableSet()
        // Una tombstone su una voce del telefono vuol dire che era già arrivata al PC ed è stata cancellata lì
        known += objects(root.optJSONArray("tombstones")).map { it.getString("uuid") }
        pending.filter { known.add(it.uuid) }.forEach { entries.put(toJson(it)) }
        root.put("last_modified", now)
        return root.toString(JSON_INDENT)
    }

    fun encodeEntries(entries: List<Entry>): String =
        JSONArray().also { array -> entries.forEach { array.put(toJson(it)) } }.toString()

    fun decodeEntries(json: String): List<Entry> = try {
        objects(JSONArray(json)).map(::toEntry)
    } catch (err: JSONException) {
        throw VaultFormatException("Coda delle voci non leggibile", err)
    }

    /** Documento del vault come oggetto JSON, dopo gli stessi controlli di formato della lettura. */
    fun parseVault(json: String): JSONObject = parseRoot(json)

    /** Vault vuoto: base di un telefono che non ha ancora letto nulla dal remoto. */
    fun emptyVault(): JSONObject = JSONObject()
        .put("format_version", FORMAT_VERSION)
        .put("last_modified", "")
        .put("sections", JSONArray())
        .put("entries", JSONArray())
        .put("tombstones", JSONArray())

    /** Testo di vault.json pronto da scrivere. */
    fun encodeVault(state: JSONObject): String = state.toString(JSON_INDENT)

    private fun parseRoot(json: String): JSONObject {
        val root = try {
            JSONObject(json)
        } catch (err: JSONException) {
            throw VaultFormatException("vault.json non è JSON valido", err)
        }
        // Il desktop scrive sempre format_version e entries (anche vuota): senza, non è un vault
        // di Command Quiver e il telefono non deve leggerlo né scriverci dentro
        if (!root.has("format_version") || root.optJSONArray("entries") == null) {
            throw VaultFormatException("vault.json senza format_version o senza elenco delle voci")
        }
        val version = root.optInt("format_version", FORMAT_VERSION)
        if (version > FORMAT_VERSION) {
            // Scrivere un formato che non si conosce rischia di perdere dati: meglio fermarsi
            throw VaultFormatException("vault.json in formato $version, l'app conosce fino al $FORMAT_VERSION")
        }
        return root
    }

    private fun latestTombstones(root: JSONObject, localZone: ZoneId): Map<String, Instant> {
        val latest = mutableMapOf<String, Instant>()
        for (item in objects(root.optJSONArray("tombstones"))) {
            val at = Timestamps.parse(value = text(item, "deleted_at"), localZone = localZone)
            latest.merge(item.getString("uuid"), at) { old, new -> maxOf(old, new) }
        }
        return latest
    }

    private fun objects(array: JSONArray?): List<JSONObject> =
        if (array == null) emptyList() else (0 until array.length()).map { array.getJSONObject(it) }

    private fun toSection(json: JSONObject) = Section(
        uuid = json.getString("uuid"),
        name = text(json, "name"),
        position = json.optInt("position"),
        // Il desktop lo scrive come intero SQLite (0/1); si accetta anche un booleano
        isDefault = json.opt("is_default").let { it == true || it == 1 },
    )

    private fun toEntry(json: JSONObject) = Entry(
        uuid = json.getString("uuid"),
        name = text(json, "name"),
        content = text(json, "content"),
        type = EntryType.fromWire(text(json, "type")),
        tags = text(json, "tags"),
        sectionUuid = text(json, "section_uuid"),
        createdAt = text(json, "created_at"),
        updatedAt = text(json, "updated_at"),
    )

    // Sul dispositivo optString di un null JSON restituisce la parola "null": colonne SQLite nullable
    // del desktop (tags) finirebbero mostrate così
    private fun text(json: JSONObject, key: String): String = if (json.isNull(key)) "" else json.optString(key)

    private fun toJson(entry: Entry): JSONObject = JSONObject()
        .put("uuid", entry.uuid)
        .put("name", entry.name)
        .put("content", entry.content)
        .put("type", entry.type.wire)
        .put("tags", entry.tags)
        .put("created_at", entry.createdAt)
        .put("updated_at", entry.updatedAt)
        .put("section_uuid", entry.sectionUuid)
}
