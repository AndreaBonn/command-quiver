package com.github.commandquiver.android.sync

import com.github.commandquiver.android.core.Entry
import com.github.commandquiver.android.core.EntryDraft
import com.github.commandquiver.android.core.EntryType
import com.github.commandquiver.android.core.ImportedEntry
import com.github.commandquiver.android.core.Library
import com.github.commandquiver.android.core.LibraryImport
import com.github.commandquiver.android.core.Presentation
import com.github.commandquiver.android.core.Section
import com.github.commandquiver.android.core.SectionError
import com.github.commandquiver.android.core.SectionRules
import com.github.commandquiver.android.core.SyncMerge
import com.github.commandquiver.android.core.Timestamps
import com.github.commandquiver.android.core.VaultCodec
import com.github.commandquiver.android.core.VaultEdits
import com.github.commandquiver.android.core.VaultFormatException
import org.json.JSONObject
import java.util.UUID

/** Esito di un sync riuscito: quante voci del telefono sono arrivate al repo. */
data class SyncOutcome(val pushed: Int)

class SyncNotConfiguredException : Exception("Sync non configurato: repository e token mancanti")

/** Operazione sulle sezioni rifiutata dalle regole: [error] dice perché, la UI lo traduce. */
class SectionRuleException(val error: SectionError) : Exception("Sezione rifiutata: $error")

