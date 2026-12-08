package com.github.commandquiver.android.ui

import androidx.lifecycle.viewModelScope
import com.github.commandquiver.android.R
import com.github.commandquiver.android.core.EntryType
import com.github.commandquiver.android.settings.SyncConfig
import com.github.commandquiver.android.core.EntryDraft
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
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** Coda manuale per il lavoro "IO": il test decide quando e in che ordine i blocchi bloccanti girano. */
private class QueueDispatcher : CoroutineDispatcher() {
    private val queue = ArrayDeque<Runnable>()

    override fun dispatch(context: CoroutineContext, block: Runnable) {
        queue.addLast(block)
    }

    fun runNext(): Boolean = queue.removeFirstOrNull()?.also { it.run() } != null
}

private class FakeSettings(var config: SyncConfig? = null) : SettingsStore {
    override fun load(): SyncConfig? = config
    override fun save(config: SyncConfig) {
        this.config = config
    }
}

private class FakeTexts : UiTexts {
    override fun string(id: Int): String = "string:$id"
    override fun syncPushed(count: Int): String = "pushed:$count"
    override fun newFromPc(count: Int): String = "new:$count"
    override fun failure(error: Throwable): String = "failure:${error::class.simpleName}"
}

@OptIn(ExperimentalCoroutinesApi::class)
class LibraryViewModelTest {

    private val scheduler = TestCoroutineScheduler()
    private val io = QueueDispatcher()
    private val github = FakeGitHub()
    private val dir: File = Files.createTempDirectory("cq-vm").toFile()
    private val texts = FakeTexts()
    private var connectCalls = 0

    private val savedConfig = SyncConfig(owner = FakeGitHub.OWNER, repo = FakeGitHub.REPO, path = "vault.json", token = FakeGitHub.TOKEN)

    private val pcVault = vaultJson(sections = listOf("s-1" to "Generale", "s-2" to "Rete"))

    private fun vaultJson(sections: List<Pair<String, String>>): String {
        val sectionsJson = sections.mapIndexed { index, (uuid, name) ->
            """{"uuid": "$uuid", "name": "$name", "icon": "folder", "position": ${index + 1},
                "is_default": ${if (index == 0) 1 else 0}, "updated_at": "2026-12-01 09:00:00"}"""
        }.joinToString(",")
        return """
            {"format_version": 1, "last_modified": "", "sections": [$sectionsJson],
             "entries": [{"uuid": "pc-1", "name": "Disco", "content": "df -h", "type": "shell", "tags": "",
                          "created_at": "2026-12-01 09:00:00", "updated_at": "2026-12-01 09:00:00",
                          "section_uuid": "s-1"}],
             "tombstones": []}
        """.trimIndent()
    }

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

    private fun text(id: Int) = texts.string(id)

    private fun repositoryFor(settings: FakeSettings) = VaultRepository(
        store = FileStore(dir),
        connect = {
            connectCalls++
            settings.load()?.let { GitHubClient(baseUrl = github.baseUrl, token = it.token) }
        },
        target = { settings.load()?.target },
    )

    private val created = mutableListOf<LibraryViewModel>()

    private fun newViewModel(settings: FakeSettings): LibraryViewModel {
        return LibraryViewModel(
            repository = repositoryFor(settings),
            settings = settings,
            newClient = { token -> GitHubClient(baseUrl = github.baseUrl, token = token) },
            texts = texts,
            io = io,
        ).also { created += it }
    }

    /** Fa girare Main e la coda IO finché non resta niente da fare. */
    private fun settle() {
        while (true) {
            scheduler.runCurrent()
            if (!io.runNext()) break
        }
    }

    private fun draft(name: String = "Nuova", content: String = "echo ciao") =
        EntryDraft(name = name, content = content, type = EntryType.SHELL, tags = "", sectionUuid = "s-1")

    private fun remoteNames(): List<String> {
        val entries = org.json.JSONObject(github.files.getValue("vault.json")).getJSONArray("entries")
        return (0 until entries.length()).map { entries.getJSONObject(it).getString("name") }
    }

    // --- caricamento iniziale ---

    @Test
    fun init_configured_syncsAndShowsPcEntries() {
        val vm = newViewModel(FakeSettings(savedConfig))

        settle()

        val state = vm.state.value
        assertTrue(state.loaded)
        assertTrue(state.configured)
        assertFalse(state.syncing)
        assertEquals(listOf("Disco"), state.library.entries.map { it.name })
        assertEquals(emptySet<String>(), state.pending)
        assertEquals(texts.newFromPc(1), state.message)
        assertEquals(0, github.putCount)
    }

