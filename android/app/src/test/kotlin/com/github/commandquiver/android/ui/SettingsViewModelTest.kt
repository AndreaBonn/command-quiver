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
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** Coda manuale per il lavoro "IO": il test decide quando e in che ordine i blocchi bloccanti girano. */
private class SvQueueDispatcher : CoroutineDispatcher() {
    private val queue = ArrayDeque<Runnable>()

    override fun dispatch(context: CoroutineContext, block: Runnable) {
        queue.addLast(block)
    }

    fun runNext(): Boolean = queue.removeFirstOrNull()?.also { it.run() } != null

    /** Il blocco accodato per ultimo, prima di quelli arrivati prima: una risposta di rete che tarda. */
    fun runLast(): Boolean = queue.removeLastOrNull()?.also { it.run() } != null
}

private class SvSettings(var config: SyncConfig? = null) : SettingsStore {
    override fun load(): SyncConfig? = config
    override fun save(config: SyncConfig) {
        this.config = config
    }
}

private class SvTexts : UiTexts {
    override fun string(id: Int): String = "string:$id"
    override fun syncPushed(count: Int): String = "pushed:$count"
    override fun newFromPc(count: Int): String = "new:$count"
    override fun failure(error: Throwable): String = "failure:${error::class.simpleName}"
}

/** Form delle impostazioni; il LibraryViewModel c'è solo per verificare che [SettingsViewModel] lo colleghi. */
@OptIn(ExperimentalCoroutinesApi::class)
class SettingsViewModelTest {

    private val scheduler = TestCoroutineScheduler()
    private val io = SvQueueDispatcher()
    private val github = FakeGitHub()
    private val dir: File = Files.createTempDirectory("cq-vm-settings").toFile()
    private val texts = SvTexts()
    private val libraries = mutableListOf<LibraryViewModel>()
    private val forms = mutableListOf<SettingsViewModel>()

    private val savedConfig = SyncConfig(owner = FakeGitHub.OWNER, repo = FakeGitHub.REPO, path = "vault.json", token = FakeGitHub.TOKEN)

    private val pcVault = """
        {"format_version": 1, "last_modified": "",
         "sections": [{"uuid": "s-1", "name": "Generale", "icon": "folder", "position": 1, "is_default": 1,
                       "updated_at": "2026-12-01 09:00:00"}],
         "entries": [{"uuid": "pc-1", "name": "Disco", "content": "df -h", "type": "shell", "tags": "",
                      "created_at": "2026-12-01 09:00:00", "updated_at": "2026-12-01 09:00:00",
                      "section_uuid": "s-1"}],
         "tombstones": []}
    """.trimIndent()

    @Before
    fun setUp() {
        Dispatchers.setMain(StandardTestDispatcher(scheduler))
        github.write("vault.json", pcVault)
    }

    @After
    fun tearDown() {
        libraries.forEach { it.viewModelScope.cancel() }
        forms.forEach { it.viewModelScope.cancel() }
        Dispatchers.resetMain()
        github.close()
        dir.deleteRecursively()
    }

    private fun text(id: Int) = texts.string(id)

    private fun newLibrary(settings: SvSettings) = LibraryViewModel(
        repository = VaultRepository(
            store = FileStore(dir),
            connect = { settings.load()?.let { GitHubClient(baseUrl = github.baseUrl, token = it.token) } },
            target = { settings.load()?.target },
        ),
        settings = settings,
        texts = texts,
        io = io,
    ).also { libraries += it }

    private fun newForm(settings: SvSettings) = SettingsViewModel(
        settings = settings,
        newClient = { token -> GitHubClient(baseUrl = github.baseUrl, token = token) },
        texts = texts,
        io = io,
    ).also { forms += it }

    /** Fa girare Main e la coda IO finché non resta niente da fare. */
    private fun settle() {
        while (true) {
            scheduler.runCurrent()
            if (!io.runNext()) break
        }
    }

    // --- saveSettings ---

    // Walk M7: open_settings -> tap_connect -> back -> open_settings spegneva "Verifica in corso" a verifica aperta
    @Test
    fun openSettings_duringACheck_keepsTheCheckShown() {
        val settings = SvSettings()
        val vm = newForm(settings)
        settle()
        vm.saveSettings("bonn/vault", "", FakeGitHub.TOKEN, onConfigured = {}) {}
        scheduler.runCurrent()

        vm.openSettings()
        scheduler.runCurrent()
        io.runLast()
        scheduler.runCurrent()

        assertTrue(vm.settingsState.value.checking)
        settle()
        assertFalse(vm.settingsState.value.checking)
    }

    // Walk M7: ... -> back -> open_editor -> type -> check_ok riportava alla lista dall'editor
    @Test
    fun saveSettings_succeedingAfterTheFormWasLeft_connectsButDoesNotNavigate() {
        val settings = SvSettings()
        val vm = newForm(settings)
        settle()
        var configured = false
        var saved = false
        vm.saveSettings("bonn/vault", "", FakeGitHub.TOKEN, onConfigured = { configured = true }) { saved = true }

        vm.setFormVisible(false)
        settle()

        assertTrue(configured)
        assertFalse(saved)
    }

