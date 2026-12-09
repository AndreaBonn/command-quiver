package com.github.commandquiver.android.core

import java.time.Instant
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

/**
 * Port di `command_quiver/core/sync_merge.py::merge_states`, verificato dai vector condivisi in
 * `tests/fixtures/sync_vectors`. Lavora su `JSONObject` e tiene l'oggetto intero della versione
 * vincente, così i campi sconosciuti (per esempio `icon` delle sezioni) arrivano al file remoto.
 */
object SyncMerge {

    /** Oltre questa età una tombstone non si propaga più né si conserva nel vault. */
    const val TOMBSTONE_MAX_AGE_DAYS = 90L

    /** Cancellazioni unite per uuid: resta la più recente, a parità la locale. */
    fun mergeTombstones(local: JSONObject, remote: JSONObject, localZone: ZoneId): Map<String, JSONObject> {
        val merged = LinkedHashMap<String, JSONObject>()
        for (item in objects(local, "tombstones") + objects(remote, "tombstones")) {
            val uuid = item.getString("uuid")
            val current = merged[uuid]
            if (current == null || deletedAt(item, localZone) > deletedAt(current, localZone)) merged[uuid] = item
        }
        return merged
    }

    /** True solo per una cancellazione strettamente più recente dell'entità: il pareggio la conserva. */
    fun tombstoneWins(entity: JSONObject, tombstone: JSONObject?, localZone: ZoneId): Boolean =
        tombstone != null && deletedAt(tombstone, localZone) > updatedAt(entity, localZone)

    /** Versioni last-write-wins delle entità non cancellate; a parità vince la locale. */
    fun mergeEntities(
        local: Map<String, JSONObject>,
        remote: Map<String, JSONObject>,
        tombstones: Map<String, JSONObject>,
        localZone: ZoneId,
    ): Map<String, JSONObject> {
        val merged = LinkedHashMap<String, JSONObject>()
        // Prima l'ordine del remoto, poi le voci nuove: il file su GitHub cambia solo dove serve
        for (uuid in remote.keys + local.keys) {
            val mine = local[uuid]
            val theirs = remote[uuid]
            val candidate = mine ?: theirs ?: continue
            if (tombstoneWins(candidate, tombstones[uuid], localZone)) continue
            merged[uuid] = if (mine != null && theirs != null) {
                if (updatedAt(mine, localZone) >= updatedAt(theirs, localZone)) mine else theirs
            } else {
                candidate
            }
        }
        return merged
    }

    /** Stato unificato pronto per il PUT; [now] è fornito dal chiamante, come nel desktop. */
    fun mergeStates(
        local: JSONObject,
        remote: JSONObject,
        now: String,
        localZone: ZoneId = ZoneId.systemDefault(),
    ): JSONObject = try {
        val tombstones = mergeTombstones(local = local, remote = remote, localZone = localZone)
        val result = JSONObject()
            .put("format_version", VaultCodec.FORMAT_VERSION)
            .put("last_modified", now)
        for (category in listOf("sections", "entries")) {
            val entities = mergeEntities(
                local = byUuid(local, category),
                remote = byUuid(remote, category),
                tombstones = tombstones,
                localZone = localZone,
            )
            result.put(category, JSONArray(entities.values.toList()))
        }
        // Le scadute si tolgono dopo averle applicate alle entità, altrimenti il vault crescerebbe senza limite
        val cutoff = Timestamps.parse(value = now, localZone = localZone).minus(TOMBSTONE_MAX_AGE_DAYS, ChronoUnit.DAYS)
        val alive = tombstones.values.filter { deletedAt(it, localZone) >= cutoff }
        result.put("tombstones", JSONArray(alive))
    } catch (err: JSONException) {
        throw VaultFormatException("Stato di sync con voci o tombstone incomplete", err)
    }

    // Chiave assente = tombstone incompleta (Python: KeyError), da segnalare; null resta "assente" come in Python
    private fun deletedAt(tombstone: JSONObject, zone: ZoneId): Instant {
        if (!tombstone.has("deleted_at")) throw JSONException("Tombstone senza deleted_at")
        return Timestamps.parse(text(tombstone, "deleted_at"), zone)
    }

    private fun updatedAt(entity: JSONObject, zone: ZoneId) = Timestamps.parse(text(entity, "updated_at"), zone)

    // optString di un null JSON restituisce la parola "null" sul dispositivo: un timestamp nullo vale "assente"
    private fun text(json: JSONObject, key: String): String? = if (json.isNull(key)) null else json.optString(key)

    private fun byUuid(state: JSONObject, category: String): Map<String, JSONObject> =
        objects(state, category).associateBy { it.getString("uuid") }

    private fun objects(state: JSONObject, key: String): List<JSONObject> {
        val array = state.optJSONArray(key) ?: return emptyList()
        return (0 until array.length()).map { array.getJSONObject(it) }
    }
}
