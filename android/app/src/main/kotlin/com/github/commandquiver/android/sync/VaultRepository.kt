package com.github.commandquiver.android.sync

import com.github.commandquiver.android.core.Entry
import com.github.commandquiver.android.core.EntryType
import com.github.commandquiver.android.core.Library
import com.github.commandquiver.android.core.Presentation
import com.github.commandquiver.android.core.SyncMerge
import com.github.commandquiver.android.core.Timestamps
import com.github.commandquiver.android.core.VaultCodec
import com.github.commandquiver.android.core.VaultEdits
import org.json.JSONObject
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

    /** Documento di lavoro: la copia del remoto più ciò che è stato fatto sul telefono. */
    fun library(): Library = synchronized(store.lock) { VaultCodec.parseLibrary(store.readWorking(now())) }

    fun lastSyncAt(): String? = synchronized(store.lock) { store.readLastSync() }

    /** Voci cambiate rispetto all'ultima copia del remoto: sezioni e tombstone non contano. */
    fun pendingUuids(): Set<String> = synchronized(store.lock) { pendingEntries().map { it.uuid }.toSet() }

    private fun pendingEntries(): List<Entry> {
        val working = store.readWorking(now())
        val changed = VaultEdits.changedUuids(base = baseState(), working = VaultCodec.parseVault(working))
        return VaultCodec.parseLibrary(working).entries.filter { it.uuid in changed }
    }

    private fun baseState(): JSONObject = store.readVault()?.let(VaultCodec::parseVault) ?: VaultCodec.emptyVault()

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
        synchronized(store.lock) {
            store.writeWorking(VaultCodec.mergePending(remoteJson = store.readWorking(now()), pending = listOf(entry), now = timestamp))
        }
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
        val (base, working) = synchronized(store.lock) { baseState() to VaultCodec.parseVault(store.readWorking(now())) }
        val changed = VaultEdits.changedUuids(base = base, working = working)
        if (changed.isEmpty()) return pull(client = client, repoTarget = repoTarget, remote = remote, base = base)
        val remoteState = remote?.let { VaultCodec.parseVault(it.content) } ?: VaultCodec.emptyVault()
        val merged = SyncMerge.mergeStates(local = working, remote = remoteState, now = now())
        VaultEdits.checkNoSilentLoss(remote = remoteState, merged = merged)
        client.putFile(repoTarget, content = VaultCodec.encodeVault(merged), sha = remote?.sha.orEmpty(), message = commitMessage(changed.size))
        synchronized(store.lock) {
            store.writeVault(VaultCodec.encodeVault(merged))
            // Ciò che è stato fatto durante la rete è nel working di adesso e non nel merge: si riunisce, non si sovrascrive
            val current = VaultCodec.parseVault(store.readWorking(now()))
            store.writeWorking(VaultCodec.encodeVault(SyncMerge.mergeStates(local = current, remote = merged, now = now())))
            // La coda del vecchio APK è confluita nel working alla migrazione: ora il remoto la contiene
            store.deletePending()
        }
        return SyncOutcome(pushed = changed.size)
    }

    private fun pull(client: GitHubClient, repoTarget: RepoTarget, remote: RemoteFile?, base: JSONObject): SyncOutcome {
        // GitHub risponde 404 anche per un repo privato senza accesso: senza file e senza cambi locali
        // un "Sincronizzato" non avrebbe letto nulla, quindi si verifica che il repo esista
        if (remote == null) {
            client.checkRepo(repoTarget)
            return SyncOutcome(pushed = 0)
        }
        // Si valida prima di sostituire la copia locale: un file remoto rotto non deve cancellarla
        VaultCodec.parseLibrary(remote.content)
        synchronized(store.lock) {
            store.writeVault(remote.content)
            val current = VaultCodec.parseVault(store.readWorking(now()))
            // Una voce creata mentre si leggeva la rete non si perde: il working si riunisce col remoto
            val untouched = VaultEdits.changedUuids(base = base, working = current).isEmpty()
            store.writeWorking(
                if (untouched) remote.content else VaultCodec.encodeVault(SyncMerge.mergeStates(local = current, remote = VaultCodec.parseVault(remote.content), now = now())),
            )
        }
        return SyncOutcome(pushed = 0)
    }

    private fun commitMessage(count: Int) =
        if (count == 1) "sync: add 1 entry from Android" else "sync: add $count entries from Android"

    private companion object {
        const val MAX_ATTEMPTS = 3
    }
}
