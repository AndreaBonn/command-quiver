package com.github.commandquiver.android.ui

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.espresso.Espresso
import com.github.commandquiver.android.core.Entry
import com.github.commandquiver.android.core.EntryType
import com.github.commandquiver.android.core.Library
import com.github.commandquiver.android.core.Section
import org.junit.Rule
import org.junit.Test

/**
 * D6: rotazione mentre la modifica di una voce si sta scrivendo, e la scrittura poi fallisce. L'utente deve
 * ritrovare Salva attivo e, uscendo, la domanda prima di perdere il testo. `StateRestorationTester` ricrea
 * la composizione ripristinando i `rememberSaveable`, come una rotazione vera. Lo stato del salvataggio sta
 * fuori dalla composizione, come in `LibraryViewModel.editorSave`: se l'editor ne tenesse una copia sua, dopo
 * la rotazione resterebbe spento (il rosso osservato prima del fix).
 */
class EntryEditorRecreateTest {

    @get:Rule
    val compose = createComposeRule()

    private val section = Section(uuid = "s-1", name = "Generale", position = 0, isDefault = true)
    private val disk = Entry(
        uuid = "e-1", name = "Disco", content = "df -h", type = EntryType.SHELL, tags = "",
        sectionUuid = "s-1", createdAt = "", updatedAt = "",
    )
    private var saving by mutableStateOf(false)

    private fun startSlowSaveThenRotate() {
        val tester = StateRestorationTester(compose)
        tester.setContent {
            val italian = remember { italianContext }
            CompositionLocalProvider(LocalContext provides italian, LocalResources provides italian.resources) {
                AppTheme {
                    EntryEditorScreen(
                        library = Library(sections = listOf(section), entries = listOf(disk)),
                        start = EditorStart(sectionUuid = null, entry = disk),
                        saving = saving,
                        onSave = { saving = true },
                        onBack = {},
                    )
                }
            }
        }
        compose.onNode(hasText("df -h") and hasSetTextAction()).performTextInput(" -x")
        Espresso.closeSoftKeyboard()
        compose.onAllNodesWithText("Salva").onFirst().performClick()
        compose.onAllNodesWithText("Salva").onFirst().assertIsNotEnabled()
        tester.emulateSavedInstanceStateRestore()
    }

    @Test
    fun writeFailingAfterRotation_reEnablesSaveAndAsksBeforeLeaving() {
        startSlowSaveThenRotate()
        compose.onNode(hasText("df -h -x") and hasSetTextAction()).assertIsDisplayed()

        compose.runOnUiThread { saving = false }
        compose.waitForIdle()

        compose.onAllNodesWithText("Salva").onFirst().assertIsEnabled()
        compose.onNodeWithContentDescription("Indietro").performClick()
        compose.onNodeWithText("Scartare le modifiche?").assertIsDisplayed()
    }
}