/**
 * Libreria del telefono: `vault.json` è l'ultima copia del remoto (base), `working.json` la base
 * con le modifiche fatte qui, che la libreria mostra subito.
 *
 * Il sync legge il remoto; senza cambi locali si limita a scaricarlo, con cambi li unisce al remoto
 * con lo stesso merge last-write-wins del desktop e riscrive il file con lo sha letto. Se nel
 * frattempo il PC l'ha cambiato (CONFLICT) rilegge e riunisce. Ciò che nasce durante il giro resta
 * nel working per il successivo.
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

    /** Riscrive la voce [uuid] nel working; la modifica parte col prossimo sync. */
    fun updateEntry(uuid: String, draft: EntryDraft): Entry = synchronized(store.lock) {
        val updated = VaultEdits.updateEntry(working = VaultCodec.parseVault(store.readWorking(now())), uuid = uuid, draft = draft, now = now())
        store.writeWorking(VaultCodec.encodeVault(updated))
        VaultCodec.parseLibrary(VaultCodec.encodeVault(updated)).entries.first { it.uuid == uuid }
    }

    /** Toglie la voce [uuid] dal working lasciando la tombstone che il prossimo sync propaga. */
    fun deleteEntry(uuid: String) {
        synchronized(store.lock) {
            val updated = VaultEdits.deleteEntry(working = VaultCodec.parseVault(store.readWorking(now())), uuid = uuid, now = now())
            store.writeWorking(VaultCodec.encodeVault(updated))
        }
    }

    /**
     * Importa [items] in una sola scrittura del working: o entrano tutte o nessuna. Come il desktop, oltre
     * [LibraryImport.MAX_IMPORT_ENTRIES] voci si importa il prefisso. Ritorna il numero di voci importate.
     *
     * @throws VaultFormatException working illeggibile (niente scritto)
     */
    fun importEntries(items: List<ImportedEntry>): Int = synchronized(store.lock) {
        val result = LibraryImport.apply(
            working = VaultCodec.parseVault(store.readWorking(now())), items = items, newUuid = newUuid, now = now(),
        )
        if (result.imported > 0) write(result.state)
        result.imported
    }

    /** Crea una sezione in coda; la modifica parte col prossimo sync. */
    fun createSection(name: String): Section = synchronized(store.lock) {
        val working = VaultCodec.parseVault(store.readWorking(now()))
        rejectInvalidName(name = name, working = working, excludingUuid = null)
        val uuid = newUuid()
        write(VaultEdits.createSection(working = working, uuid = uuid, name = name, now = now()))
        sectionsOf(VaultCodec.parseVault(store.readWorking(now()))).first { it.uuid == uuid }
    }

    /** Rinomina la sezione [uuid]; può cambiare solo le maiuscole del proprio nome. */
    fun renameSection(uuid: String, name: String) {
        synchronized(store.lock) {
            val working = VaultCodec.parseVault(store.readWorking(now()))
            rejectInvalidName(name = name, working = working, excludingUuid = uuid)
            write(VaultEdits.renameSection(working = working, uuid = uuid, name = name, now = now()))
        }
    }

    /** Elimina la sezione [uuid] lasciando la tombstone; la predefinita è rifiutata. */
    fun deleteSection(uuid: String) {
        synchronized(store.lock) {
            val working = VaultCodec.parseVault(store.readWorking(now()))
            // Una sezione assente passa a VaultEdits, che la segnala con IllegalArgumentException
            sectionsOf(working).firstOrNull { it.uuid == uuid }?.let { section ->
                SectionRules.validateDelete(section)?.let { throw SectionRuleException(it) }
            }
            write(VaultEdits.deleteSection(working = working, uuid = uuid, now = now()))
        }
    }

    private fun rejectInvalidName(name: String, working: JSONObject, excludingUuid: String?) {
        SectionRules.validateName(name = name, sections = sectionsOf(working), excludingUuid = excludingUuid)
            ?.let { throw SectionRuleException(it) }
    }

    private fun sectionsOf(state: JSONObject): List<Section> = VaultCodec.parseLibrary(VaultCodec.encodeVault(state)).sections

    private fun write(state: JSONObject) = store.writeWorking(VaultCodec.encodeVault(state))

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
        val (base, stored) = synchronized(store.lock) { baseState() to readWorkingOrSetAside() }
        val remoteState = remote?.let { VaultCodec.parseVault(it.content) } ?: VaultCodec.emptyVault()
        // Sezioni omonime create offline: si adotta l'uuid remoto prima di confrontare e unire (R12)
        val working = VaultEdits.adoptSameNameSections(base = base, working = stored, remote = remoteState, now = now())
        val changed = VaultEdits.changedUuids(base = base, working = working)
        if (changed.isEmpty()) return pull(client = client, repoTarget = repoTarget, remote = remote, base = base)
        val merged = SyncMerge.mergeStates(local = working, remote = remoteState, now = now())
        VaultEdits.checkNoSilentLoss(remote = remoteState, merged = merged)
        client.putFile(repoTarget, content = VaultCodec.encodeVault(merged), sha = remote?.sha.orEmpty(), message = commitMessage(changed.size))
        synchronized(store.lock) {
            store.writeVault(VaultCodec.encodeVault(merged))
            // Ciò che è stato fatto durante la rete è nel working di adesso e non nel merge: si riunisce, non si sovrascrive
            val current = VaultEdits.adoptSameNameSections(
                base = base, working = VaultCodec.parseVault(store.readWorking(now())), remote = merged, now = now(),
            )
            store.writeWorking(VaultCodec.encodeVault(SyncMerge.mergeStates(local = current, remote = merged, now = now())))
            // La coda del vecchio APK è confluita nel working alla migrazione: ora il remoto la contiene
            store.deletePending()
        }
        return SyncOutcome(pushed = changed.size)
    }

    /**
     * Un working illeggibile bloccherebbe libreria e sync per sempre: lo si mette da parte e lo si
     * rigenera dalla base, come il sync faceva prima del working. Le modifiche locali erano già perse
     * col file; la libreria invece continua a segnalare l'errore finché un sync non lo ripara.
     */
    private fun readWorkingOrSetAside(): JSONObject = try {
        VaultCodec.parseVault(store.readWorking(now()))
    } catch (_: VaultFormatException) {
        store.setAsideWorking()
        VaultCodec.parseVault(store.readWorking(now()))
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
            val remoteState = VaultCodec.parseVault(remote.content)
            val current = VaultEdits.adoptSameNameSections(
                base = base, working = VaultCodec.parseVault(store.readWorking(now())), remote = remoteState, now = now(),
            )
            // Una voce creata mentre si leggeva la rete non si perde: il working si riunisce col remoto
            val untouched = VaultEdits.changedUuids(base = base, working = current).isEmpty()
            store.writeWorking(
                if (untouched) remote.content else VaultCodec.encodeVault(SyncMerge.mergeStates(local = current, remote = remoteState, now = now())),
            )
        }
        return SyncOutcome(pushed = 0)
    }

    private fun commitMessage(count: Int) =
        if (count == 1) "sync: 1 change from Android" else "sync: $count changes from Android"

    private companion object {
        const val MAX_ATTEMPTS = 3
    }
}
