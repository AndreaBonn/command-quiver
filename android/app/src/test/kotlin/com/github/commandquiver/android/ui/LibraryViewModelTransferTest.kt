package com.github.commandquiver.android.ui

import androidx.lifecycle.viewModelScope
import com.github.commandquiver.android.R
import com.github.commandquiver.android.core.ImportErrorKind
import com.github.commandquiver.android.core.LibraryIo
import com.github.commandquiver.android.core.readUtf8Bounded
import com.github.commandquiver.android.settings.SyncConfig
import com.github.commandquiver.android.sync.FakeGitHub
import com.github.commandquiver.android.sync.FileStore
import com.github.commandquiver.android.sync.GitHubClient
import com.github.commandquiver.android.sync.VaultRepository
import java.io.ByteArrayInputStream
import java.io.File
import java.io.IOException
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
private class TransferQueueDispatcher : CoroutineDispatcher() {
    private val queue = ArrayDeque<Runnable>()

    override fun dispatch(context: CoroutineContext, block: Runnable) {
        queue.addLast(block)
    }

    fun runNext(): Boolean = queue.removeFirstOrNull()?.also { it.run() } != null
}

private class TransferSettings(var config: SyncConfig? = null) : SettingsStore {
    override fun load(): SyncConfig? = config
    override fun save(config: SyncConfig) {
        this.config = config
    }
}

private class TransferTexts : UiTexts {
    override fun string(id: Int): String = "string:$id"
    override fun plural(id: Int, count: Int): String = "plural:$id:$count"
    override fun syncPushed(count: Int): String = "pushed:$count"
    override fun newFromPc(count: Int): String = "new:$count"
    override fun failure(error: Throwable): String = "failure:${error::class.simpleName}"
}

/** Importa ed esporta: stream finti, repository vero su cartella temporanea, mai sul thread principale. */
@OptIn(ExperimentalCoroutinesApi::class)
class LibraryViewModelTransferTest {

    private val scheduler = TestCoroutineScheduler()
    private val io = TransferQueueDispatcher()
    private val github = FakeGitHub()
    private val dir: File = Files.createTempDirectory("cq-vm-transfer").toFile()
    private val created = mutableListOf<LibraryViewModel>()
    private val savedConfig = SyncConfig(owner = FakeGitHub.OWNER, repo = FakeGitHub.REPO, path = "vault.json", token = FakeGitHub.TOKEN)

    private val exportFile = """
        {"format": "command-quiver-export", "version": 1, "entries": [
          {"name": "Disco", "content": "df -h", "type": "shell", "tags": "sys", "section_name": "Generale"},
          {"name": "Riassunto", "content": "Riassumi il testo", "type": "prompt", "tags": "", "section_name": "Scrittura"}
        ]}
    """.trimIndent()

    private val pcVault = """
        {"format_version": 1, "last_modified": "",
         "sections": [{"uuid": "s-1", "name": "Generale", "icon": "folder", "position": 1, "is_default": 1,
                       "updated_at": "2026-12-01 09:00:00"}],
         "entries": [{"uuid": "a", "name": "Alfa", "content": "echo a", "type": "shell", "tags": "",
            "created_at": "2026-12-01 09:00:00", "updated_at": "2026-12-01 09:00:00", "section_uuid": "s-1"}],
         "tombstones": []}
    """.trimIndent()

    @Before
    fun setUp() {
        Dispatchers.setMain(StandardTestDispatcher(scheduler))
    }

    @After
    fun tearDown() {
        created.forEach { it.viewModelScope.cancel() }
        Dispatchers.resetMain()
        github.close()
        dir.deleteRecursively()
    }

    private fun newViewModel(config: SyncConfig? = null): LibraryViewModel {
        val settings = TransferSettings(config)
        val repository = VaultRepository(
            store = FileStore(dir),
            connect = { settings.load()?.let { GitHubClient(baseUrl = github.baseUrl, token = it.token) } },
            target = { settings.load()?.target },
        )
        return LibraryViewModel(repository = repository, settings = settings, texts = TransferTexts(), io = io).also { created += it }
    }

    private fun settle() {
        while (true) {
            scheduler.runCurrent()
            if (!io.runNext()) break
        }
    }

    private fun loaded(config: SyncConfig? = null): LibraryViewModel = newViewModel(config).also { settle() }

    private fun names(vm: LibraryViewModel) = vm.state.value.library.entries.map { it.name }.sorted()

    @Test
    fun importFrom_validFile_addsTheEntriesAndReportsTheCount() {
        val vm = loaded()
        vm.importFrom { exportFile }
        settle()
        assertEquals(listOf("Disco", "Riassunto"), names(vm))
        assertEquals("plural:${R.plurals.import_done}:2", vm.state.value.message)
    }

    @Test
    fun importFrom_invalidJson_showsTheMessageAndWritesNothing() {
        val vm = loaded()
        vm.importFrom { "questo non è json" }
        settle()
        assertEquals("string:${R.string.import_error_invalid_json}", vm.state.value.message)
        assertTrue(names(vm).isEmpty())
    }

