package com.github.commandquiver.android.ui

import com.github.commandquiver.android.core.ReleaseInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class UpdateViewModelTest {

    private val release = ReleaseInfo(versionName = "2.6.0", versionCode = 20600, apkUrl = "https://x/y.apk", notes = "")
    private val dispatcher = UnconfinedTestDispatcher()

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun init_checkFindsRelease_exposesIt() {
        val viewModel = UpdateViewModel(check = { release }, io = dispatcher)
        assertEquals(release, viewModel.available.value)
    }

    @Test
    fun dismiss_hidesTheRelease() {
        val viewModel = UpdateViewModel(check = { release }, io = dispatcher)
        viewModel.dismiss()
        assertNull(viewModel.available.value)
    }

    @Test
    fun init_checkFindsNothing_staysEmpty() {
        assertNull(UpdateViewModel(check = { null }, io = dispatcher).available.value)
    }

    // Si prova la funzione e non il ViewModel: un'eccezione in viewModelScope finisce all'handler del thread e
    // su JVM non fa fallire il test, quindi il test passerebbe anche senza protezione
    @Test
    fun checkOrNull_checkThrows_returnsNullInsteadOfCrashing() {
        assertNull(checkOrNull(onError = {}) { throw IllegalStateException("boom") })
    }

    @Test
    fun checkOrNull_checkSucceeds_returnsTheRelease() {
        assertEquals(release, checkOrNull { release })
    }
}
