package com.github.commandquiver.android.ui

import com.github.commandquiver.android.sync.FileStore
import java.io.File
import java.nio.file.Files
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class FavoritesViewModelTest {

    private val dir: File = Files.createTempDirectory("favorites-vm").toFile()
    private val store = FileStore(dir)
    private val favoritesFile = File(dir, FileStore.FAVORITES_FILE)

    @Before
    fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @After
    fun tearDown() {
        Dispatchers.resetMain()
        dir.deleteRecursively()
    }

    private fun viewModel(io: CoroutineDispatcher = Dispatchers.Unconfined) = FavoritesViewModel(store = store, io = io)

    @Test
    fun init_readsSavedFavoritesAndMarksLoaded() {
        store.writeFavorites(setOf("a"))

        val state = viewModel().state.value

        assertTrue(state.loaded)
        assertEquals(setOf("a"), state.uuids)
    }

    @Test
    fun toggle_persistsAndReloadsInNewInstance() {
        viewModel().toggle("a")

        assertEquals(setOf("a"), store.readFavorites())
        assertEquals(setOf("a"), viewModel().state.value.uuids)
    }

    @Test
    fun toggle_twiceRemovesTheFavorite() {
        val vm = viewModel()

        vm.toggle("a")
        vm.toggle("a")

        assertEquals(emptySet<String>(), vm.state.value.uuids)
        assertEquals(emptySet<String>(), store.readFavorites())
    }

    @Test
    fun add_keepsAnExistingFavoriteAndAddsANewOne() {
        val vm = viewModel()
        vm.toggle("a")

        vm.add("a")
        vm.add("b")

        assertEquals(setOf("a", "b"), store.readFavorites())
    }

    @Test
    fun toggle_beforeTheFileIsRead_isIgnoredAndDoesNotOverwriteIt() {
        store.writeFavorites(setOf("saved"))
        val io = StandardTestDispatcher()
        val vm = viewModel(io = io)

        vm.toggle("new")
        assertFalse(vm.state.value.loaded)
        io.scheduler.advanceUntilIdle()

        assertEquals(setOf("saved"), vm.state.value.uuids)
        assertEquals(setOf("saved"), store.readFavorites())
    }

    @Test
    fun prune_dropsOnlyOrphans() {
        store.writeFavorites(setOf("a", "gone"))

        viewModel().prune(existing = setOf("a"))

        assertEquals(setOf("a"), store.readFavorites())
    }

    @Test
    fun prune_withoutOrphans_doesNotWrite() {
        store.writeFavorites(setOf("a"))
        favoritesFile.setLastModified(1_000L)

        viewModel().prune(existing = setOf("a"))

        assertEquals(1_000L, favoritesFile.lastModified())
        // Caso appaiato: con un orfano il file viene riscritto, quindi la data può cambiare
        viewModel().prune(existing = emptySet())
        assertTrue(favoritesFile.lastModified() != 1_000L)
    }
}
