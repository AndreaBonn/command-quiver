package com.github.commandquiver.android.ui

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.test.espresso.Espresso
import com.github.commandquiver.android.core.EntryType
import com.github.commandquiver.android.core.Library
import com.github.commandquiver.android.sync.EntryDraft
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class EntryEditorScreenTest {

    @get:Rule
    val compose = createComposeRule()

    private val saved = mutableListOf<EntryDraft>()
    private val requiredMessage = "Scrivi il prompt o il comando da salvare"

    // Due «Salva»: in alto nella barra e in fondo al modulo; questi test usano quello in fondo
    private val bottomSave = hasText("Salva") and hasAnyAncestor(hasScrollAction())

    private fun showEditor() {
        compose.setItalianContent {
            EntryEditorScreen(
                library = Library.EMPTY,
                start = EditorStart(sectionUuid = null),
                onSave = { draft, _ -> saved += draft },
                onBack = {},
            )
        }
    }

    private fun typeContent(text: String) {
        compose.onNode(hasText("Contenuto") and hasSetTextAction()).performTextInput(text)
        // Typing opens the keyboard, and while it animates imePadding keeps moving "Salva":
        // close it and wait, so the clicks below hit a button that stays put.
        Espresso.closeSoftKeyboard()
        compose.waitForIdle()
    }

    // The column scrolls: without scrolling first, "Salva" can sit outside the viewport.
    private fun tapSave() {
        compose.onNode(bottomSave).performScrollTo().performClick()
    }

    @Test
    fun save_withEmptyContent_showsErrorAndDoesNotSave() {
        showEditor()
        tapSave()
        compose.waitUntil(timeoutMillis = 5_000) {
            compose.onAllNodesWithText(requiredMessage).fetchSemanticsNodes().size == 1
        }
        compose.onNodeWithText(requiredMessage).assertIsDisplayed()
        assertEquals(emptyList<EntryDraft>(), saved)
    }

    @Test
    fun save_withBlankContent_doesNotSave() {
        showEditor()
        typeContent("   ")
        tapSave()
        compose.onNodeWithText(requiredMessage).assertIsDisplayed()
        assertEquals(emptyList<EntryDraft>(), saved)
    }

    @Test
    fun save_withValidContent_passesDraftAndShowsNoError() {
        showEditor()
        typeContent("df -h")
        tapSave()
        compose.waitUntil(timeoutMillis = 5_000) { saved.size == 1 }
        assertEquals(
            listOf(EntryDraft(name = "", content = "df -h", type = EntryType.PROMPT, tags = "", sectionUuid = "")),
            saved,
        )
        assertEquals(0, compose.onAllNodesWithText(requiredMessage).fetchSemanticsNodes().size)
    }

    @Test
    fun save_tappedTwiceQuickly_callsOnSaveOnce() {
        showEditor()
        typeContent("df -h")
        compose.onNode(bottomSave).performScrollTo()
        val save = compose.onNode(bottomSave)
        save.performClick()
        save.performClick()
        compose.waitForIdle()
        assertEquals(1, saved.size)
    }
}
