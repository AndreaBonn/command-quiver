package com.github.commandquiver.android.core

import org.json.JSONArray
import org.json.JSONObject

/**
 * Confronto fra stati del vault: cosa il telefono ha cambiato rispetto all'ultima copia del remoto
 * e se un merge ha fatto sparire, senza una tombstone, qualcosa che il remoto aveva.
 */
object VaultEdits {

    private val ENTITY_CATEGORIES = listOf("sections", "entries")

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
