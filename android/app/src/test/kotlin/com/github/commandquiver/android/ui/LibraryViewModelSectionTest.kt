package com.github.commandquiver.android.ui

import androidx.lifecycle.viewModelScope
import com.github.commandquiver.android.R
import com.github.commandquiver.android.settings.SyncConfig
import com.github.commandquiver.android.sync.FakeGitHub
import com.github.commandquiver.android.sync.FileStore
import com.github.commandquiver.android.sync.GitHubClient
import com.github.commandquiver.android.sync.VaultRepository
import java.io.File
import java.nio.file.Files
import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Runnable
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestCoroutineScheduler
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test

private class SectionQueueDispatcher : CoroutineDispatcher() {
    private val queue = ArrayDeque<Runnable>()

    override fun dispatch(context: CoroutineContext, block: Runnable) {
        queue.addLast(block)
    }

    fun runNext(): Boolean = queue.removeFirstOrNull()?.also { it.run() } != null
}

private class SectionSettings(var config: SyncConfig? = null) : SettingsStore {
    override fun load(): SyncConfig? = config
    override fun save(config: SyncConfig) {
        this.config = config
    }
}

private class SectionTexts : UiTexts {
    override fun string(id: Int): String = "string:$id"
    override fun string(id: Int, vararg args: Any): String = "string:$id:${args.joinToString(",")}"
    override fun syncPushed(count: Int): String = "pushed:$count"
    override fun newFromPc(count: Int): String = "new:$count"
    override fun failure(error: Throwable): String = "failure:${error::class.simpleName}"
}

/** Crea, rinomina ed elimina sezioni: repository vero su cartella temporanea, GitHub finto. */
@OptIn(ExperimentalCoroutinesApi::class)
class LibraryViewModelSectionTest {

    private val scheduler = TestCoroutineScheduler()
    private val io = SectionQueueDispatcher()
    private val github = FakeGitHub()
    private val dir: File = Files.createTempDirectory("cq-vm-section").toFile()
    private val created = mutableListOf<LibraryViewModel>()
    private var baseline = 0
    private val puts get() = github.putCount - baseline
    private val savedConfig = SyncConfig(owner = FakeGitHub.OWNER, repo = FakeGitHub.REPO, path = "vault.json", token = FakeGitHub.TOKEN)

    private val pcVault = """
        {"format_version": 1, "last_modified": "",
         "sections": [
           {"uuid": "s-1", "name": "Generale", "icon": "folder", "position": 1, "is_default": 1, "updated_at": "2026-12-01 09:00:00"},
           {"uuid": "s-2", "name": "Rete", "icon": "folder", "position": 2, "is_default": 0, "updated_at": "2026-12-01 09:00:00"}],
         "entries": [], "tombstones": []}
    """.trimIndent()

    @Before
    fun setUp() {
        Dispatchers.setMain(StandardTestDispatcher(scheduler))
        github.write("vault.json", pcVault)
    }

    @After
    fun tearDown() {
        created.forEach { it.viewModelScope.cancel() }
        Dispatchers.resetMain()
        github.close()
        dir.deleteRecursively()
    }

    private fun settle() {
        while (true) {
            scheduler.runCurrent()
            if (!io.runNext()) break
        }
    }

    private fun loadedViewModel(config: SyncConfig? = savedConfig): LibraryViewModel {
        val settings = SectionSettings(config)
        val repository = VaultRepository(
            store = FileStore(dir),
            connect = { settings.load()?.let { GitHubClient(baseUrl = github.baseUrl, token = it.token) } },
            target = { settings.load()?.target },
        )
        val vm = LibraryViewModel(repository = repository, settings = settings, texts = SectionTexts(), io = io).also { created += it }
        settle()
        baseline = github.putCount
        return vm
    }

    private fun names(vm: LibraryViewModel) = vm.state.value.library.sections.map { it.name }

    private fun remoteNames(): List<String> = JSONObject(github.files.getValue("vault.json")).getJSONArray("sections")
        .let { a -> (0 until a.length()).map { a.getJSONObject(it).getString("name") } }

