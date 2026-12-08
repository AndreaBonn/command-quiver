package com.github.commandquiver.android.sync

import com.github.commandquiver.android.core.Entry
import com.github.commandquiver.android.core.VaultCodec
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.ConcurrentHashMap

/**
 * Copia locale di vault.json e coda delle voci create sul telefono, in file privati dell'app.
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

    fun writePending(entries: List<Entry>) = writeAtomically(name = PENDING_FILE, text = VaultCodec.encodeEntries(entries))

    private fun writeAtomically(name: String, text: String) {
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
        const val PENDING_FILE = "pending.json"
        const val LAST_SYNC_FILE = "last_sync.txt"
        private val LOCKS = ConcurrentHashMap<String, Any>()
        private val SYNC_LOCKS = ConcurrentHashMap<String, Any>()
    }
}
