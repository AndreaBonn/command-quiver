package com.github.commandquiver.android.ui

import androidx.lifecycle.viewModelScope
import com.github.commandquiver.android.R
import com.github.commandquiver.android.core.DemoLibrary
import com.github.commandquiver.android.core.EntryType
import com.github.commandquiver.android.settings.SyncConfig
import com.github.commandquiver.android.sync.EntryDraft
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

/** Coda manuale per il lavoro "IO", come in LibraryViewModelTest. */
private class UxQueueDispatcher : CoroutineDispatcher() {
    private val queue = ArrayDeque<Runnable>()

    override fun dispatch(context: CoroutineContext, block: Runnable) {
        queue.addLast(block)
    }

    fun runNext(): Boolean = queue.removeFirstOrNull()?.also { it.run() } != null
}

private class UxSettings(var config: SyncConfig? = null) : SettingsStore {
    override fun load(): SyncConfig? = config
    override fun save(config: SyncConfig) {
        this.config = config
    }
}

private class UxTexts : UiTexts {
    override fun string(id: Int): String = "string:$id"
    override fun syncPushed(count: Int): String = "pushed:$count"
    override fun newFromPc(count: Int): String = "new:$count"
    override fun failure(error: Throwable): String = "failure:${error::class.simpleName}"
}

/** Comportamenti introdotti dalle proposte UX: avvisi, voce in cima, errori per campo, esempi, copia. */
@OptIn(ExperimentalCoroutinesApi::class)
class LibraryViewModelUxTest {

    private val scheduler = TestCoroutineScheduler()
    private val io = UxQueueDispatcher()
    private val github = FakeGitHub()
    private val dir: File = Files.createTempDirectory("cq-vm-ux").toFile()
    private val texts = UxTexts()
    private val created = mutableListOf<LibraryViewModel>()
    private val savedConfig = SyncConfig(owner = FakeGitHub.OWNER, repo = FakeGitHub.REPO, path = "vault.json", token = FakeGitHub.TOKEN)

    private fun vault(vararg entries: Pair<String, String>): String {
        val entriesJson = entries.joinToString(",") { (uuid, name) ->
            """{"uuid": "$uuid", "name": "$name", "content": "echo $name", "type": "shell", "tags": "",
                "created_at": "2026-12-01 09:00:00", "updated_at": "2026-12-01 09:00:00", "section_uuid": "s-1"}"""
        }
        return """
            {"format_version": 1, "last_modified": "",
             "sections": [{"uuid": "s-1", "name": "Generale", "icon": "folder", "position": 1, "is_default": 1,
                           "updated_at": "2026-12-01 09:00:00"}],
             "entries": [$entriesJson], "tombstones": []}
        """.trimIndent()
    }

    @Before
    fun setUp() {
        Dispatchers.setMain(StandardTestDispatcher(scheduler))
        github.write("vault.json", vault("pc-1" to "Disco"))
    }

    @After
    fun tearDown() {
        created.forEach { it.viewModelScope.cancel() }
        Dispatchers.resetMain()
        github.close()
        dir.deleteRecursively()
    }

    private fun newViewModel(settings: UxSettings) = LibraryViewModel(
        repository = VaultRepository(
            store = FileStore(dir),
            connect = { settings.load()?.let { GitHubClient(baseUrl = github.baseUrl, token = it.token) } },
            target = { settings.load()?.target },
        ),
        settings = settings,
        newClient = { token -> GitHubClient(baseUrl = github.baseUrl, token = token) },
        texts = texts,
        io = io,
    ).also { created += it }

    private fun settle() {
        while (true) {
            scheduler.runCurrent()
            if (!io.runNext()) break
        }
    }

    private fun draft(content: String = "echo nuova") =
        EntryDraft(name = "", content = content, type = EntryType.SHELL, tags = "", sectionUuid = "s-1")

    // --- L3: avviso solo quando cambia qualcosa ---

    @Test
    fun firstSync_reportsHowManyEntriesArrivedFromThePc() {
        val vm = newViewModel(UxSettings(savedConfig))
        settle()
        assertEquals("new:1", vm.state.value.message)
    }

    @Test
    fun automaticSyncWithNothingNew_staysSilent() {
        newViewModel(UxSettings(savedConfig))
        settle()
        val reopened = newViewModel(UxSettings(savedConfig))
        settle()
        assertNull(reopened.state.value.message)
    }

    @Test
    fun manualSyncWithNothingNew_saysTheLibraryIsUpToDate() {
        val vm = newViewModel(UxSettings(savedConfig))
        settle()
        vm.consumeMessage()

        vm.sync()
        settle()

        assertEquals("string:${R.string.sync_up_to_date}", vm.state.value.message)
    }

    @Test
    fun manualSyncAfterThePcAddedEntries_countsOnlyTheNewOnes() {
        val vm = newViewModel(UxSettings(savedConfig))
        settle()
        github.write("vault.json", vault("pc-1" to "Disco", "pc-2" to "Rete", "pc-3" to "Git"))

        vm.sync()
        settle()

        assertEquals("new:2", vm.state.value.message)
    }

