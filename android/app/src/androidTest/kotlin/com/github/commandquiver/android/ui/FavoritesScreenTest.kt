package com.github.commandquiver.android.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.unit.dp
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import com.github.commandquiver.android.core.Entry
import com.github.commandquiver.android.core.EntryType
import com.github.commandquiver.android.core.Library
import org.junit.Assert.assertEquals
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.assertIsSelected
import com.github.commandquiver.android.core.LibrarySelection
import com.github.commandquiver.android.core.Section
import org.junit.Assert.assertTrue
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.center
import com.github.commandquiver.android.core.SortMode
import org.junit.Rule
import org.junit.Test

/** Stella sulle card, chip «Preferiti» e liste dei preferiti, in italiano. */
class FavoritesScreenTest {

    @get:Rule
    val compose = createComposeRule()

    private fun entry(uuid: String, name: String) = Entry(
        uuid = uuid, name = name, content = "", type = EntryType.PROMPT, tags = "",
        sectionUuid = "s-1", createdAt = "", updatedAt = "",
    )

    private val library = Library(
        sections = listOf(Section("s-1", "Generale", 0, true)),
        entries = listOf(entry("a", "Alfa"), entry("b", "Beta")),
    )

    private var copies = 0

    private fun show(
        initial: Set<String> = emptySet(),
        state: LibraryUiState = LibraryUiState(loaded = true, library = library),
        loaded: Boolean = true,
    ) =
        compose.setItalianContent {
            var favorites by remember { mutableStateOf(FavoritesState(loaded = loaded, uuids = initial)) }
            var selection by remember { mutableStateOf(state.selection) }
            LibraryScreen(
                state = state.copy(selection = selection),
                actions = LibraryActions(
                    onQuery = {}, onSection = { selection = it }, onSync = {}, onCopy = { copies++ }, onNewEntry = {}, onNewEntryWith = {},
                    onSettings = {}, onDemo = {}, onMessageShown = {},
                    onToggleFavorite = { uuid ->
                        favorites = favorites.copy(uuids = if (uuid in favorites.uuids) favorites.uuids - uuid else favorites.uuids + uuid)
                    },
                    onAddFavorite = { uuid -> favorites = favorites.copy(uuids = favorites.uuids + uuid) },
                ),
                showCopyHint = false,
                prefs = ListPrefs(favorites = favorites),
            )
        }

    @Test
    fun star_tapTurnsItOnWithoutCopying() {
        show()
        compose.onNodeWithContentDescription("Aggiungi Alfa ai preferiti").assertIsOff().performClick()

        compose.onNodeWithContentDescription("Togli Alfa dai preferiti").assertIsOn()
        compose.onNodeWithContentDescription("Aggiungi Beta ai preferiti").assertIsOff()
        assertEquals(0, copies)
    }

    @Test
    fun star_absentInDemoMode() {
        show(state = LibraryUiState(loaded = true, library = library, showingDemo = true))
        compose.onAllNodesWithContentDescription("Aggiungi Alfa ai preferiti").assertCountEquals(0)
    }

    @Test
    fun star_presentOutsideDemoModeWithA48dpTarget() {
        show()
        compose.onNodeWithContentDescription("Aggiungi Alfa ai preferiti").assertIsDisplayed()
            .assertWidthIsAtLeast(48.dp).assertHeightIsAtLeast(48.dp)
    }

    @Test
    fun star_absentUntilFavoritesAreRead() {
        show(loaded = false)
        compose.onAllNodesWithContentDescription("Aggiungi Alfa ai preferiti").assertCountEquals(0)
    }

    @Test
    fun chip_isFirstAndShowsOnlyStarredEntries() {
        show(initial = setOf("b"))
        val chip = compose.onNodeWithText("Preferiti  1")
        val chipLeft = chip.getBoundsInRoot().left
        val allLeft = compose.onNodeWithText("Tutte  2").getBoundsInRoot().left
        assertTrue(chipLeft < allLeft)

        chip.performClick()

        compose.onNodeWithText("Beta").assertIsDisplayed()
        compose.onAllNodesWithText("Alfa").assertCountEquals(0)
    }