    @Test
    fun init_configuredWithCorruptWorking_syncsAndRepairsTheLibrary() {
        dir.mkdirs()
        File(dir, FileStore.WORKING_FILE).writeText("{rotto")
        val vm = newViewModel(FakeSettings(savedConfig))

        settle()

        val state = vm.state.value
        assertNull(state.loadError)
        assertTrue(state.configured)
        assertEquals(listOf("Disco"), state.library.entries.map { it.name })
    }

    @Test
    fun init_notConfigured_showsEmptyLibraryWithoutTouchingTheNetwork() {
        val vm = newViewModel(FakeSettings())

        settle()

        val state = vm.state.value
        assertTrue(state.loaded)
        assertFalse(state.configured)
        assertEquals(emptyList<String>(), state.library.entries.map { it.name })
        assertNull(state.message)
        assertEquals(0, connectCalls)
    }

    // --- sync concorrenti ---

    @Test
    fun sync_requestedRepeatedlyWhileRunning_collapsesIntoOneResync() {
        val vm = newViewModel(FakeSettings(savedConfig))
        settle()
        val before = connectCalls

        vm.sync()
        scheduler.runCurrent()
        assertTrue(vm.state.value.syncing)
        vm.sync()
        vm.sync()
        settle()

        // Un giro più un solo resync: le due richieste extra non lanciano sync paralleli né due giri in più
        assertEquals(2, connectCalls - before)
        assertFalse(vm.state.value.syncing)
    }

    @Test
    fun sync_notRequestedWhileRunning_runsExactlyOnePass() {
        val vm = newViewModel(FakeSettings(savedConfig))
        settle()
        val before = connectCalls

        vm.sync()
        settle()

        assertEquals(1, connectCalls - before)
    }

    @Test
    fun sync_entryCreatedWhileRunning_isPushedByTheResync() {
        val settings = FakeSettings(savedConfig)
        val vm = newViewModel(settings)
        settle()
        val repository = repositoryFor(settings)

        vm.sync()
        scheduler.runCurrent()
        io.runNext() // il giro di sync ha già letto la coda: vuota
        repository.addEntry(draft(name = "Durante il sync"))
        vm.sync() // la voce appena creata chiede un sync mentre l'altro è ancora in corso
        settle()

        assertEquals(listOf("Disco", "Durante il sync"), remoteNames())
        assertEquals(emptySet<String>(), vm.state.value.pending)
        assertFalse(vm.state.value.syncing)
    }

    @Test
    fun sync_requestedWhileTheRunIsFinishing_stillPushesTheNewEntry() {
        val settings = FakeSettings(savedConfig)
        val vm = newViewModel(settings)
        settle()
        val repository = repositoryFor(settings)

        vm.sync()
        scheduler.runCurrent()
        io.runNext() // giro di sync a coda vuota
        scheduler.runCurrent() // il giro finisce e parte il reload finale, con syncing ancora true
        assertTrue(vm.state.value.syncing)
        repository.addEntry(draft(name = "A fine giro"))
        vm.sync()
        settle()

        assertEquals(listOf("Disco", "A fine giro"), remoteNames())
        assertEquals(emptySet<String>(), vm.state.value.pending)
        assertFalse(vm.state.value.syncing)
    }

    // --- errori e cancellazione ---

    @Test
    fun sync_githubFails_showsFailureMessageAndStopsSyncing() {
        val vm = newViewModel(FakeSettings(savedConfig))
        settle()
        github.nextResponse = Triple(401, emptyMap(), "{\"message\":\"Bad credentials\"}")

        vm.sync()
        settle()

        assertEquals("failure:GitHubException", vm.state.value.message)
        assertFalse(vm.state.value.syncing)
    }

    @Test
    fun sync_scopeCancelledWhileRunning_leavesStateUntouched() {
        val vm = newViewModel(FakeSettings(savedConfig))
        settle()
        vm.consumeMessage()

        vm.sync()
        scheduler.runCurrent()
        vm.viewModelScope.cancel()
        io.runNext()
        settle()

        // Una cancellazione non è un errore da mostrare: niente messaggio, niente reload dopo la morte del VM
        assertNull(vm.state.value.message)
        assertTrue(vm.state.value.syncing)
    }

    // --- sezione selezionata ---

    @Test
    fun sync_selectedSectionRemovedOnPc_fallsBackToAll() {
        val vm = newViewModel(FakeSettings(savedConfig))
        settle()
        vm.setSection("s-2")
        assertEquals("s-2", vm.state.value.sectionUuid)

        github.write("vault.json", vaultJson(sections = listOf("s-1" to "Generale")))
        vm.sync()
        settle()

        assertNull(vm.state.value.sectionUuid)
    }

