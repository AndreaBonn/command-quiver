package com.github.commandquiver.android.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.onNodeWithTag
import com.github.commandquiver.android.core.Entry
import com.github.commandquiver.android.core.EntryType
import com.github.commandquiver.android.core.Library
import com.github.commandquiver.android.core.Section
import com.github.commandquiver.android.core.SectionError
import com.github.commandquiver.android.core.SectionRules
import org.junit.Rule
import org.junit.Test

class SectionsScreenTest {

    @get:Rule
    val compose = createComposeRule()

    private val general = Section(uuid = "s-gen", name = "Generale", position = 0, isDefault = true)
    private val work = Section(uuid = "s-work", name = "Lavoro", position = 1, isDefault = false)

    private fun entry(uuid: String, section: String) = Entry(
        uuid = uuid, name = "Voce $uuid", content = "x", type = EntryType.PROMPT, tags = "",
        sectionUuid = section, createdAt = "", updatedAt = "",
    )

    /** Libreria in memoria con le stesse regole del repository: porta il filtro per sezioni accanto alla schermata. */
    @Composable
    private fun Harness(initial: Library) {
        var library by remember { mutableStateOf(initial) }
        var showSections by remember { mutableStateOf(true) }
        fun failure(error: SectionError?): String? = when (error) {
            null -> null
            SectionError.Empty -> "Il nome è obbligatorio"
            is SectionError.Duplicate -> "La sezione \"${error.name}\" esiste già"
            SectionError.DefaultNotDeletable -> "predefinita"
        }
        if (showSections) {
            SectionsScreen(
                library = library,
                actions = SectionsActions(
                    onCreate = { name, done ->
                        val error = SectionRules.validateName(name, library.sections, excludingUuid = null)
                        if (error == null) {
                            val next = SectionRules.nextPosition(library.sections)
                            library = library.copy(sections = library.sections + Section("s-${name.trim()}", name.trim(), next, false))
                        }
                        done(failure(error))
                    },
                    onRename = { uuid, name, done ->
                        val error = SectionRules.validateName(name, library.sections, excludingUuid = uuid)
                        if (error == null) {
                            library = library.copy(sections = library.sections.map { if (it.uuid == uuid) it.copy(name = name.trim()) else it })
                        }
                        done(failure(error))
                    },
                    onDelete = { uuid, done ->
                        val defaultUuid = library.sections.first { it.isDefault }.uuid
                        library = Library(
                            sections = library.sections.filter { it.uuid != uuid },
                            entries = library.entries.map { if (it.sectionUuid == uuid) it.copy(sectionUuid = defaultUuid) else it },
                        )
                        done(null)
                    },
                    onBack = { showSections = false },
                ),
            )
        } else {
            SectionChips(state = LibraryUiState(loaded = true, library = library), onSection = {})
        }
    }

    // Il dialog è modale e nasconde il FAB appena si apre: un tocco iniettato non ritrova il bersaglio per il rilascio
    private fun openNewSectionDialog() {
        compose.onNodeWithTag("section_add").performSemanticsAction(SemanticsActions.OnClick)
    }

    private fun show(library: Library) = compose.setItalianContent { Harness(library) }

    private fun twoSections() = Library(
        sections = listOf(general, work),
        entries = listOf(entry("e1", general.uuid), entry("e2", work.uuid), entry("e3", work.uuid)),
    )

    @Test
    fun createSection_appearsInLibraryFilter() {
        show(twoSections())
        openNewSectionDialog()
        compose.onNodeWithTag("section_name_field").performTextInput("Prova")
        compose.onNodeWithText("Salva").performClick()
        compose.onNodeWithText("Prova").assertIsDisplayed()
        compose.onNodeWithContentDescription("Indietro").performClick()
        compose.onNodeWithText("Prova", substring = true).assertIsDisplayed()
    }

    @Test
    fun duplicateName_showsErrorKeepsDialogAndText() {
        show(twoSections())
        openNewSectionDialog()
        compose.onNodeWithTag("section_name_field").performTextInput("lavoro")
        compose.onNodeWithText("Salva").performClick()
        compose.onNodeWithText("La sezione \"lavoro\" esiste già").assertIsDisplayed()
        compose.onNodeWithText("lavoro").assertIsDisplayed()
        compose.onNodeWithText("Salva").assertIsDisplayed()
    }

    @Test
    fun rename_updatesTheList() {
        show(twoSections())
        compose.onNodeWithContentDescription("Rinomina Lavoro").performClick()
        compose.onNodeWithTag("section_name_field").performTextReplacement("Nuovo")
        compose.onNodeWithText("Salva").performClick()
        compose.onNodeWithText("Nuovo").assertIsDisplayed()
    }

    @Test
    fun deleteSection_confirmsThenMovesEntriesToDefault() {
        show(twoSections())
        compose.onNodeWithContentDescription("Elimina Lavoro").performClick()
        compose.onNodeWithText("Le 2 voci andranno in Generale.").assertIsDisplayed()
        compose.onNodeWithText("Elimina").performClick()
        compose.onNodeWithContentDescription("Indietro").performClick()
        compose.onNodeWithText("Generale  3").assertIsDisplayed()
        compose.onNodeWithText("Lavoro", substring = true).assertDoesNotExist()
    }

    @Test
    fun deleteConfirmation_cancelKeepsTheSection() {
        show(twoSections())
        compose.onNodeWithContentDescription("Elimina Lavoro").performClick()
        compose.onNodeWithText("Annulla").performClick()
        compose.onNodeWithText("Lavoro").assertIsDisplayed()
    }

    @Test
    fun defaultSection_hasNoDeleteButton() {
        show(twoSections())
        compose.onNodeWithContentDescription("Elimina Generale").assertDoesNotExist()
        compose.onNodeWithContentDescription("Elimina Lavoro").assertIsDisplayed()
    }

    @Test
    fun singleSection_listsItWithoutDelete() {
        show(Library(sections = listOf(general), entries = emptyList()))
        compose.onNodeWithText("Generale").assertIsDisplayed()
        compose.onNodeWithContentDescription("Elimina Generale").assertDoesNotExist()
    }
}