    @Test
    fun favoritesView_withoutStars_explainsAndShowAllGoesBackToEverything() {
        show(state = LibraryUiState(loaded = true, library = library, selection = LibrarySelection.Favorites))
        compose.onNodeWithText("Nessun preferito").assertIsDisplayed()
        compose.onNodeWithText("Tocca la stella su una voce per trovarla qui").assertIsDisplayed()

        compose.onNodeWithText("Mostra tutte").performClick()

        compose.onNodeWithText("Tutte  2").assertIsSelected()
        compose.onNodeWithText("Alfa").assertIsDisplayed()
    }

    @Test
    fun chip_absentInDemoModeAndPresentOutside() {
        show(state = LibraryUiState(loaded = true, library = library, showingDemo = true))
        compose.onAllNodesWithText("Preferiti  0").assertCountEquals(0)
    }

    @Test
    fun chip_withoutStarsIsShown() {
        show()
        compose.onNodeWithText("Preferiti  0").assertIsDisplayed()
    }

    @Test
    fun sectionsScreen_doesNotListFavorites() {
        compose.setItalianContent {
            SectionsScreen(library = library, actions = SectionsActions(onCreate = { _, _ -> }, onRename = { _, _, _ -> }, onDelete = { _, _ -> }, onBack = {}))
        }
        compose.onNodeWithText("Generale").assertIsDisplayed()
        compose.onAllNodesWithText("Preferiti", substring = true).assertCountEquals(0)
    }

    @Test
    fun chips_shownWithoutSectionsBecauseOfFavorites() {
        show(state = LibraryUiState(loaded = true, library = library.copy(sections = emptyList())))
        compose.onNodeWithText("Preferiti  0").assertIsDisplayed()
        compose.onNodeWithText("Tutte  2").assertIsDisplayed()
    }

    @Test
    fun unstarInFavorites_offersUndoThatBringsTheEntryBack() {
        show(initial = setOf("a"), state = LibraryUiState(loaded = true, library = library, selection = LibrarySelection.Favorites))
        compose.onNodeWithContentDescription("Togli Alfa dai preferiti").performClick()

        compose.onNodeWithText("Nessun preferito").assertIsDisplayed()
        compose.onNodeWithText("Tolta dai preferiti").assertIsDisplayed()
        compose.onNodeWithText("Annulla").performClick()

        compose.onNodeWithContentDescription("Togli Alfa dai preferiti").assertIsOn()
    }

    @Test
    fun unstarOutsideFavorites_showsNoUndo() {
        show(initial = setOf("a"))
        compose.onNodeWithContentDescription("Togli Alfa dai preferiti").performClick()

        compose.onNodeWithContentDescription("Aggiungi Alfa ai preferiti").assertIsOff()
        compose.onAllNodesWithText("Tolta dai preferiti").assertCountEquals(0)
    }

    // Ordine personale a, b, c con la stella su Beta: a schermo Beta, poi Alfa e Gamma
    private fun showPersonal(
        onMove: (List<String>, String, Boolean) -> Unit = { _, _, _ -> },
        onDragTo: (List<String>, String, Int) -> Unit = { _, _, _ -> },
    ) = compose.setItalianContent {
        LibraryScreen(
            state = LibraryUiState(loaded = true, library = library.copy(entries = library.entries + entry("c", "Gamma"))),
            actions = LibraryActions(
                onQuery = {}, onSection = {}, onSync = {}, onCopy = {}, onNewEntry = {}, onNewEntryWith = {},
                onSettings = {}, onDemo = {}, onMessageShown = {}, onMove = onMove, onDragTo = onDragTo,
            ),
            showCopyHint = false,
            prefs = ListPrefs(
                order = OrderState(sort = SortMode.PERSONAL, positions = mapOf("a" to 0, "b" to 1, "c" to 2)),
                favorites = FavoritesState(loaded = true, uuids = setOf("b")),
            ),
        )
    }

    @Test
    fun personalOrder_moveButtonsStopAtTheFavoritesBoundary() {
        showPersonal()
        compose.onAllNodesWithContentDescription("Sposta giù Beta").assertCountEquals(0)
        compose.onAllNodesWithContentDescription("Sposta su Alfa").assertCountEquals(0)
        compose.onNodeWithContentDescription("Sposta giù Alfa").assertIsDisplayed()
    }

