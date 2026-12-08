package com.github.commandquiver.android.core

import java.io.File
import java.time.ZoneOffset
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Contratto col desktop: il file che il telefono scrive è quello che legge
 * tests/core/test_android_contract.py, che lo passa al vero sync del PC.
 * Con CQ_UPDATE_GOLDEN=1 il test riscrive il file atteso invece di confrontarlo.
 */
class DesktopContractTest {

    private val fixtures = File("../../tests/fixtures/android")

    private companion object {
        const val PHONE_ENTRY_UUID = "44444444-4444-4444-8444-444444444444"
    }

    @Test
    fun phoneEntryAppendedToPcVault_matchesTheFileThePcTestReads() {
        val phoneEntry = phoneEntry()
        val merged = VaultCodec.mergePending(
            remoteJson = File(fixtures, "vault_base.json").readText(),
            pending = listOf(phoneEntry),
            now = "2026-12-08T10:15:31.000000+00:00",
        )
        val golden = File(fixtures, "vault_with_phone_entry.json")
        if (System.getenv("CQ_UPDATE_GOLDEN") == "1") golden.writeText(merged + "\n")
        assertEquals(
            "il file scritto dal telefono è cambiato: rigenera con CQ_UPDATE_GOLDEN=1 e rilancia il test Python",
            plain(JSONObject(golden.readText())),
            plain(JSONObject(merged)),
        )
    }

    private fun phoneEntry() = Entry(
        uuid = PHONE_ENTRY_UUID,
        name = "Log nginx",
        content = "sudo tail -f /var/log/nginx/error.log\n# perché \"così\"",
        type = EntryType.SHELL,
        tags = "server, log",
        sectionUuid = "22222222-2222-4222-8222-222222222222",
        createdAt = "2026-12-08T10:15:30.123456+00:00",
        updatedAt = "2026-12-08T10:15:30.123456+00:00",
    )

    @Test
    fun mergeStatesOutput_matchesTheFileThePcTestReadsAndOldCodeStillParsesIt() {
        val base = File(fixtures, "vault_base.json").readText()
        val working = VaultCodec.mergePending(
            remoteJson = base,
            pending = listOf(phoneEntry()),
            now = "2026-12-08T10:15:30.500000+00:00",
        )
        val merged = VaultCodec.encodeVault(
            SyncMerge.mergeStates(
                local = JSONObject(working),
                remote = JSONObject(base),
                now = "2026-12-08T10:15:31.000000+00:00",
                localZone = ZoneOffset.UTC,
            ),
        )
        val golden = File(fixtures, "vault_phone_sync.json")
        if (System.getenv("CQ_UPDATE_GOLDEN") == "1") golden.writeText(merged + "\n")
        assertEquals(
            "il file scritto dal sync del telefono è cambiato: rigenera con CQ_UPDATE_GOLDEN=1 e rilancia il test Python",
            plain(JSONObject(golden.readText())),
            plain(JSONObject(merged)),
        )
        // Il codice dell'app precedente deve leggere il file nuovo
        val library = VaultCodec.parseLibrary(golden.readText())
        assertTrue(library.entries.any { it.uuid == PHONE_ENTRY_UUID })
        val reread = VaultCodec.mergePending(remoteJson = golden.readText(), pending = listOf(phoneEntry()), now = "2026-12-08T11:00:00.000000+00:00")
        assertEquals(library.entries.size, VaultCodec.parseLibrary(reread).entries.size)
    }

    private val pcEntryUuid = "33333333-3333-4333-8333-333333333333"

    private fun editedDraft() = EntryDraft(
        name = "Disco e inode",
        content = "df -hi\n# perché \"così\"",
        type = EntryType.SHELL,
        tags = "sistema, disco",
        sectionUuid = "22222222-2222-4222-8222-222222222222",
    )

    /** Come il sync del telefono: la copia di lavoro modificata contro lo stato del PC. */
    private fun syncedAfter(edit: (JSONObject) -> JSONObject): String {
        val base = File(fixtures, "vault_base.json").readText()
        return VaultCodec.encodeVault(
            SyncMerge.mergeStates(
                local = edit(VaultCodec.parseVault(base)),
                remote = JSONObject(base),
                now = "2026-12-08T10:15:31.000000+00:00",
                localZone = ZoneOffset.UTC,
            ),
        )
    }

    private fun assertMatchesGolden(name: String, produced: String) {
        val golden = File(fixtures, name)
        if (System.getenv("CQ_UPDATE_GOLDEN") == "1") golden.writeText(produced + "\n")
        assertEquals(
            "il file scritto dal telefono è cambiato: rigenera con CQ_UPDATE_GOLDEN=1 e rilancia il test Python",
            plain(JSONObject(golden.readText())),
            plain(JSONObject(produced)),
        )
    }

    @Test
    fun editedPcEntry_matchesTheFileThePcTestReads() {
        val merged = syncedAfter { working ->
            VaultEdits.updateEntry(
                working = working, uuid = pcEntryUuid, draft = editedDraft(), now = "2026-12-08T10:15:30.500000+00:00",
            )
        }
        assertMatchesGolden("vault_phone_edit.json", merged)
    }

    @Test
    fun deletedPcEntry_matchesTheFileThePcTestReads() {
        val merged = syncedAfter { working ->
            VaultEdits.deleteEntry(working = working, uuid = pcEntryUuid, now = "2026-12-08T10:15:30.500000+00:00")
        }
        assertMatchesGolden("vault_phone_delete.json", merged)
    }

    // Confronto semantico: l'ordine delle chiavi e la spaziatura non fanno parte del contratto
    private fun plain(value: Any?): Any? = when (value) {
        is JSONObject -> value.keys().asSequence().associateWith { plain(value.get(it)) }
        is JSONArray -> (0 until value.length()).map { plain(value.get(it)) }
        else -> value
    }
}
