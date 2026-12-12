package com.github.commandquiver.android.ui

import androidx.lifecycle.viewModelScope
import com.github.commandquiver.android.core.EntryDraft
import com.github.commandquiver.android.core.EntryType
import com.github.commandquiver.android.core.LibrarySelection
import com.github.commandquiver.android.settings.SyncConfig
import com.github.commandquiver.android.sync.FileStore
import com.github.commandquiver.android.sync.VaultRepository
import java.io.File
import java.nio.file.Files
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test

private class FavoritesNoSettings : SettingsStore {
    override fun load(): SyncConfig? = null
    override fun save(config: SyncConfig) = Unit
}

private class FavoritesTexts : UiTexts {
    override fun string(id: Int): String = "string:$id"
    override fun syncPushed(count: Int): String = "pushed:$count"
    override fun newFromPc(count: Int): String = "new:$count"
    override fun failure(error: Throwable): String = "failure:${error::class.simpleName}"
}

/** Vista di avvio sui Preferiti e pulizia delle stelle orfane: repository vero su cartella temporanea, niente rete. */
@OptIn(ExperimentalCoroutinesApi::class)
class LibraryViewModelFavoritesTest {

    private val dir: File = Files.createTempDirectory("cq-vm-favorites").toFile()
    private val repository = VaultRepository(store = FileStore(dir), connect = { null }, target = { null })
    private val created = mutableListOf<LibraryViewModel>()

    @Before
    fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @After
    fun tearDown() {
        created.forEach { it.viewModelScope.cancel() }
        Dispatchers.resetMain()
        dir.deleteRecursively()
    }

    private fun add(name: String): String =
        repository.addEntry(EntryDraft(name = name, content = "x", type = EntryType.PROMPT, tags = "", sectionUuid = "")).uuid

    private fun viewModel() = LibraryViewModel(repository = repository, settings = FavoritesNoSettings(), texts = FavoritesTexts(), io = Dispatchers.Unconfined)
        .also { created += it }

    @Test
    fun start_withAFavorite_opensFavoritesAndReturnsTheExistingEntries() {
        val alfa = add("Alfa")
        val beta = add("Beta")
        val vm = viewModel()

        val existing = vm.applyStartSelection(favorites = setOf(alfa, "gone"))

        assertEquals(LibrarySelection.Favorites, vm.state.value.selection)
        assertEquals(setOf(alfa, beta), existing)
    }

    @Test
    fun start_withOnlyOrphanFavorites_staysOnAll() {
        add("Alfa")
        val vm = viewModel()

        vm.applyStartSelection(favorites = setOf("gone"))

        assertEquals(LibrarySelection.All, vm.state.value.selection)
    }

    @Test
    fun start_isAppliedOnlyOnce() {
        val alfa = add("Alfa")
        val vm = viewModel()
        vm.applyStartSelection(favorites = setOf(alfa))
        vm.setSelection(LibrarySelection.All)

        val second = vm.applyStartSelection(favorites = setOf(alfa))

        assertNull(second)
        assertEquals(LibrarySelection.All, vm.state.value.selection)
    }

    @Test
    fun start_afterALoadError_staysOnAllAndDoesNotPrune() {
        add("Alfa")
        File(dir, FileStore.WORKING_FILE).writeText("{broken")
        val vm = viewModel()

        val existing = vm.applyStartSelection(favorites = setOf("anything"))

        assertEquals(LibrarySelection.All, vm.state.value.selection)
        assertNull(existing)
    }

    @Test
    fun start_keepsTheStarOfAnEntryWhoseDeleteCanStillBeUndone() {
        val alfa = add("Alfa")
        add("Beta")
        val vm = viewModel()
        vm.requestDelete(alfa)

        val existing = vm.applyStartSelection(favorites = setOf(alfa))

        assertEquals(true, existing!!.contains(alfa))
    }

    private val draft = EntryDraft(name = "Nuova", content = "y", type = EntryType.PROMPT, tags = "", sectionUuid = "")

    @Test
    fun addEntry_reportsTheNewUuidBeforeTheListShowsIt() {
        val vm = viewModel()
        var created: String? = null
        var listedWhenReported: Boolean? = null

        vm.addEntry(draft, onCreated = { uuid ->
            created = uuid
            listedWhenReported = vm.state.value.library.entries.any { it.uuid == uuid }
        })

        val saved = vm.state.value.library.entries.single { it.name == "Nuova" }
        assertEquals(saved.uuid, created)
        assertEquals(false, listedWhenReported)
    }

    @Test
    fun addEntry_failedSave_doesNotReport() {
        val vm = viewModel()
        File(dir, FileStore.WORKING_FILE).writeText("{broken")
        var created: String? = null

        vm.addEntry(draft, onCreated = { created = it })

        assertNull(created)
        assertEquals(EditorSave.IDLE, vm.state.value.editorSave)
    }
}
