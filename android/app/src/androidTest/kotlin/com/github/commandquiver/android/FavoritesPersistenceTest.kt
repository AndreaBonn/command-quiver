package com.github.commandquiver.android

import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import com.github.commandquiver.android.core.EntryDraft
import com.github.commandquiver.android.core.EntryType
import com.github.commandquiver.android.core.SortMode
import com.github.commandquiver.android.settings.LANGUAGE_IT
import com.github.commandquiver.android.settings.UiPrefs
import com.github.commandquiver.android.sync.FileStore
import com.github.commandquiver.android.sync.VaultRepository
import java.io.File
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test

/** Le stelle restano dopo la chiusura dell'Activity e non toccano mai i file del vault. */
class FavoritesPersistenceTest {

    @get:Rule
    val compose = createEmptyComposeRule()

    private val dir = File(InstrumentationRegistry.getInstrumentation().targetContext.filesDir, "vault")

    @Before
    fun seedVault() {
        val app = InstrumentationRegistry.getInstrumentation().targetContext
        UiPrefs(app).apply {
            savedLanguage = LANGUAGE_IT
            sortMode = SortMode.NAME_ASC
        }
        dir.deleteRecursively()
        val repository = VaultRepository(store = FileStore(dir), connect = { null }, target = { null })
        listOf("Alfa", "Beta", "Gamma").forEach {
            repository.addEntry(EntryDraft(name = it, content = "x", type = EntryType.PROMPT, tags = "", sectionUuid = ""))
        }
    }

    private fun bytes(name: String): ByteArray? = File(dir, name).takeIf { it.exists() }?.readBytes()

    @Test
    fun stars_surviveRelaunchAndLeaveVaultFilesUntouched() {
        val workingBefore = bytes(FileStore.WORKING_FILE)
        val vaultBefore = bytes(FileStore.VAULT_FILE)
        ActivityScenario.launch(MainActivity::class.java).use {
            compose.onNodeWithContentDescription("Aggiungi Alfa ai preferiti").performClick()
            compose.onNodeWithContentDescription("Aggiungi Gamma ai preferiti").performClick()
            compose.waitUntil(timeoutMillis = 5_000) { FileStore(dir).readFavorites().size == 2 }
        }
        ActivityScenario.launch(MainActivity::class.java).use {
            compose.onNodeWithContentDescription("Togli Alfa dai preferiti").assertIsOn()
            compose.onNodeWithContentDescription("Togli Gamma dai preferiti").assertIsOn()
        }
        assertEquals(2, FileStore(dir).readFavorites().size)
        assertArrayEquals(workingBefore, bytes(FileStore.WORKING_FILE))
        assertArrayEquals(vaultBefore, bytes(FileStore.VAULT_FILE))
    }
}