    @Test
    fun personalOrder_moveReportsOnlyTheEntryGroup() {
        var seen: Triple<List<String>, String, Boolean>? = null
        showPersonal(onMove = { visible, uuid, up -> seen = Triple(visible, uuid, up) })

        compose.onNodeWithContentDescription("Sposta giù Alfa").performClick()

        assertEquals(Triple(listOf("a", "c"), "a", false), seen)
    }

    @Test
    fun personalOrder_dragStopsAtTheFavoritesBoundary() {
        var seen: Triple<List<String>, String, Int>? = null
        showPersonal(onDragTo = { visible, uuid, target -> seen = Triple(visible, uuid, target) })
        compose.onNodeWithText("Gamma").performTouchInput {
            down(center)
            advanceEventTime(800)
            moveBy(androidx.compose.ui.geometry.Offset(0f, -2 * height.toFloat()), delayMillis = 500)
            up()
        }
        compose.waitForIdle()

        // Gamma sale sopra Alfa ma non sopra Beta, il preferito
        assertEquals(Triple(listOf("a", "c"), "c", 0), seen)
    }

    @Test
    fun unstarWhileADeleteCanBeUndone_keepsTheDeleteUndoOnScreen() {
        // Gamma è eliminata ma ancora annullabile: il suo «Annulla» non deve sparire per una stella tolta
        show(
            initial = setOf("a"),
            state = LibraryUiState(loaded = true, library = library, selection = LibrarySelection.Favorites, pendingDeleteUuid = "c"),
        )
        compose.onNodeWithText("Eliminata").assertIsDisplayed()

        compose.onNodeWithContentDescription("Togli Alfa dai preferiti").performClick()
        compose.waitForIdle()

        compose.onNodeWithText("Eliminata").assertIsDisplayed()
    }

    @Test
    fun unstarWithoutAPendingDelete_showsItsOwnUndo() {
        // Caso appaiato: senza eliminazioni in corso l'avviso della stella compare subito
        show(initial = setOf("a"), state = LibraryUiState(loaded = true, library = library, selection = LibrarySelection.Favorites))
        compose.onNodeWithContentDescription("Togli Alfa dai preferiti").performClick()
        compose.onNodeWithText("Tolta dai preferiti").assertIsDisplayed()
    }

    private val withGamma get() = library.copy(entries = library.entries + entry("c", "Gamma"))

    @Test
    fun searchFromFavorites_showsFavoritesThenOtherEntriesUnderHeaders() {
        show(initial = setOf("b"), state = LibraryUiState(loaded = true, library = withGamma, selection = LibrarySelection.Favorites, query = "a"))

        compose.onNodeWithText("Preferiti").assertIsDisplayed()
        compose.onNodeWithText("Altre voci").assertIsDisplayed()
        compose.onAllNodesWithContentDescription("Togli Beta dai preferiti").assertCountEquals(1)
        compose.onAllNodesWithContentDescription("Aggiungi Alfa ai preferiti").assertCountEquals(1)
        compose.onAllNodesWithContentDescription("Aggiungi Gamma ai preferiti").assertCountEquals(1)
        val favoritesTop = compose.onNodeWithText("Preferiti").getBoundsInRoot().top
        val othersTop = compose.onNodeWithText("Altre voci").getBoundsInRoot().top
        assertTrue(favoritesTop < othersTop)
    }

    @Test
    fun searchFromFavorites_withOnlyOtherMatches_showsOnlyTheOthersHeader() {
        show(initial = setOf("b"), state = LibraryUiState(loaded = true, library = withGamma, selection = LibrarySelection.Favorites, query = "gam"))

        compose.onNodeWithText("Altre voci").assertIsDisplayed()
        compose.onAllNodesWithText("Preferiti").assertCountEquals(0)
    }

    @Test
    fun searchInASection_hasNoHeaders() {
        show(initial = setOf("b"), state = LibraryUiState(loaded = true, library = withGamma, selection = LibrarySelection.Section("s-1"), query = "a"))

        compose.onNodeWithText("Gamma").assertIsDisplayed()
        compose.onAllNodesWithText("Altre voci").assertCountEquals(0)
    }
}
