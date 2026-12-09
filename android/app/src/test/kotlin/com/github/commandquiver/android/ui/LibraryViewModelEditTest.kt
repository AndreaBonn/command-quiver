package com.github.commandquiver.android.ui

import androidx.lifecycle.viewModelScope
import com.github.commandquiver.android.core.EntryDraft
import com.github.commandquiver.android.core.EntryType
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

/** Coda manuale per il lavoro "IO", come in LibraryViewModelTest. */
private class EditQueueDispatcher : CoroutineDispatcher() {
    private val queue = ArrayDeque<Runnable>()

    override fun dispatch(context: CoroutineContext, block: Runnable) {
        queue.addLast(block)
    }

    fun runNext(): Boolean = queue.removeFirstOrNull()?.also { it.run() } != null
}

private class EditSettings(var config: SyncConfig? = null) : SettingsStore {
    override fun load(): SyncConfig? = config
    override fun save(config: SyncConfig) {
        this.config = config
    }
}

private class EditTexts : UiTexts {
    override fun string(id: Int): String = "string:$id"
    override fun syncPushed(count: Int): String = "pushed:$count"
    override fun newFromPc(count: Int): String = "new:$count"
    override fun failure(error: Throwable): String = "failure:${error::class.simpleName}"
}

/** Modifica ed eliminazione con Annulla: tempo virtuale per la finestra di 5 s, repository vero su cartella temporanea. */
@OptIn(ExperimentalCoroutinesApi::class)
class LibraryViewModelEditTest {

    private val scheduler = TestCoroutineScheduler()
    private val io = EditQueueDispatcher()
    private val github = FakeGitHub()
    private val dir: File = Files.createTempDirectory("cq-vm-edit").toFile()
    private val created = mutableListOf<LibraryViewModel>()
    private var baseline = 0
    private val puts get() = github.putCount - baseline
    private val savedConfig = SyncConfig(owner = FakeGitHub.OWNER, repo = FakeGitHub.REPO, path = "vault.json", token = FakeGitHub.TOKEN)

    private fun entryJson(uuid: String, name: String) =
        """{"uuid": "$uuid", "name": "$name", "content": "echo $name", "type": "shell", "tags": "",
            "created_at": "2026-12-01 09:00:00", "updated_at": "2026-12-01 09:00:00", "section_uuid": "s-1"}"""

