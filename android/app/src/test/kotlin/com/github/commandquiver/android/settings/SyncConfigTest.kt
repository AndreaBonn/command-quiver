package com.github.commandquiver.android.settings

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SyncConfigTest {

    @Test
    fun toString_hidesTokenButKeepsTheRest() {
        val text = SyncConfig(owner = "bonn", repo = "vault", path = "vault.json", token = "ghp_segreto").toString()
        assertFalse(text.contains("ghp_segreto"))
        assertTrue(text.contains("bonn") && text.contains("vault.json"))
    }
}
