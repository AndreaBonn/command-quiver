package com.github.commandquiver.android

import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.performScrollTo
import androidx.test.espresso.Espresso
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

    @Test
    fun launch_withAStar_opensOnFavorites_andWithoutStars_onAll() {
        ActivityScenario.launch(MainActivity::class.java).use {
            compose.onNodeWithText("Tutte  3").assertIsSelected()
            compose.onNodeWithContentDescription("Aggiungi Beta ai preferiti").performClick()
            compose.waitUntil(timeoutMillis = 5_000) { FileStore(dir).readFavorites().size == 1 }
        }
        ActivityScenario.launch(MainActivity::class.java).use {
            compose.onNodeWithText("Preferiti  1").assertIsSelected()
            compose.onAllNodesWithText("Alfa").assertCountEquals(0)
        }
    }

    @Test
    fun launch_dropsStarsOfEntriesThatNoLongerExist() {
        FileStore(dir).writeFavorites(setOf("deleted-on-pc"))
        ActivityScenario.launch(MainActivity::class.java).use {
            compose.onNodeWithText("Tutte  3").assertIsSelected()
            compose.waitUntil(timeoutMillis = 5_000) { FileStore(dir).readFavorites().isEmpty() }
        }
    }

    @Test
    fun newEntryFromFavorites_isStarredAndShownThere() {
        FileStore(dir).writeFavorites(setOf(VaultRepository(store = FileStore(dir), connect = { null }, target = { null }).library().entries.first().uuid))
        ActivityScenario.launch(MainActivity::class.java).use {
            compose.onNodeWithText("Preferiti  1").assertIsSelected()
            compose.onNodeWithText("Nuova voce", useUnmergedTree = true).performClick()
            compose.onNode(hasText("Contenuto") and hasSetTextAction()).performTextInput("docker ps")
            // Come in EntryEditorScreenTest: tastiera chiusa e «Salva» in fondo al modulo, dopo lo scroll
            Espresso.closeSoftKeyboard()
            compose.waitForIdle()
            compose.onNode(hasText("Salva") and hasAnyAncestor(hasScrollAction())).performScrollTo().performClick()

            compose.waitUntil(timeoutMillis = 5_000) { compose.onAllNodesWithContentDescription("Togli docker ps dai preferiti").fetchSemanticsNodes().isNotEmpty() }
            compose.onNodeWithText("Preferiti  2").assertIsSelected()
        }
        assertEquals(2, FileStore(dir).readFavorites().size)
    }
}
