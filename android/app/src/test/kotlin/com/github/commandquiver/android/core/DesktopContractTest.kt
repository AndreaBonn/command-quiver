package com.github.commandquiver.android.core

import java.io.File
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Contratto col desktop: il file che il telefono scrive è quello che legge
 * tests/core/test_android_contract.py, che lo passa al vero sync del PC.
 * Con CQ_UPDATE_GOLDEN=1 il test riscrive il file atteso invece di confrontarlo.
 */
class DesktopContractTest {

    private val fixtures = File("../../tests/fixtures/android")

    @Test
    fun phoneEntryAppendedToPcVault_matchesTheFileThePcTestReads() {
        val phoneEntry = Entry(
            uuid = "44444444-4444-4444-8444-444444444444",
            name = "Log nginx",
            content = "sudo tail -f /var/log/nginx/error.log\n# perché \"così\"",
            type = EntryType.SHELL,
            tags = "server, log",
            sectionUuid = "22222222-2222-4222-8222-222222222222",
            createdAt = "2026-12-08T10:15:30.123456+00:00",
            updatedAt = "2026-12-08T10:15:30.123456+00:00",
        )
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

    // Confronto semantico: l'ordine delle chiavi e la spaziatura non fanno parte del contratto
    private fun plain(value: Any?): Any? = when (value) {
        is JSONObject -> value.keys().asSequence().associateWith { plain(value.get(it)) }
        is JSONArray -> (0 until value.length()).map { plain(value.get(it)) }
        else -> value
    }
}
