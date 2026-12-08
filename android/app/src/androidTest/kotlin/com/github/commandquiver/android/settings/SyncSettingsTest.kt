package com.github.commandquiver.android.settings

import android.content.Context
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class SyncSettingsTest {

    private val context: Context = InstrumentationRegistry.getInstrumentation().targetContext
    private val settings = SyncSettings(context)
    private val config = SyncConfig(owner = "bonn", repo = "vault", path = "dir/vault.json", token = "ghp_segreto123")

    @Before
    @After
    fun reset() = settings.clear()

    @Test
    fun saveThenLoad_roundTripsEveryField() {
        settings.save(config)
        assertEquals(config, SyncSettings(context).load())
    }

    @Test
    fun token_isNotStoredInPlainText() {
        settings.save(config)
        val raw = context.getSharedPreferences("sync", Context.MODE_PRIVATE).all.values.joinToString()
        // Positiva: il file letto è quello giusto, i campi non segreti sono in chiaro
        assertTrue(raw.contains("bonn"))
        assertFalse(raw.contains("ghp_segreto123"))
    }

    @Test
    fun load_withoutConfigurationIsNull() {
        assertNull(settings.load())
    }

    @Test
    fun load_corruptTokenIsNullInsteadOfCrash() {
        settings.save(config)
        context.getSharedPreferences("sync", Context.MODE_PRIVATE).edit().putString("token", "AAAA").commit()
        assertNull(settings.load())
    }
}
