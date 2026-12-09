package com.github.commandquiver.android

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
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
import org.junit.Before
import org.junit.Rule
import org.junit.Test

/** Ordinamento e ordine personale restano dopo `recreate()` e dopo la chiusura dell'Activity. */
class OrderPersistenceTest {

    @get:Rule
    val compose = createEmptyComposeRule()

    @Before
    fun seedVault() {
        val app = InstrumentationRegistry.getInstrumentation().targetContext
        UiPrefs(app).apply {
            savedLanguage = LANGUAGE_IT
            sortMode = SortMode.NAME_ASC
        }
        val dir = File(app.filesDir, "vault")
        dir.deleteRecursively()
        val repository = VaultRepository(store = FileStore(dir), connect = { null }, target = { null })
        listOf("Alfa", "Beta", "Gamma").forEach {
            repository.addEntry(EntryDraft(name = it, content = "x", type = EntryType.PROMPT, tags = "", sectionUuid = ""))
        }
    }

    @Test
    fun personalOrderAndMove_surviveRecreateAndRelaunch() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            compose.onNodeWithContentDescription("Ordinamento: A-Z").performClick()
            compose.onNodeWithText("Personale").performClick()
            compose.onNodeWithContentDescription("Sposta giù Alfa").performClick()
            scenario.recreate()
            compose.onNodeWithContentDescription("Ordinamento: Personale").assertIsDisplayed()
            // Alfa è ora seconda: ha entrambi gli spostamenti, mentre prima non aveva «su»
            compose.onNodeWithContentDescription("Sposta su Alfa").assertIsDisplayed()
        }
        ActivityScenario.launch(MainActivity::class.java).use {
            compose.onNodeWithContentDescription("Ordinamento: Personale").assertIsDisplayed()
            compose.onNodeWithContentDescription("Sposta su Alfa").assertIsDisplayed()
        }
    }
}
