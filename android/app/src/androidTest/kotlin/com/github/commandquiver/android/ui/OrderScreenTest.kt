package com.github.commandquiver.android.ui

import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.center
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import com.github.commandquiver.android.core.Entry
import com.github.commandquiver.android.core.EntryType
import com.github.commandquiver.android.core.Library
import com.github.commandquiver.android.core.SortMode
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

/** Selettore dell'ordinamento e «Sposta su/giù» sulla card, in italiano. */
class OrderScreenTest {

    @get:Rule
    val compose = createComposeRule()

    private fun entry(uuid: String, name: String) = Entry(
        uuid = uuid, name = name, content = "", type = EntryType.PROMPT, tags = "",
        sectionUuid = "", createdAt = "", updatedAt = "",
    )

    private val library = Library(sections = emptyList(), entries = listOf(entry("a", "Alfa"), entry("b", "Beta"), entry("c", "Gamma")))

    private fun show(
        sort: SortMode,
        query: String = "",
        onSort: (SortMode) -> Unit = {},
        onMove: (List<String>, String, Boolean) -> Unit = { _, _, _ -> },
        onDragTo: (List<String>, String, Int) -> Unit = { _, _, _ -> },
    ) = compose.setItalianContent {
        LibraryScreen(
            state = LibraryUiState(loaded = true, library = library, query = query),
            actions = LibraryActions(
                onQuery = {}, onSection = {}, onSync = {}, onCopy = {}, onNewEntry = {}, onNewEntryWith = {},
                onSettings = {}, onDemo = {}, onMessageShown = {}, onSort = onSort, onMove = onMove, onDragTo = onDragTo,
            ),
            showCopyHint = false,
            prefs = ListPrefs(order = OrderState(sort = sort, positions = mapOf("a" to 0, "b" to 1, "c" to 2))),
        )
    }

    @Test
    fun moveButtons_onlyInPersonalOrder_andNotAtTheEdges() {
        show(SortMode.PERSONAL)
        compose.onAllNodesWithContentDescription("Sposta su Alfa").assertCountEquals(0)
        compose.onNodeWithContentDescription("Sposta giù Alfa").assertIsDisplayed()
        compose.onNodeWithContentDescription("Sposta su Beta").assertIsDisplayed()
        compose.onNodeWithContentDescription("Sposta giù Beta").assertIsDisplayed()
        compose.onAllNodesWithContentDescription("Sposta giù Gamma").assertCountEquals(0)
    }

    @Test
    fun moveButtons_hiddenInOtherOrdersAndDuringSearch() {
        show(SortMode.NAME_ASC)
        compose.onAllNodesWithContentDescription("Sposta giù Alfa").assertCountEquals(0)
    }

    @Test
    fun moveButtons_hiddenWhileSearching() {
        show(SortMode.PERSONAL, query = "a")
        compose.onAllNodesWithContentDescription("Sposta giù Alfa").assertCountEquals(0)
    }

    @Test
    fun moveDown_reportsVisibleOrderAndEntry() {
        var seen: Triple<List<String>, String, Boolean>? = null
        show(SortMode.PERSONAL, onMove = { visible, uuid, up -> seen = Triple(visible, uuid, up) })
        compose.onNodeWithContentDescription("Sposta giù Alfa").performClick()
        assertEquals(Triple(listOf("a", "b", "c"), "a", false), seen)
    }

    @Test
    fun sortMenu_announcesCurrentAndSelectsAnother() {
        var chosen: SortMode? = null
        show(SortMode.NAME_ASC, onSort = { chosen = it })
        compose.onNodeWithContentDescription("Ordinamento: A-Z").performClick()
        // Il testo «A-Z» sta anche sul bottone: la voce del menu è quella selezionata
        compose.onNode(hasText("A-Z") and isSelected()).assertIsDisplayed()
        compose.onNode(hasText("Z-A") and isSelected()).assertDoesNotExist()
        compose.onNodeWithText("Più recenti").performClick()
        assertEquals(SortMode.RECENT, chosen)
    }

    @Test
    fun longPressAndDrag_thirdCardToTop_reportsTargetRow() {
        var seen: Triple<List<String>, String, Int>? = null
        show(SortMode.PERSONAL, onDragTo = { visible, uuid, target -> seen = Triple(visible, uuid, target) })
        compose.onNodeWithText("Gamma").performTouchInput {
            down(center)
            advanceEventTime(800)
            moveBy(androidx.compose.ui.geometry.Offset(0f, -2 * height.toFloat()), delayMillis = 500)
            up()
        }
        compose.waitForIdle()
        assertEquals(Triple(listOf("a", "b", "c"), "c", 0), seen)
    }

    @Test
    fun dragIsOffOutsidePersonalOrder() {
        var called = false
        show(SortMode.NAME_ASC, onDragTo = { _, _, _ -> called = true })
        compose.onNodeWithText("Gamma").performTouchInput {
            down(center)
            advanceEventTime(800)
            moveBy(androidx.compose.ui.geometry.Offset(0f, -2 * height.toFloat()), delayMillis = 500)
            up()
        }
        compose.waitForIdle()
        assertEquals(false, called)
    }
}
