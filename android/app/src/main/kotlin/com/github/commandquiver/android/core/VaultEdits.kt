package com.github.commandquiver.android.core

import com.github.commandquiver.android.sync.EntryDraft
import org.json.JSONArray
import org.json.JSONObject
import java.time.Duration

/**
 * Confronto fra stati del vault: cosa il telefono ha cambiato rispetto all'ultima copia del remoto
 * e se un merge ha fatto sparire, senza una tombstone, qualcosa che il remoto aveva.
 */
object VaultEdits {

    private val ENTITY_CATEGORIES = listOf("sections", "entries")

    // Il merge LWW confronta updated_at: una modifica deve risultare sempre più recente della versione precedente
    private val MIN_BUMP: Duration = Duration.ofMillis(1)

    /**
     * Copia di [working] con la voce [uuid] riscritta dalla bozza. Conserva `uuid`, `created_at` e i campi
     * sconosciuti; `updated_at` è `max(now, vecchio + 1 ms)`, così un orologio indietro non perde il LWW.
     *
     * @throws IllegalArgumentException contenuto vuoto o voce assente
     */
    fun updateEntry(working: JSONObject, uuid: String, draft: EntryDraft, now: String): JSONObject {
        require(draft.content.isNotBlank()) { "Il contenuto della voce è vuoto" }
        val result = copy(working)
        val entry = byUuid(result, "entries")[uuid] ?: throw IllegalArgumentException("Voce $uuid non trovata")
        val previous = Timestamps.parse(entry.optString("updated_at"))
        val floor = previous.plus(MIN_BUMP)
        val updatedAt = if (Timestamps.parse(now).isBefore(floor)) Timestamps.formatUtc(floor) else now
        entry.put("name", draft.name.trim().ifEmpty { Presentation.nameFromContent(draft.content) })
            .put("content", draft.content)
            .put("type", draft.type.wire)
            .put("tags", Presentation.joinTags(Presentation.splitTags(draft.tags)))
            .put("section_uuid", draft.sectionUuid)
            .put("updated_at", updatedAt)
        return result
    }

    /**
     * Copia di [working] senza la voce [uuid] e con la sua tombstone, sempre: come il desktop, anche per
     * una voce mai inviata (il remoto potrebbe averla già ricevuta da un giro interrotto).
     *
     * @throws IllegalArgumentException voce assente
     */
    fun deleteEntry(working: JSONObject, uuid: String, now: String): JSONObject {
        val result = copy(working)
        require(uuid in byUuid(result, "entries")) { "Voce $uuid non trovata" }
        result.put("entries", filtered(result.getJSONArray("entries"), uuid))
        val tombstones = filtered(result.optJSONArray("tombstones") ?: JSONArray(), uuid)
        tombstones.put(JSONObject().put("uuid", uuid).put("entity_type", "entry").put("deleted_at", now))
        return result.put("tombstones", tombstones)
    }

    private fun copy(state: JSONObject) = JSONObject(state.toString())

    private fun filtered(array: JSONArray, excludedUuid: String): JSONArray = JSONArray().also { out ->
        for (i in 0 until array.length()) {
            if (array.getJSONObject(i).getString("uuid") != excludedUuid) out.put(array.getJSONObject(i))
        }
    }

    /** Uuid di entità diverse dalla base o assenti da essa, più le tombstone assenti dalla base. */
    fun changedUuids(base: JSONObject, working: JSONObject): Set<String> {
        val changed = mutableSetOf<String>()
        for (category in ENTITY_CATEGORIES) {
            val baseItems = byUuid(base, category).mapValues { plain(it.value) }
            for ((uuid, item) in byUuid(working, category)) {
                if (baseItems[uuid] != plain(item)) changed += uuid
            }
        }
        changed += byUuid(working, "tombstones").keys - byUuid(base, "tombstones").keys
        return changed
    }

    /**
     * Rifiuta un merge che toglie un'entità del remoto senza lasciare una tombstone.
     * Una tombstone già presente nel remoto basta: l'ha decisa un altro dispositivo e il merge
     * la scarta solo per l'età (come il desktop), quindi non è una perdita introdotta qui.
     */
    fun checkNoSilentLoss(remote: JSONObject, merged: JSONObject) {
        val covered = byUuid(merged, "tombstones").keys + byUuid(remote, "tombstones").keys
        for (category in ENTITY_CATEGORIES) {
            val kept = byUuid(merged, category).keys
            val lost = byUuid(remote, category).keys.firstOrNull { it !in kept && it !in covered }
            if (lost != null) throw VaultFormatException("Il merge perderebbe $lost senza una tombstone")
        }
    }

    // Confronto per valore e senza ordine delle chiavi: JSONObject.equals è per identità
    private fun plain(value: Any?): Any? = when (value) {
        is JSONObject -> value.keys().asSequence().associateWith { plain(value.get(it)) }
        is JSONArray -> (0 until value.length()).map { plain(value.get(it)) }
        else -> value
    }

    private fun byUuid(state: JSONObject, category: String): Map<String, JSONObject> {
        val array = state.optJSONArray(category) ?: return emptyMap()
        return (0 until array.length()).map { array.getJSONObject(it) }.associateBy { it.getString("uuid") }
    }
}