    @Test
    fun importFrom_everyErrorKind_hasItsOwnMessage() {
        val files = mapOf(
            ImportErrorKind.INVALID_JSON to "{",
            ImportErrorKind.UNKNOWN_FORMAT to """{"format": "altro", "entries": []}""",
            ImportErrorKind.NOT_A_LIST to """{"format": "command-quiver-export", "entries": 5}""",
            ImportErrorKind.NO_VALID_ENTRIES to """[{"name": "", "content": "x"}]""",
        )
        val expected = mapOf(
            ImportErrorKind.INVALID_JSON to R.string.import_error_invalid_json,
            ImportErrorKind.UNKNOWN_FORMAT to R.string.import_error_unknown_format,
            ImportErrorKind.NOT_A_LIST to R.string.import_error_not_a_list,
            ImportErrorKind.NO_VALID_ENTRIES to R.string.import_error_no_entries,
        )
        assertEquals(ImportErrorKind.entries.toSet(), files.keys)
        files.forEach { (kind, text) ->
            val vm = loaded()
            vm.importFrom { text }
            settle()
            assertEquals("$kind", "string:${expected.getValue(kind)}", vm.state.value.message)
            assertTrue("$kind", names(vm).isEmpty())
        }
    }

    @Test
    fun importFrom_readFailure_reportsAnIoErrorAndWritesNothing() {
        val vm = loaded()
        vm.importFrom { throw IOException("stream chiuso") }
        settle()
        assertEquals("string:${R.string.import_error_read}", vm.state.value.message)
        assertTrue(names(vm).isEmpty())
    }

    @Test
    fun importFrom_readsOffTheMainThread() {
        val vm = loaded()
        vm.importFrom { exportFile }
        // Finché la coda IO non gira la lettura non è avvenuta e la lista non è cambiata
        scheduler.runCurrent()
        assertTrue(names(vm).isEmpty())
        settle()
        assertEquals(2, names(vm).size)
    }

    @Test
    fun importFrom_whenSyncIsConfigured_pushesTheNewEntriesToThePc() {
        github.write("vault.json", pcVault)
        val vm = loaded(savedConfig)
        val before = github.putCount
        vm.importFrom { exportFile }
        settle()
        assertEquals(before + 1, github.putCount)
        assertTrue(github.files.getValue("vault.json").contains("Riassunto"))
    }

    @Test
    fun exportTo_writesTheLibraryInTheDesktopFormatAndReportsTheCount() {
        github.write("vault.json", pcVault)
        val vm = loaded(savedConfig)
        var written: String? = null
        vm.exportTo { written = it }
        settle()
        val entries = LibraryIo.parseImport(checkNotNull(written))
        assertEquals(listOf("Alfa"), entries.map { it.name })
        assertEquals("plural:${R.plurals.export_done}:1", vm.state.value.message)
    }

    @Test
    fun exportTo_writeFailure_reportsTheErrorAndNoSuccess() {
        github.write("vault.json", pcVault)
        val vm = loaded(savedConfig)
        vm.exportTo { throw IOException("disco pieno") }
        settle()
        assertEquals("string:${R.string.export_error}", vm.state.value.message)
        assertFalse(vm.state.value.message.orEmpty().startsWith("plural"))
    }

    @Test
    fun exportTo_doesNotChangeTheLibrary() {
        github.write("vault.json", pcVault)
        val vm = loaded(savedConfig)
        vm.exportTo { }
        settle()
        assertEquals(listOf("Alfa"), names(vm))
        assertNull(vm.state.value.loadError)
    }

    @Test
    fun importFrom_fileOverTheByteLimit_reportsTheReadErrorAndWritesNothing() {
        val vm = loaded()
        vm.importFrom { ByteArrayInputStream(exportFile.toByteArray()).readUtf8Bounded(maxBytes = 50) }
        settle()
        assertEquals("string:${R.string.import_error_read}", vm.state.value.message)
        assertTrue(names(vm).isEmpty())
        // Appaiato: lo stesso file entro il tetto si importa, quindi il rifiuto sopra viene davvero dal limite
        vm.importFrom { ByteArrayInputStream(exportFile.toByteArray()).readUtf8Bounded(maxBytes = 10_000) }
        settle()
        assertEquals(2, names(vm).size)
    }

    @Test
    fun exportTo_entryInTheUndoWindow_isNotInTheFile() {
        val vm = loaded()
        vm.importFrom { exportFile }
        settle()
        val disco = vm.state.value.library.entries.first { it.name == "Disco" }
        vm.requestDelete(disco.uuid)
        var written: String? = null
        vm.exportTo { written = it }
        settle()
        assertEquals(listOf("Riassunto"), LibraryIo.parseImport(checkNotNull(written)).map { it.name })
        assertEquals("plural:${R.plurals.export_done}:1", vm.state.value.message)
        // Appaiato: con Annulla la voce torna e l'export successivo la contiene
        vm.undoDelete()
        settle()
        vm.exportTo { written = it }
        settle()
        assertEquals(listOf("Disco", "Riassunto"), LibraryIo.parseImport(checkNotNull(written)).map { it.name }.sorted())
    }
}
