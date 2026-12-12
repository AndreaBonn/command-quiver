package com.github.commandquiver.android.sync

import com.github.commandquiver.android.core.Entry
import com.github.commandquiver.android.core.Timestamps
import com.github.commandquiver.android.core.VaultCodec
import java.io.File
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.io.FileOutputStream
import java.util.concurrent.ConcurrentHashMap

/**
 * Stato locale in file privati dell'app: `vault.json` è la base (ultima copia del remoto),
 * `working.json` la base con le modifiche fatte sul telefono. `pending.json` è la vecchia coda
 * delle voci create qui: si legge ancora per la migrazione, ma non si cancella (lo farà il primo
 * sync riuscito, così un ritorno all'APK precedente non perde voci).
 * Le scritture passano da un file temporaneo e un rename, così un crash a metà non lascia un JSON troncato.
 */
class FileStore(private val dir: File) {

    /**
     * Lock condiviso da tutte le istanze sulla stessa cartella: lo stato vive nei file, quindi un
     * lock per istanza lascerebbe due repository (Activity e un worker) sovrascriversi la coda.
     */
    val lock: Any = LOCKS.computeIfAbsent(dir.canonicalPath) { Any() }

    /** Lock dell'intero giro di sync, distinto da [lock] perché il sync attende la rete. */
    val syncLock: Any = SYNC_LOCKS.computeIfAbsent(dir.canonicalPath) { Any() }

    fun readVault(): String? = File(dir, VAULT_FILE).takeIf { it.exists() }?.readText()

    fun writeVault(json: String) = writeAtomically(name = VAULT_FILE, text = json)

    /** Ora dell'ultimo sync riuscito, null se non ce n'è mai stato uno. */
    fun readLastSync(): String? = File(dir, LAST_SYNC_FILE).takeIf { it.exists() }?.readText()?.trim()?.ifEmpty { null }

    fun writeLastSync(timestamp: String) = writeAtomically(name = LAST_SYNC_FILE, text = timestamp)

    fun readPending(): List<Entry> =
        File(dir, PENDING_FILE).takeIf { it.exists() }?.readText()?.let(VaultCodec::decodeEntries).orEmpty()

    /**
     * Documento di lavoro. Se manca lo si ricava da base e coda (installazioni precedenti alla
     * migrazione, o primo avvio) e lo si scrive subito: da allora `pending.json` non conta più.
     * Con `working.json` già presente la coda non si rilegge, altrimenti le voci tornerebbero doppie.
     */
    fun readWorking(now: String = Timestamps.nowUtc()): String = synchronized(lock) {
        File(dir, WORKING_FILE).takeIf { it.exists() }?.readText()
            ?: VaultCodec.mergePending(remoteJson = readVault(), pending = readPending(), now = now)
                .also(::writeWorking)
    }

    fun writeWorking(json: String) = writeAtomically(name = WORKING_FILE, text = json)

    /**
     * Ordine personale delle voci (uuid -> posizione). Vive in `order.json`, fuori da `working.json`:
     * non entra nel vault né nel sync. Assente o illeggibile = nessun ordine.
     */
    fun readOrder(): Map<String, Int> = synchronized(lock) {
        val text = File(dir, ORDER_FILE).takeIf { it.exists() }?.readText() ?: return emptyMap()
        try {
            JSONObject(text).let { json -> json.keys().asSequence().associateWith { json.getInt(it) } }
        } catch (_: JSONException) {
            emptyMap()
        }
    }

    fun writeOrder(positions: Map<String, Int>) =
        writeAtomically(name = ORDER_FILE, text = JSONObject(positions).toString())

    /**
     * Voci preferite del telefono (uuid). Vivono in `favorites.json`, come [readOrder] fuori dal vault:
     * non si sincronizzano. Assente, illeggibile o non un array = nessun preferito; elementi non stringa saltati.
     */
    fun readFavorites(): Set<String> = synchronized(lock) {
        val text = File(dir, FAVORITES_FILE).takeIf { it.exists() }?.readText() ?: return emptySet()
        try {
            JSONArray(text).let { array -> (0 until array.length()).mapNotNull { array.opt(it) as? String }.toSet() }
        } catch (_: JSONException) {
            emptySet()
        }
    }

    /** Scrive [uuids] ordinati, così lo stesso insieme dà sempre gli stessi byte. */
    fun writeFavorites(uuids: Set<String>) =
        writeAtomically(name = FAVORITES_FILE, text = JSONArray(uuids.sorted()).toString())

    /**
     * Sposta un working illeggibile in [CORRUPT_WORKING_FILE], sostituendo una copia precedente:
     * i byte restano per un recupero a mano e il prossimo [readWorking] lo ricava da base e coda.
     */
    fun setAsideWorking(): Unit = synchronized(lock) {
        val corrupt = File(dir, CORRUPT_WORKING_FILE)
        corrupt.delete()
        if (!File(dir, WORKING_FILE).renameTo(corrupt)) {
            throw java.io.IOException("Impossibile spostare $WORKING_FILE")
        }
    }

    fun writePending(entries: List<Entry>) = writeAtomically(name = PENDING_FILE, text = VaultCodec.encodeEntries(entries))

    /** Toglie la vecchia coda, già confluita nel working e nel remoto. */
    fun deletePending() {
        File(dir, PENDING_FILE).delete()
    }

    // Sotto lock: il file temporaneo ha nome fisso, due scritture insieme se lo pesterebbero
    private fun writeAtomically(name: String, text: String): Unit = synchronized(lock) {
        dir.mkdirs()
        val temp = File(dir, "$name.tmp")
        // fsync prima del rename: senza, un'interruzione di corrente può lasciare il file vuoto
        FileOutputStream(temp).use { out ->
            out.write(text.toByteArray(Charsets.UTF_8))
            out.fd.sync()
        }
        if (!temp.renameTo(File(dir, name))) {
            throw java.io.IOException("Impossibile salvare $name")
        }
    }

    companion object {
        const val VAULT_FILE = "vault.json"
        const val WORKING_FILE = "working.json"
        const val PENDING_FILE = "pending.json"
        const val CORRUPT_WORKING_FILE = "working.json.corrupt"
        const val ORDER_FILE = "order.json"
        const val FAVORITES_FILE = "favorites.json"
        const val LAST_SYNC_FILE = "last_sync.txt"
        private val LOCKS = ConcurrentHashMap<String, Any>()
        private val SYNC_LOCKS = ConcurrentHashMap<String, Any>()
    }
}