    @Test
    fun entrySavedDuringASync_isReportedAsSentNotAsArrivedFromThePc() {
        val vm = newViewModel(UxSettings(savedConfig))
        settle()
        vm.consumeMessage()

        vm.sync()
        scheduler.runCurrent()
        vm.addEntry(draft(), onSaved = {}, onFailed = {})
        settle()

        assertEquals("pushed:1", vm.state.value.message)
    }

    @Test
    fun entrySentByTheFirstPassOfARepeatedSync_isStillReportedAsSent() {
        val vm = newViewModel(UxSettings(savedConfig))
        settle()
        vm.consumeMessage()

        // La voce è scritta prima che il primo giro legga la coda; il suo sync chiede poi un secondo giro
        vm.addEntry(draft(), onSaved = {}, onFailed = {})
        vm.sync()
        settle()

        assertEquals("pushed:1", vm.state.value.message)
    }

    // --- C8/V13: ora dell'ultimo sync ---

    @Test
    fun successfulSync_exposesItsTime() {
        val vm = newViewModel(UxSettings(savedConfig))
        assertNull(vm.state.value.lastSyncAt)
        val before = java.time.Instant.now().minusSeconds(1)
        settle()
        val synced = com.github.commandquiver.android.core.Timestamps.parse(vm.state.value.lastSyncAt)
        assertTrue(!synced.isBefore(before) && !synced.isAfter(java.time.Instant.now().plusSeconds(1)))
    }

    // --- V15: voce appena creata in cima ---

    @Test
    fun addEntry_pinsTheNewEntry() {
        val vm = newViewModel(UxSettings())
        settle()

        vm.addEntry(draft(), onSaved = {}, onFailed = {})
        settle()

        val state = vm.state.value
        assertEquals(state.library.entries.single().uuid, state.pinnedUuid)
    }

    // --- C3/C4: errore legato al campo e cancellato alla correzione ---

    @Test
    fun invalidRepo_isAttachedToTheRepoField() {
        val vm = newViewModel(UxSettings())
        settle()
        vm.saveSettings("non è un repository", "", FakeGitHub.TOKEN) {}
        settle()
        assertEquals(SettingsField.REPO, vm.settingsState.value.errorField)
    }

    @Test
    fun tokenRejectedByGitHub_isAttachedToTheTokenField() {
        val vm = newViewModel(UxSettings())
        settle()
        vm.saveSettings("bonn/vault", "", "token-sbagliato") {}
        settle()
        assertEquals(SettingsField.TOKEN, vm.settingsState.value.errorField)
        assertEquals("failure:GitHubException", vm.settingsState.value.error)
    }

    @Test
    fun missingToken_isAttachedToTheTokenField() {
        val vm = newViewModel(UxSettings())
        settle()
        vm.saveSettings("bonn/vault", "", " ") {}
        settle()
        assertEquals(SettingsField.TOKEN, vm.settingsState.value.errorField)
    }

    @Test
    fun clearSettingsError_removesMessageAndField() {
        val vm = newViewModel(UxSettings())
        settle()
        vm.saveSettings("non è un repository", "", FakeGitHub.TOKEN) {}
        settle()

        vm.clearSettingsError()

        assertNull(vm.settingsState.value.error)
        assertNull(vm.settingsState.value.errorField)
    }

    // --- P2: voci di esempio solo in memoria ---

    @Test
    fun showDemo_showsSamplesWithoutQueueingThem() {
        val vm = newViewModel(UxSettings())
        settle()

        vm.showDemo()
        settle()

        val state = vm.state.value
        assertTrue(state.showingDemo)
        assertEquals(DemoLibrary.library, state.library)
        assertEquals(emptySet<String>(), state.pending)
        assertTrue(FileStore(dir).readPending().isEmpty())
    }

    @Test
    fun showDemo_endsWhenTheUserCreatesARealEntry() {
        val vm = newViewModel(UxSettings())
        settle()
        vm.showDemo()
        settle()

        vm.addEntry(draft(), onSaved = {}, onFailed = {})
        settle()

        val state = vm.state.value
        assertFalse(state.showingDemo)
        assertEquals(listOf("echo nuova"), state.library.entries.map { it.content })
    }

    @Test
    fun showDemo_endsWhenTheSyncIsConfigured() {
        val settings = UxSettings()
        val vm = newViewModel(settings)
        settle()
        vm.showDemo()
        settle()

        vm.saveSettings("bonn/vault", "", FakeGitHub.TOKEN) {}
        settle()

        assertFalse(vm.state.value.showingDemo)
        assertEquals(listOf("Disco"), vm.state.value.library.entries.map { it.name })
    }

    // --- V2: stato «Copiato» sulla voce ---

    @Test
    fun markCopied_showsTheEntryAsCopiedThenClearsIt() {
        val vm = newViewModel(UxSettings())
        settle()

        vm.markCopied("pc-1")
        scheduler.runCurrent()
        assertEquals("pc-1", vm.state.value.copiedUuid)

        scheduler.advanceTimeBy(COPIED_VISIBLE_MS + 1)
        scheduler.runCurrent()
        assertNull(vm.state.value.copiedUuid)
    }
}