    private val pcVault = """
        {"format_version": 1, "last_modified": "",
         "sections": [{"uuid": "s-1", "name": "Generale", "icon": "folder", "position": 1, "is_default": 1,
                       "updated_at": "2026-12-01 09:00:00"}],
         "entries": [${entryJson("a", "Alfa")}, ${entryJson("b", "Beta")}],
         "tombstones": []}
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

    private fun newViewModel(config: SyncConfig? = savedConfig): LibraryViewModel {
        val settings = EditSettings(config)
        val repository = VaultRepository(
            store = FileStore(dir),
            connect = { settings.load()?.let { GitHubClient(baseUrl = github.baseUrl, token = it.token) } },
            target = { settings.load()?.target },
        )
        return LibraryViewModel(repository = repository, settings = settings, texts = EditTexts(), io = io).also { created += it }
    }

    private fun settle() {
        while (true) {
            scheduler.runCurrent()
            if (!io.runNext()) break
        }
    }

    private fun advance(ms: Long) {
        scheduler.advanceTimeBy(ms)
        settle()
    }

    /** Un view model già sincronizzato con le voci "Alfa" e "Beta" del PC. */
    private fun loadedViewModel(config: SyncConfig? = savedConfig): LibraryViewModel =
        newViewModel(config).also {
            settle()
            baseline = github.putCount
        }

    private fun shown(vm: LibraryViewModel) = vm.state.value.library.entries.map { it.uuid }

    private fun remoteState() = JSONObject(github.files.getValue("vault.json"))

    private fun remoteUuids(): List<String> = remoteState().getJSONArray("entries").let { a -> (0 until a.length()).map { a.getJSONObject(it).getString("uuid") } }

    private fun remoteTombstones(): List<String> = remoteState().getJSONArray("tombstones").let { a -> (0 until a.length()).map { a.getJSONObject(it).getString("uuid") } }

    private fun draft(content: String) =
        EntryDraft(name = "Alfa 2", content = content, type = EntryType.SHELL, tags = "x", sectionUuid = "s-1")

    // --- stato del salvataggio (D6: vive nel ViewModel, così sopravvive alla rotazione) ---

    @Test
    fun secondSaveWhileTheFirstIsWriting_isIgnored() {
        val vm = loadedViewModel(config = null)

        vm.addEntry(draft = draft("echo uno"))
        vm.addEntry(draft = draft("echo uno"))
        settle()

        assertEquals(1, vm.state.value.library.entries.size)
    }

    @Test
    fun editorClosed_afterASave_letsTheNextEditorSaveAgain() {
        val vm = loadedViewModel(config = null)
        vm.addEntry(draft = draft("echo uno"))
        settle()
        assertEquals(EditorSave.SAVED, vm.state.value.editorSave)

        vm.editorClosed()
        vm.addEntry(draft = draft("echo due"))
        settle()

        assertEquals(EditorSave.SAVED, vm.state.value.editorSave)
        assertEquals(2, vm.state.value.library.entries.size)
    }

    // --- modifica ---

    @Test
    fun saveEdit_updatesTheShownEntryAndPushesItToThePc() {
        val vm = loadedViewModel()

        vm.saveEdit(uuid = "a", draft = draft("echo nuovo"))
        settle()

        assertEquals(EditorSave.SAVED, vm.state.value.editorSave)
        assertEquals("echo nuovo", vm.state.value.library.entries.first { it.uuid == "a" }.content)
        val remote = remoteState().getJSONArray("entries")
        val contents = (0 until remote.length()).associate { remote.getJSONObject(it).getString("uuid") to remote.getJSONObject(it).getString("content") }
        assertEquals("echo nuovo", contents["a"])
        assertEquals(1, puts)
    }

    @Test
    fun saveEdit_unknownUuid_reportsFailureAndReEnablesSave() {
        val vm = loadedViewModel()

        vm.saveEdit(uuid = "nope", draft = draft("echo x"))
        assertEquals(EditorSave.SAVING, vm.state.value.editorSave)
        settle()

        assertEquals(EditorSave.IDLE, vm.state.value.editorSave)
        assertEquals("failure:IllegalArgumentException", vm.state.value.message)
        assertEquals(0, puts)
    }

    @Test
    fun saveEdit_notConfigured_savesOnPhoneAndSaysItWillSyncLater() {
        val vm = loadedViewModel(config = null)
        // Senza collegamento non c'è niente da modificare: la voce nasce sul telefono
        vm.addEntry(draft = draft("echo mio"))
        settle()
        vm.editorClosed()
        val mine = vm.state.value.library.entries.single()

        vm.saveEdit(uuid = mine.uuid, draft = draft("echo corretto"))
        settle()

        assertEquals("echo corretto", vm.state.value.library.entries.single().content)
        assertEquals("string:${com.github.commandquiver.android.R.string.entry_saved_offline}", vm.state.value.message)
        assertEquals(0, puts)
    }

    // Walk M5: open_edit -> type -> remote_delete chiudeva l'editor e buttava il testo senza una parola
    @Test
    fun editedEntryGone_tellsTheUserItWasDeletedOnAnotherDevice() {
        val vm = loadedViewModel()

        vm.editedEntryGone()

        assertEquals("string:${com.github.commandquiver.android.R.string.entry_gone_elsewhere}", vm.state.value.message)
    }

    // --- eliminazione con Annulla ---

    @Test
    fun requestDelete_hidesTheEntryAtOnceWithoutTouchingTheRepository() {
        val vm = loadedViewModel()

        vm.requestDelete("a")
        settle()

        assertEquals("a", vm.state.value.pendingDeleteUuid)
        assertEquals(listOf("b"), shown(vm))
        assertEquals(0, puts)
        assertEquals(listOf("a", "b"), remoteUuids())
    }

    @Test
    fun undoDelete_restoresTheEntryAndNeverCallsDeleteEvenAfterTheWindow() {
        val vm = loadedViewModel()
        vm.requestDelete("a")
        advance(2_000)

        vm.undoDelete()
        advance(10_000)

        assertNull(vm.state.value.pendingDeleteUuid)
        assertEquals(setOf("a", "b"), shown(vm).toSet())
        assertEquals(0, puts)
        assertEquals(emptyList<String>(), remoteTombstones())
    }

    @Test
    fun requestDelete_commitsOnlyWhenTheWindowEnds_andSyncsTheTombstone() {
        val vm = loadedViewModel()
        vm.requestDelete("a")

        advance(UNDO_WINDOW_MS - 1)
        assertEquals(0, puts)
        assertEquals("a", vm.state.value.pendingDeleteUuid)

        advance(1)

        assertNull(vm.state.value.pendingDeleteUuid)
        assertEquals(listOf("b"), shown(vm))
        assertEquals(listOf("b"), remoteUuids())
        assertEquals(listOf("a"), remoteTombstones())
        assertEquals(1, puts)
    }

    @Test
    fun requestDelete_whileAnotherIsPending_confirmsThePreviousOneAtOnce() {
        val vm = loadedViewModel()
        vm.requestDelete("a")
        advance(1_000)

        vm.requestDelete("b")
        settle()

        assertEquals("b", vm.state.value.pendingDeleteUuid)
        assertEquals(listOf("a"), remoteTombstones())
        assertEquals(emptyList<String>(), shown(vm))

        // La finestra di "b" riparte da zero: a 4999 ms dalla seconda richiesta "b" non è ancora cancellata
        advance(UNDO_WINDOW_MS - 1)
        assertEquals(listOf("a"), remoteTombstones())
        advance(1)
        assertEquals(setOf("a", "b"), remoteTombstones().toSet())
    }

    @Test
    fun flushPendingDelete_commitsWithoutWaitingForTheWindow() {
        val vm = loadedViewModel()
        vm.requestDelete("a")

        vm.flushPendingDelete()
        settle()

        assertNull(vm.state.value.pendingDeleteUuid)
        assertEquals(listOf("a"), remoteTombstones())
        // Il timer cancellato non cancella una seconda volta
        advance(10_000)
        assertEquals(1, puts)
    }

    @Test
    fun flushPendingDelete_writesTheWorkingCopyBeforeReturning_soAKillRightAfterCannotLoseIt() {
        val vm = loadedViewModel()
        vm.requestDelete("a")

        // Nessun settle(): la coda IO non gira, come se il processo morisse subito dopo onStop
        vm.flushPendingDelete()

        val working = JSONObject(FileStore(dir).readWorking("2026-12-09 00:00:00"))
        val entries = working.getJSONArray("entries")
        assertEquals(listOf("b"), (0 until entries.length()).map { entries.getJSONObject(it).getString("uuid") })
        val tombstones = working.getJSONArray("tombstones")
        assertEquals(listOf("a"), (0 until tombstones.length()).map { tombstones.getJSONObject(it).getString("uuid") })
    }

    @Test
    fun flushPendingDelete_withNothingPending_doesNothing() {
        val vm = loadedViewModel()

        vm.flushPendingDelete()
        settle()

        assertEquals(0, puts)
        assertEquals(setOf("a", "b"), shown(vm).toSet())
    }

    @Test
    fun pendingEntry_staysHiddenWhenASyncReloadsTheLibrary() {
        val vm = loadedViewModel()
        vm.requestDelete("a")

        vm.sync()
        settle()

        assertEquals(listOf("b"), shown(vm))
        assertEquals("a", vm.state.value.pendingDeleteUuid)
    }

    @Test
    fun requestDelete_notConfigured_removesTheEntryLocallyAndDoesNotSync() {
        val vm = loadedViewModel(config = null)
        vm.addEntry(draft = draft("echo mio"))
        settle()
        vm.editorClosed()
        val mine = vm.state.value.library.entries.single().uuid

        vm.requestDelete(mine)
        advance(UNDO_WINDOW_MS)

        assertEquals(emptyList<String>(), shown(vm))
        assertNull(vm.state.value.pendingDeleteUuid)
        assertEquals(0, puts)
    }
}
