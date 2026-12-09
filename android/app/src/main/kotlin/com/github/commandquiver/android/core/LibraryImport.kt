package com.github.commandquiver.android.core

import org.json.JSONArray
import org.json.JSONObject

/** Esito dell'import: il nuovo stato del vault e quante voci vi sono entrate. */
data class ImportResult(val state: JSONObject, val imported: Int)

/**
 * Import di una libreria nel vault, come `import_entries` del desktop (`command_quiver/db/entry_import.py`):
 * sezioni cercate per nome senza distinguere maiuscole e create se mancano, uuid e timestamp nuovi per ogni voce.
 */
object LibraryImport {

    // Come il desktop: oltre il limite si importa il prefisso, il resto è scartato
    const val MAX_IMPORT_ENTRIES = 10_000

    /**
     * Copia di [working] con le voci di [items] (al più [MAX_IMPORT_ENTRIES], le prime) e le sezioni mancanti.
     * Le sezioni nuove si creano nell'ordine in cui compaiono, prima di qualsiasi voce.
     */
    fun apply(working: JSONObject, items: List<ImportedEntry>, newUuid: () -> String, now: String): ImportResult {
        val accepted = items.take(MAX_IMPORT_ENTRIES)
        var state = JSONObject(working.toString())
        val sectionUuids = sectionsByName(state)
        for (item in accepted) {
            val key = SectionRules.foldCase(item.sectionName)
            if (key in sectionUuids) continue
            val uuid = newUuid()
            state = VaultEdits.createSection(working = state, uuid = uuid, name = item.sectionName, now = now)
            sectionUuids[key] = uuid
        }
        val entries = state.optJSONArray("entries") ?: JSONArray().also { state.put("entries", it) }
        for (item in accepted) {
            entries.put(
                JSONObject().put("uuid", newUuid()).put("name", item.name).put("content", item.content)
                    .put("type", item.type.wire).put("tags", item.tags)
                    .put("section_uuid", sectionUuids.getValue(SectionRules.foldCase(item.sectionName)))
                    .put("created_at", now).put("updated_at", now),
            )
        }
        return ImportResult(state = state, imported = accepted.size)
    }

    private fun sectionsByName(state: JSONObject): MutableMap<String, String> {
        val sections = state.optJSONArray("sections") ?: return mutableMapOf()
        return (0 until sections.length()).map { sections.getJSONObject(it) }
            .associate { SectionRules.foldCase(it.optString("name").trim()) to it.getString("uuid") }
            .toMutableMap()
    }
}