    @Test
    fun sync_selectedSectionStillPresent_staysSelected() {
        val vm = newViewModel(FakeSettings(savedConfig))
        settle()
        vm.setSection("s-2")

        github.write("vault.json", vaultJson(sections = listOf("s-1" to "Generale", "s-2" to "Rete")))
        vm.sync()
        settle()

        assertEquals("s-2", vm.state.value.sectionUuid)
    }

    // --- saveSettings ---

    @Test
    fun saveSettings_invalidRepo_isRejectedWithErrorAndNothingSaved() {
        val settings = FakeSettings()
        val vm = newViewModel(settings)
        settle()
        var saved = false

        vm.saveSettings("non è un repository", "", FakeGitHub.TOKEN) { saved = true }
        settle()

        assertEquals(text(R.string.settings_repo_invalid), vm.settingsState.value.error)
        assertFalse(saved)
        assertNull(settings.config)
        assertFalse(vm.state.value.configured)
    }

    @Test
    fun saveSettings_emptyTokenWithNoSavedToken_isRejected() {
        val settings = FakeSettings()
        val vm = newViewModel(settings)
        settle()
        var saved = false

        vm.saveSettings("bonn/vault", "", "   ") { saved = true }
        settle()

        assertEquals(text(R.string.settings_token_required), vm.settingsState.value.error)
        assertFalse(saved)
        assertNull(settings.config)
    }

    @Test
    fun saveSettings_tokenRejectedByGitHub_isNotSaved() {
        val settings = FakeSettings()
        val vm = newViewModel(settings)
        settle()
        var saved = false

        vm.saveSettings("bonn/vault", "", "token-sbagliato") { saved = true }
        settle()

        assertEquals("failure:GitHubException", vm.settingsState.value.error)
        assertFalse(saved)
        assertNull(settings.config)
        assertFalse(vm.settingsState.value.checking)
    }

    @Test
    fun saveSettings_validRepoAndToken_isSavedAndStartsSync() {
        val settings = FakeSettings()
        val vm = newViewModel(settings)
        settle()
        var saved = false

        vm.saveSettings("https://github.com/bonn/vault", "", FakeGitHub.TOKEN) { saved = true }
        settle()

        assertNull(vm.settingsState.value.error)
        assertTrue(saved)
        assertEquals(savedConfig, settings.config)
        assertTrue(vm.settingsState.value.hasToken)
        assertTrue(vm.state.value.configured)
        assertEquals(listOf("Disco"), vm.state.value.library.entries.map { it.name })
    }

    @Test
    fun saveSettings_emptyTokenWithSavedToken_keepsTheSavedOne() {
        val settings = FakeSettings(savedConfig)
        val vm = newViewModel(settings)
        settle()
        var saved = false

        vm.saveSettings("bonn/vault", "altro.json", "") { saved = true }
        settle()

        assertNull(vm.settingsState.value.error)
        assertTrue(saved)
        assertEquals(savedConfig.copy(path = "altro.json"), settings.config)
    }

    // --- addEntry ---

    @Test
    fun addEntry_notConfigured_appendsAtTheEndAndMarksItPending() {
        val settings = FakeSettings(savedConfig)
        // Cache locale con la libreria del PC, poi il telefono resta offline
        val vm = newViewModel(settings)
        settle()
        settings.config = null
        var saved = false

        vm.addEntry(draft(name = "Dal telefono"), onSaved = { saved = true }, onFailed = { error("non doveva fallire") })
        settle()

        val state = vm.state.value
        assertTrue(saved)
        assertEquals(listOf("Disco", "Dal telefono"), state.library.entries.map { it.name })
        assertEquals(setOf(state.library.entries.last().uuid), state.pending)
        assertEquals(text(R.string.entry_saved_offline), state.message)
        assertEquals(0, github.putCount)
    }

    @Test
    fun addEntry_blankContent_callsOnFailedAndLeavesNothingPending() {
        val vm = newViewModel(FakeSettings())
        settle()
        var failed = false
        var saved = false

        vm.addEntry(draft(content = "   "), onSaved = { saved = true }, onFailed = { failed = true })
        settle()

        assertTrue(failed)
        assertFalse(saved)
        assertEquals(emptySet<String>(), vm.state.value.pending)
        assertEquals("failure:IllegalArgumentException", vm.state.value.message)
    }

    @Test
    fun addEntry_configured_isPushedAndNoLongerPending() {
        val vm = newViewModel(FakeSettings(savedConfig))
        settle()

        vm.addEntry(draft(name = "Subito online"), onSaved = {}, onFailed = { error("non doveva fallire") })
        settle()

        assertEquals(listOf("Disco", "Subito online"), remoteNames())
        assertEquals(emptySet<String>(), vm.state.value.pending)
        assertEquals(texts.syncPushed(1), vm.state.value.message)
    }
}
