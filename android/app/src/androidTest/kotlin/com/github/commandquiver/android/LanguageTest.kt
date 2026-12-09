package com.github.commandquiver.android

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import com.github.commandquiver.android.settings.LANGUAGE_EN
import com.github.commandquiver.android.settings.LANGUAGE_IT
import com.github.commandquiver.android.settings.SyncSettings
import com.github.commandquiver.android.settings.UiPrefs
import com.github.commandquiver.android.settings.localizedContext
import com.github.commandquiver.android.ui.AndroidUiTexts
import java.io.IOException
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test

/** Lingua dell'interfaccia sull'emulatore: la scelta arriva alle risorse di Compose e ai testi del ViewModel. */
class LanguageTest {

    @get:Rule
    val compose = createEmptyComposeRule()

    private val context: Context = InstrumentationRegistry.getInstrumentation().targetContext
    private val prefs = UiPrefs(context)

    @Before
    @After
    fun reset() {
        prefs.savedLanguage = null
        // I test partono dal primo avvio: un collegamento lasciato da una prova a mano cambia la schermata
        SyncSettings(context).clear()
    }

    private fun launch(language: String): ActivityScenario<MainActivity> {
        prefs.savedLanguage = language
        return ActivityScenario.launch(MainActivity::class.java)
    }

    @Test
    fun savedEnglish_barShowsEnglishSettingsLabel() {
        launch(LANGUAGE_EN).use {
            compose.onNodeWithContentDescription("Settings").assertIsDisplayed()
        }
    }

    @Test
    fun savedItalian_barShowsItalianSettingsLabel() {
        launch(LANGUAGE_IT).use {
            compose.onNodeWithContentDescription("Impostazioni").assertIsDisplayed()
        }
    }

    @Test
    fun choosingEnglish_switchesTheScreenAndSurvivesRestart() {
        launch(LANGUAGE_IT).use { scenario ->
            compose.onNodeWithContentDescription("Impostazioni").performClick()
            compose.onNodeWithText("Collegamento al PC").assertIsDisplayed()
            compose.onNodeWithText("English").performClick()
            compose.waitUntil(timeoutMillis = 5_000) { prefs.savedLanguage == LANGUAGE_EN }
            compose.onNodeWithText("PC connection").assertIsDisplayed()

            // Il ViewModel sopravvive alla recreate: i suoi messaggi seguono comunque la lingua nuova
            compose.onNodeWithText("Connect and sync").performClick()
            compose.onNodeWithText("Write user/repo or the repository address").assertIsDisplayed()

            scenario.recreate()
            compose.onNodeWithText("PC connection").assertIsDisplayed()
        }
        // Riavvio vero dell'Activity (processo e ViewModel compresi nuovi per l'Activity)
        ActivityScenario.launch(MainActivity::class.java).use {
            compose.onNodeWithContentDescription("Settings").assertIsDisplayed()
        }
    }

    @Test
    fun androidTexts_followTheLocalizedContext() {
        val texts = AndroidUiTexts { localizedContext(base = context, language = LANGUAGE_EN) }
        assertEquals("Settings", texts.string(R.string.action_settings))
        assertEquals("Sent 2 entries to the PC", texts.syncPushed(2))
        assertEquals("Unexpected error: boom", texts.failure(IOException("boom")))
        val italian = AndroidUiTexts { localizedContext(base = context, language = LANGUAGE_IT) }
        assertEquals("Impostazioni", italian.string(R.string.action_settings))
    }
}
