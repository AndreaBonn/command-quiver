package com.github.commandquiver.android.ui

import androidx.activity.ComponentActivity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import com.github.commandquiver.android.core.Library
import com.github.commandquiver.android.core.Section
import org.junit.Before
import org.junit.Rule
import org.junit.Test

/**
 * B15: una scrittura di sezione lenta che finisce mentre l'Activity viene ricreata. Il suo `done` appartiene
 * alla composizione vecchia: il dialog che l'utente rivede dopo la rotazione non deve restare aperto su un
 * lavoro già concluso (un secondo Salva darebbe un "duplicato" fuorviante). Il difetto non si riproduce: i due
 * test passano senza modifiche al codice, e fissano il comportamento perché una regressione si veda.
 */
class SectionDialogRecreateTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val general = Section(uuid = "s-gen", name = "Generale", position = 0, isDefault = true)

    /** Il `done` della scrittura in corso: sopravvive all'Activity come il ViewModel che lo terrebbe. */
    private companion object {
        var pendingDone: SectionResult? = null
    }

    @Before
    fun reset() {
        pendingDone = null
    }

    private fun render() = compose.setItalianContent {
        SectionsScreen(
            library = Library(sections = listOf(general), entries = emptyList()),
            actions = SectionsActions(
                onCreate = { _, done -> pendingDone = done },
                onRename = { _, _, done -> done(null) },
                onDelete = { _, done -> done(null) },
                onBack = {},
            ),
        )
    }

    private fun startSlowCreate() {
        render()
        compose.onNodeWithTag("section_add").performSemanticsAction(SemanticsActions.OnClick)
        compose.onNodeWithTag("section_name_field").performTextInput("Nuova")
        compose.onNodeWithText("Salva").performClick()
        compose.waitForIdle()
    }

    private fun finishWrite() = compose.runOnUiThread { checkNotNull(pendingDone)(null) }

    @Test
    fun writeFinishingBetweenSaveAndNewComposition_leavesNoStaleDialog() {
        startSlowCreate()
        compose.activityRule.scenario.recreate()
        // La scrittura finisce dopo il salvataggio dello stato e prima che la composizione nuova esista
        finishWrite()
        render()
        compose.waitForIdle()
        compose.onNodeWithTag("section_name_field").assertDoesNotExist()
    }

    @Test
    fun writeFinishingAfterTheNewComposition_alsoClosesTheDialog() {
        startSlowCreate()
        compose.activityRule.scenario.recreate()
        render()
        compose.onNodeWithTag("section_name_field").assertIsDisplayed()
        finishWrite()
        compose.waitForIdle()
        compose.onNodeWithTag("section_name_field").assertDoesNotExist()
    }
}
