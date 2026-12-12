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

    @Test
    fun toggle_whenTheFileCannotBeWritten_keepsTheStarInMemoryWithoutCrashing() {
        val blocked = Files.createTempFile("favorites-blocked", ".tmp").toFile()
        val uncaught = mutableListOf<Throwable>()
        val reported = mutableListOf<java.io.IOException>()
        val vm = FavoritesViewModel(store = FileStore(blocked), io = Dispatchers.Unconfined, onStorageError = { reported += it })
        val thread = Thread.currentThread()
        val previous = thread.uncaughtExceptionHandler
        // Su Android un'eccezione non gestita in viewModelScope chiude l'app: qui la si raccoglie
        thread.uncaughtExceptionHandler = Thread.UncaughtExceptionHandler { _, error -> uncaught += error }
        try {
            vm.toggle("a")
        } finally {
            thread.uncaughtExceptionHandler = previous
            blocked.delete()
        }

        assertEquals(emptyList<Throwable>(), uncaught)
        assertEquals(1, reported.size)
        assertEquals(setOf("a"), vm.state.value.uuids)
    }

    @Test
    fun toggle_whenTheFileCanBeWritten_persists() {
        // Caso appaiato del precedente: con una cartella vera la scrittura avviene
        viewModel().toggle("a")
        assertTrue(favoritesFile.exists())
    }

    @Test
    fun init_whenTheFileCannotBeRead_loadsEmptyWithoutCrashing() {
        favoritesFile.mkdirs() // una cartella al posto del file: readText fallisce con IOException
        val uncaught = mutableListOf<Throwable>()
        val reported = mutableListOf<java.io.IOException>()
        val thread = Thread.currentThread()
        val previous = thread.uncaughtExceptionHandler
        thread.uncaughtExceptionHandler = Thread.UncaughtExceptionHandler { _, error -> uncaught += error }
        val state = try {
            FavoritesViewModel(store = store, io = Dispatchers.Unconfined, onStorageError = { reported += it }).state.value
        } finally {
            thread.uncaughtExceptionHandler = previous
        }

        assertEquals(emptyList<Throwable>(), uncaught)
        assertEquals(FavoritesState(loaded = true, uuids = emptySet()), state)
        assertEquals(1, reported.size)
    }

    @Test
    fun toggle_afterAFailedRead_staysInMemoryAndNeverOverwritesTheFile() {
        favoritesFile.mkdirs() // illeggibile: una scrittura qui cancellerebbe le stelle salvate se il guasto passa
        val reported = mutableListOf<java.io.IOException>()
        val vm = FavoritesViewModel(store = store, io = Dispatchers.Unconfined, onStorageError = { reported += it })

        vm.toggle("a")

        assertEquals(setOf("a"), vm.state.value.uuids)
        assertEquals(1, reported.size)
        assertTrue(favoritesFile.isDirectory)
    }
}
