package com.github.commandquiver.android.sync

import com.github.commandquiver.android.core.Entry
import com.github.commandquiver.android.core.EntryType
import com.github.commandquiver.android.core.Library
import com.github.commandquiver.android.core.Presentation
import com.github.commandquiver.android.core.Timestamps
import com.github.commandquiver.android.core.VaultCodec
import java.util.UUID

/** Dati inseriti dall'utente per una voce nuova. */
data class EntryDraft(
    val name: String,
    val content: String,
    val type: EntryType,
    val tags: String,
    val sectionUuid: String,
)

/** Esito di un sync riuscito: quante voci del telefono sono arrivate al repo. */
data class SyncOutcome(val pushed: Int)

class SyncNotConfiguredException : Exception("Sync non configurato: repository e token mancanti")

/**
 * Libreria del telefono: copia locale di vault.json più le voci create qui e non ancora inviate.
 *
 * Il sync legge il file remoto, aggiunge la coda e lo riscrive con lo sha letto; se nel frattempo
 * il PC l'ha cambiato (CONFLICT) rilegge e riprova. Dalla coda escono solo le voci effettivamente
 * inviate: una voce creata mentre il sync è in corso resta per il giro successivo.
 */
class VaultRepository(
    private val store: FileStore,
    private val connect: () -> GitHubClient?,
    private val target: () -> RepoTarget?,
    private val now: () -> String = Timestamps::nowUtc,
    private val newUuid: () -> String = { UUID.randomUUID().toString() },
) {

    /** Voci del vault locale seguite da quelle in coda, che si vedono subito. */
    fun library(): Library = synchronized(store.lock) {
        val cached = store.readVault()?.let { VaultCodec.parseLibrary(it) } ?: Library.EMPTY
        val known = cached.entries.map { it.uuid }.toSet()
        cached.copy(entries = cached.entries + store.readPending().filter { it.uuid !in known })
    }

    fun lastSyncAt(): String? = synchronized(store.lock) { store.readLastSync() }

    fun pendingUuids(): Set<String> = synchronized(store.lock) { store.readPending().map { it.uuid }.toSet() }

    fun addEntry(draft: EntryDraft): Entry {
        require(draft.content.isNotBlank()) { "Il contenuto della voce è vuoto" }
        val timestamp = now()
        val entry = Entry(
            uuid = newUuid(),
            name = draft.name.trim().ifEmpty { Presentation.nameFromContent(draft.content) },
            content = draft.content,
            type = draft.type,
            tags = Presentation.joinTags(Presentation.splitTags(draft.tags)),
            sectionUuid = draft.sectionUuid,
            createdAt = timestamp,
            updatedAt = timestamp,
        )
        synchronized(store.lock) { store.writePending(store.readPending() + entry) }
        return entry
    }

    /**
     * Invia la coda e aggiorna la copia locale. Un solo giro alla volta per cartella.
     *
     * @throws SyncNotConfiguredException senza repository o token
     * @throws GitHubException errori di rete o di GitHub, CONFLICT dopo i tentativi
     * @throws com.github.commandquiver.android.core.VaultFormatException vault remoto illeggibile
     * @throws java.io.IOException copia locale non salvabile
     */
    fun sync(): SyncOutcome = synchronized(store.syncLock) { syncSerialized() }

    private fun syncSerialized(): SyncOutcome {
        val client = connect() ?: throw SyncNotConfiguredException()
        val repoTarget = target() ?: throw SyncNotConfiguredException()
        for (attempt in 1..MAX_ATTEMPTS) {
            try {
                return syncOnce(client = client, repoTarget = repoTarget).also {
                    synchronized(store.lock) { store.writeLastSync(now()) }
                }
            } catch (err: GitHubException) {
                if (err.kind != GitHubErrorKind.CONFLICT || attempt == MAX_ATTEMPTS) throw err
            }
        }
        error("unreachable")
    }

    private fun syncOnce(client: GitHubClient, repoTarget: RepoTarget): SyncOutcome {
        val remote = client.getFile(repoTarget)
        val pending = synchronized(store.lock) { store.readPending() }
        if (pending.isEmpty()) {
            // GitHub risponde 404 anche per un repo privato senza accesso: senza file e senza coda
            // un "Sincronizzato" non avrebbe letto nulla, quindi si verifica che il repo esista
            if (remote == null) client.checkRepo(repoTarget)
            // Si valida prima di sostituire la copia locale: un file remoto rotto non deve cancellarla
            remote?.let { VaultCodec.parseLibrary(it.content) }
            synchronized(store.lock) { remote?.let { store.writeVault(it.content) } }
            return SyncOutcome(pushed = 0)
        }
        val merged = VaultCodec.mergePending(remoteJson = remote?.content, pending = pending, now = now())
        client.putFile(repoTarget, content = merged, sha = remote?.sha.orEmpty(), message = commitMessage(pending.size))
        val pushed = pending.map { it.uuid }.toSet()
        synchronized(store.lock) {
            store.writeVault(merged)
            store.writePending(store.readPending().filterNot { it.uuid in pushed })
        }
        return SyncOutcome(pushed = pending.size)
    }

    private fun commitMessage(count: Int) =
        if (count == 1) "sync: add 1 entry from Android" else "sync: add $count entries from Android"

    private companion object {
        const val MAX_ATTEMPTS = 3
    }
}
