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
import org.junit.Rule
import org.junit.Test

/** Stella sulle card, chip «Preferiti» e liste dei preferiti, in italiano. */
class FavoritesScreenTest {

    @get:Rule
    val compose = createComposeRule()

    private fun entry(uuid: String, name: String) = Entry(
        uuid = uuid, name = name, content = "", type = EntryType.PROMPT, tags = "",
        sectionUuid = "", createdAt = "", updatedAt = "",
    )

    private val library = Library(sections = emptyList(), entries = listOf(entry("a", "Alfa"), entry("b", "Beta")))

    private var copies = 0

    private fun show(
        initial: Set<String> = emptySet(),
        state: LibraryUiState = LibraryUiState(loaded = true, library = library),
        loaded: Boolean = true,
    ) =
        compose.setItalianContent {
            var favorites by remember { mutableStateOf(FavoritesState(loaded = loaded, uuids = initial)) }
            LibraryScreen(
                state = state,
                actions = LibraryActions(
                    onQuery = {}, onSection = {}, onSync = {}, onCopy = { copies++ }, onNewEntry = {}, onNewEntryWith = {},
                    onSettings = {}, onDemo = {}, onMessageShown = {},
                    onToggleFavorite = { uuid ->
                        favorites = favorites.copy(uuids = if (uuid in favorites.uuids) favorites.uuids - uuid else favorites.uuids + uuid)
                    },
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
}