    // Walk M7: ... -> back -> check_fail lasciava l'errore in un modulo che nessuno guardava
    @Test
    fun saveSettings_failingAfterTheFormWasLeft_reportsTheFailureOutside() {
        val settings = SvSettings()
        val vm = newForm(settings)
        settle()
        var away: String? = null
        vm.saveSettings("bonn/vault", "", "token-sbagliato", onConfigured = {}, onFailedAway = { away = it }) {}

        vm.setFormVisible(false)
        settle()

        assertEquals("failure:GitHubException", away)
    }

    @Test
    fun saveSettings_failingWithTheFormOnScreen_showsTheErrorOnlyInTheForm() {
        val settings = SvSettings()
        val vm = newForm(settings)
        settle()
        var away: String? = null

        vm.saveSettings("bonn/vault", "", "token-sbagliato", onConfigured = {}, onFailedAway = { away = it }) {}
        settle()

        assertNull(away)
        assertEquals("failure:GitHubException", vm.settingsState.value.error)
    }

    @Test
    fun saveSettings_invalidRepo_isRejectedWithErrorAndNothingSaved() {
        val settings = SvSettings()
        val library = newLibrary(settings)
        val vm = newForm(settings)
        settle()
        var saved = false

        vm.saveSettings("non è un repository", "", FakeGitHub.TOKEN, onConfigured = library::onConfigured) { saved = true }
        settle()

        assertEquals(text(R.string.settings_repo_invalid), vm.settingsState.value.error)
        assertFalse(saved)
        assertNull(settings.config)
        assertFalse(library.state.value.configured)
    }

    @Test
    fun saveSettings_emptyTokenWithNoSavedToken_isRejected() {
        val settings = SvSettings()
        val vm = newForm(settings)
        settle()
        var saved = false

        vm.saveSettings("bonn/vault", "", "   ", onConfigured = {}) { saved = true }
        settle()

        assertEquals(text(R.string.settings_token_required), vm.settingsState.value.error)
        assertFalse(saved)
        assertNull(settings.config)
    }

    @Test
    fun saveSettings_tokenRejectedByGitHub_isNotSaved() {
        val settings = SvSettings()
        val vm = newForm(settings)
        settle()
        var saved = false

        vm.saveSettings("bonn/vault", "", "token-sbagliato", onConfigured = {}) { saved = true }
        settle()

        assertEquals("failure:GitHubException", vm.settingsState.value.error)
        assertFalse(saved)
        assertNull(settings.config)
        assertFalse(vm.settingsState.value.checking)
    }

    @Test
    fun saveSettings_validRepoAndToken_isSavedAndStartsSync() {
        val settings = SvSettings()
        val library = newLibrary(settings)
        val vm = newForm(settings)
        settle()
        var saved = false

        vm.saveSettings("https://github.com/bonn/vault", "", FakeGitHub.TOKEN, onConfigured = library::onConfigured) { saved = true }
        settle()

        assertNull(vm.settingsState.value.error)
        assertTrue(saved)
        assertEquals(savedConfig, settings.config)
        assertTrue(vm.settingsState.value.hasToken)
        assertTrue(library.state.value.configured)
        assertEquals(listOf("Disco"), library.state.value.library.entries.map { it.name })
    }

    @Test
    fun saveSettings_emptyTokenWithSavedToken_keepsTheSavedOne() {
        val settings = SvSettings(savedConfig)
        val vm = newForm(settings)
        settle()
        var saved = false

        vm.saveSettings("bonn/vault", "altro.json", "", onConfigured = {}) { saved = true }
        settle()

        assertNull(vm.settingsState.value.error)
        assertTrue(saved)
        assertEquals(savedConfig.copy(path = "altro.json"), settings.config)
    }

    // --- C3/C4: errore legato al campo e cancellato alla correzione ---

    @Test
    fun invalidRepo_isAttachedToTheRepoField() {
        val vm = newForm(SvSettings())
        settle()
        vm.saveSettings("non è un repository", "", FakeGitHub.TOKEN, onConfigured = {}) {}
        settle()
        assertEquals(SettingsField.REPO, vm.settingsState.value.errorField)
    }

    @Test
    fun tokenRejectedByGitHub_isAttachedToTheTokenField() {
        val vm = newForm(SvSettings())
        settle()
        vm.saveSettings("bonn/vault", "", "token-sbagliato", onConfigured = {}) {}
        settle()
        assertEquals(SettingsField.TOKEN, vm.settingsState.value.errorField)
        assertEquals("failure:GitHubException", vm.settingsState.value.error)
    }

    @Test
    fun missingToken_isAttachedToTheTokenField() {
        val vm = newForm(SvSettings())
        settle()
        vm.saveSettings("bonn/vault", "", " ", onConfigured = {}) {}
        settle()
        assertEquals(SettingsField.TOKEN, vm.settingsState.value.errorField)
    }

    @Test
    fun clearSettingsError_removesMessageAndField() {
        val vm = newForm(SvSettings())
        settle()
        vm.saveSettings("non è un repository", "", FakeGitHub.TOKEN, onConfigured = {}) {}
        settle()

        vm.clearSettingsError()

        assertNull(vm.settingsState.value.error)
        assertNull(vm.settingsState.value.errorField)
    }
}