    private fun remoteTombstones(): List<String> = JSONObject(github.files.getValue("vault.json")).getJSONArray("tombstones")
        .let { a -> (0 until a.length()).map { a.getJSONObject(it).getString("uuid") } }

    @Test
    fun createSection_duplicateName_reportsMessageAndWritesNothing() {
        val vm = loadedViewModel()
        var error: String? = null
        var saved = false

        vm.createSection(name = " rete ", onSaved = { saved = true }, onError = { error = it })
        settle()

        assertEquals("string:${R.string.section_error_duplicate}:rete", error)
        assertEquals(false, saved)
        assertEquals(listOf("Generale", "Rete"), names(vm))
        assertEquals(0, puts)
    }

    @Test
    fun createSection_emptyName_reportsRequiredMessage() {
        val vm = loadedViewModel()
        var error: String? = null

        vm.createSection(name = "   ", onError = { error = it })
        settle()

        assertEquals("string:${R.string.section_error_empty}", error)
        assertEquals(0, puts)
    }

    @Test
    fun createSection_ok_showsSectionAndPushesWhenConfigured() {
        val vm = loadedViewModel()
        var saved = false

        vm.createSection(name = "  Docker ", onSaved = { saved = true })
        settle()

        assertEquals(true, saved)
        assertEquals(listOf("Generale", "Rete", "Docker"), names(vm))
        assertEquals(1, puts)
        assertEquals(listOf("Generale", "Rete", "Docker"), remoteNames())
    }

    @Test
    fun createSection_notConfigured_staysOnThePhoneWithoutSync() {
        val vm = loadedViewModel(config = null)

        vm.createSection(name = "Docker")
        settle()

        assertEquals(true, "Docker" in names(vm))
        assertEquals(0, puts)
    }

    @Test
    fun renameSection_ok_keepsPositionAndPushes() {
        val vm = loadedViewModel()

        vm.renameSection(uuid = "s-2", name = "Network")
        settle()

        assertEquals(listOf("Generale", "Network"), names(vm))
        assertEquals(1, puts)
        assertEquals(listOf("Generale", "Network"), remoteNames())
    }

    @Test
    fun renameSection_toOwnNameWithOtherCase_isAllowed() {
        val vm = loadedViewModel()
        var error: String? = null

        vm.renameSection(uuid = "s-2", name = "RETE", onError = { error = it })
        settle()

        assertNull(error)
        assertEquals(listOf("Generale", "RETE"), names(vm))
    }

    @Test
    fun renameSection_toAnotherSectionName_reportsDuplicateAndWritesNothing() {
        val vm = loadedViewModel()
        var error: String? = null

        vm.renameSection(uuid = "s-2", name = "generale", onError = { error = it })
        settle()

        assertEquals("string:${R.string.section_error_duplicate}:generale", error)
        assertEquals(listOf("Generale", "Rete"), names(vm))
        assertEquals(0, puts)
    }

    @Test
    fun deleteSection_default_reportsMessageAndKeepsIt() {
        val vm = loadedViewModel()
        var error: String? = null

        vm.deleteSection(uuid = "s-1", onError = { error = it })
        settle()

        assertEquals("string:${R.string.section_error_default_not_deletable}", error)
        assertEquals(listOf("Generale", "Rete"), names(vm))
        assertEquals(0, puts)
    }

    @Test
    fun deleteSection_ok_removesItAndPropagatesTombstone() {
        val vm = loadedViewModel()

        vm.deleteSection(uuid = "s-2")
        settle()

        assertEquals(listOf("Generale"), names(vm))
        assertEquals(1, puts)
        assertEquals(listOf("s-2"), remoteTombstones())
    }

    @Test
    fun deleteSection_unknownUuid_reportsFailure() {
        val vm = loadedViewModel()
        var error: String? = null

        vm.deleteSection(uuid = "nope", onError = { error = it })
        settle()

        assertEquals("failure:IllegalArgumentException", error)
        assertEquals(0, puts)
    }
}
