package com.github.commandquiver.android.ui

import com.github.commandquiver.android.core.SortMode
import com.github.commandquiver.android.settings.SortPreference
import com.github.commandquiver.android.sync.FileStore
import java.io.File
import java.nio.file.Files
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

private class FakeSortPreference(override var sortMode: SortMode = SortMode.NAME_ASC) : SortPreference

@OptIn(ExperimentalCoroutinesApi::class)
class OrderViewModelTest {

    private val dir: File = Files.createTempDirectory("order-vm").toFile()
    private val store = FileStore(dir)
    private val preference = FakeSortPreference()

    @Before
    fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @After
    fun tearDown() {
        Dispatchers.resetMain()
        dir.deleteRecursively()
    }

    private fun viewModel() = OrderViewModel(store = store, preference = preference, io = Dispatchers.Unconfined)

    @Test
    fun setSort_persistsAndReloadsInNewInstance() {
        viewModel().setSort(SortMode.RECENT)

        assertEquals(SortMode.RECENT, preference.sortMode)
        assertEquals(SortMode.RECENT, viewModel().state.value.sort)
    }

    @Test
    fun moveEntry_writesOrderAndReloadsInNewInstance() {
        val vm = viewModel()
        vm.setSort(SortMode.PERSONAL)

        vm.moveEntry(visible = listOf("a", "b", "c"), uuid = "a", up = false)

        assertEquals(mapOf("b" to 0, "a" to 1, "c" to 2), store.readOrder())
        assertEquals(store.readOrder(), viewModel().state.value.positions)
    }

    @Test
    fun moveEntry_atTheEdge_changesNothing() {
        val vm = viewModel()

        vm.moveEntry(visible = listOf("a", "b"), uuid = "a", up = true)

        assertEquals(emptyMap<String, Int>(), store.readOrder())
        assertEquals(emptyMap<String, Int>(), vm.state.value.positions)
    }

    @Test
    fun moveEntryTo_writesOrderAndReloadsInNewInstance() {
        val vm = viewModel()

        vm.moveEntryTo(visible = listOf("a", "b", "c"), uuid = "c", targetIndex = 0)

        assertEquals(mapOf("c" to 0, "a" to 1, "b" to 2), store.readOrder())
        assertEquals(store.readOrder(), viewModel().state.value.positions)
    }

    @Test
    fun moveEntryTo_sameRow_changesNothing() {
        val vm = viewModel()

        vm.moveEntryTo(visible = listOf("a", "b"), uuid = "a", targetIndex = 0)

        assertEquals(emptyMap<String, Int>(), store.readOrder())
    }

    @Test
    fun savedOrder_isLoadedAtStart() {
        store.writeOrder(mapOf("x" to 3))

        assertEquals(mapOf("x" to 3), viewModel().state.value.positions)
    }
}
