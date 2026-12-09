package com.github.commandquiver.android.core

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
        val updatedAt = monotonicStamp(previous = entry.optString("updated_at"), now = now)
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
        val entry = requireNotNull(byUuid(result, "entries")[uuid]) { "Voce $uuid non trovata" }
        result.put("entries", filtered(result.getJSONArray("entries"), uuid))
        val tombstones = filtered(result.optJSONArray("tombstones") ?: JSONArray(), uuid)
        // Il merge fa vincere la tombstone solo se strettamente più recente: con un updated_at nel futuro
        // (orologio del PC avanti) un deleted_at = now perderebbe e la voce tornerebbe al sync
        val deletedAt = monotonicStamp(previous = entry.optString("updated_at"), now = now)
        tombstones.put(JSONObject().put("uuid", uuid).put("entity_type", "entry").put("deleted_at", deletedAt))
        return result.put("tombstones", tombstones)
    }

    /**
     * Copia di [working] con una sezione nuova in coda, con i campi del desktop (`icon` "folder", non predefinita).
     *
     * @throws IllegalArgumentException nome vuoto
     */
    fun createSection(working: JSONObject, uuid: String, name: String, now: String): JSONObject {
        require(name.isNotBlank()) { "Il nome della sezione è vuoto" }
        val result = copy(working)
        val sections = result.optJSONArray("sections") ?: JSONArray().also { result.put("sections", it) }
        val maxPosition = (0 until sections.length()).maxOfOrNull { sections.getJSONObject(it).optInt("position", -1) }
        sections.put(
            JSONObject().put("uuid", uuid).put("name", name.trim()).put("icon", "folder")
                .put("position", (maxPosition ?: -1) + 1).put("is_default", 0).put("updated_at", now),
        )
        return result
    }

    /**
     * Copia di [working] con la sezione [uuid] rinominata; `updated_at` monotono come in [updateEntry],
     * campi sconosciuti conservati.
     *
     * @throws IllegalArgumentException nome vuoto o sezione assente
     */
    fun renameSection(working: JSONObject, uuid: String, name: String, now: String): JSONObject {
        require(name.isNotBlank()) { "Il nome della sezione è vuoto" }
        val result = copy(working)
        val section = byUuid(result, "sections")[uuid] ?: throw IllegalArgumentException("Sezione $uuid non trovata")
        section.put("name", name.trim())
            .put("updated_at", monotonicStamp(previous = section.optString("updated_at"), now = now))
        return result
    }

    /**
     * Copia di [working] senza la sezione [uuid] e con la sua tombstone. Le voci restano invariate: con la
     * sezione sparita finiscono nella predefinita (`LibraryFilter`), come sul desktop.
     *
     * @throws IllegalArgumentException sezione assente o predefinita
     */
    fun deleteSection(working: JSONObject, uuid: String, now: String): JSONObject {
        val result = copy(working)
        val section = byUuid(result, "sections")[uuid] ?: throw IllegalArgumentException("Sezione $uuid non trovata")
        require(section.optInt("is_default", 0) == 0) { "La sezione predefinita non si elimina" }
        result.put("sections", filtered(result.getJSONArray("sections"), uuid))
        val tombstones = filtered(result.optJSONArray("tombstones") ?: JSONArray(), uuid)
        tombstones.put(JSONObject().put("uuid", uuid).put("entity_type", "section")
            .put("deleted_at", monotonicStamp(previous = section.optString("updated_at"), now = now)))
        return result.put("tombstones", tombstones)
    }

    /**
     * Copia di [working] in cui ogni sezione nata sul telefono (assente da [base]) con lo stesso nome, senza
     * distinguere maiuscole, di una sezione di [remote] con uuid diverso è tolta: le sue voci passano all'uuid
     * remoto, con `updated_at` monotono. Come l'adozione dell'uuid sul desktop (B1), ma senza toccare il remoto:
     * il merge LWW lascerebbe due sezioni omonime, che il desktop rifiuta di creare.
     * Se il remoto ha già lo stesso uuid (un giro interrotto l'ha inviata) non è un'omonima, e non lo è
     * nemmeno una sezione remota eliminata sul telefono (tombstone nel working): quella ricreata resta sua.
     */
    fun adoptSameNameSections(base: JSONObject, working: JSONObject, remote: JSONObject, now: String): JSONObject {
        val result = copy(working)
        val baseUuids = byUuid(base, "sections").keys
        val remoteSections = byUuid(remote, "sections")
        // Un'omonima eliminata sul telefono ha la tombstone nel working: adottarla farebbe sparire la sezione nuova
        val deletedLocally = byUuid(working, "tombstones").keys
        val remoteByName = remoteSections.values.filter { it.getString("uuid") !in deletedLocally }
            .associateBy { nameKey(it) }
        val adopted = byUuid(result, "sections").filter { (uuid, section) ->
            val twin = remoteByName[nameKey(section)]
            uuid !in baseUuids && uuid !in remoteSections && twin != null
        }.mapValues { (_, section) -> remoteByName.getValue(nameKey(section)).getString("uuid") }
        if (adopted.isEmpty()) return result
        val sections = JSONArray()
        val current = result.getJSONArray("sections")
        for (i in 0 until current.length()) if (current.getJSONObject(i).getString("uuid") !in adopted) sections.put(current.getJSONObject(i))
        result.put("sections", sections)
        val entries = result.optJSONArray("entries") ?: JSONArray()
        for (i in 0 until entries.length()) {
            val entry = entries.getJSONObject(i)
            val target = adopted[entry.optString("section_uuid")] ?: continue
            entry.put("section_uuid", target).put("updated_at", monotonicStamp(previous = entry.optString("updated_at"), now = now))
        }
        return result
    }

    private fun nameKey(section: JSONObject) = SectionRules.foldCase(section.optString("name").trim())

    // max(now, precedente + 1 ms): un orologio indietro non perde il LWW
    private fun monotonicStamp(previous: String, now: String): String {
        val floor = Timestamps.parse(previous).plus(MIN_BUMP)
        return if (Timestamps.parse(now).isBefore(floor)) Timestamps.formatUtc(floor) else now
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
