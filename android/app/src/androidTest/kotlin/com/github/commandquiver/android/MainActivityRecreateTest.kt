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
import com.github.commandquiver.android.settings.LANGUAGE_IT
import com.github.commandquiver.android.settings.UiPrefs
import com.github.commandquiver.android.sync.FileStore
import com.github.commandquiver.android.sync.VaultRepository
import java.io.File
import org.junit.Before
import org.junit.Rule
import org.junit.Test

class MainActivityRecreateTest {

    @get:Rule
    val compose = createEmptyComposeRule()

    @Before
    fun seedVault() {
        val app = InstrumentationRegistry.getInstrumentation().targetContext
        UiPrefs(app).savedLanguage = LANGUAGE_IT
        val dir = File(app.filesDir, "vault")
        dir.deleteRecursively()
        VaultRepository(store = FileStore(dir), connect = { null }, target = { null })
            .addEntry(EntryDraft(name = "Disco", content = "df -h", type = EntryType.SHELL, tags = "", sectionUuid = ""))
    }

    @Test
    fun pendingDelete_survivesRecreate_andUndoRestoresEntry() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            compose.onNodeWithContentDescription("Elimina Disco").performClick()
            compose.onNodeWithText("Annulla").assertIsDisplayed()
            scenario.recreate()
            // Il ViewModel sopravvive alla ricreazione: la finestra di Annulla non si chiude
            compose.onNodeWithText("Annulla").assertIsDisplayed()
            compose.onNodeWithText("Annulla").performClick()
            compose.onNodeWithText("Disco").assertIsDisplayed()
        }
    }
}
