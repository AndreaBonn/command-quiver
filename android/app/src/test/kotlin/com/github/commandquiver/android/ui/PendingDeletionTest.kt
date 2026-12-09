package com.github.commandquiver.android.ui

import com.github.commandquiver.android.sync.FileStore
import com.github.commandquiver.android.sync.VaultRepository
import java.io.File
import java.nio.file.Files
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test

private class PlainTexts : UiTexts {
    override fun string(id: Int): String = "string:$id"
    override fun syncPushed(count: Int): String = "pushed:$count"
    override fun newFromPc(count: Int): String = "new:$count"
    override fun failure(error: Throwable): String = "failure:${error::class.simpleName}"
}

/**
 * Scope non confinato come `viewModelScope` in produzione (Main.immediate): il corpo di `launch` gira subito
 * fino alla prima sospensione, quindi l'ordine fra scrittura, `committing` e reload è quello reale.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class PendingDeletionTest {

    private val dir: File = Files.createTempDirectory("cq-pending").toFile()
    private val scope = TestScope(UnconfinedTestDispatcher())
    private val reloadDone = CompletableDeferred<Unit>()

    private val vault = """
        {"format_version": 1, "last_modified": "",
         "sections": [{"uuid": "s-1", "name": "Generale", "icon": "folder", "position": 1, "is_default": 1,
                       "updated_at": "2026-12-01 09:00:00"}],
         "entries": [{"uuid": "a", "name": "Alfa", "content": "echo a", "type": "shell", "tags": "",
                      "created_at": "2026-12-01 09:00:00", "updated_at": "2026-12-01 09:00:00", "section_uuid": "s-1"}],
         "tombstones": []}
    """.trimIndent()

    @After
    fun tearDown() {
        dir.deleteRecursively()
    }

    private fun pendingDeletion(state: MutableStateFlow<LibraryUiState>): PendingDeletion {
        val store = FileStore(dir).also { it.writeWorking(vault) }
        val repository = VaultRepository(store = store, connect = { null }, target = { null })
        return PendingDeletion(
            scope = scope, state = state, repository = repository, texts = PlainTexts(),
            reload = {}, reloadAndSync = { reloadDone.await() },
        )
    }

    // Walk M6: request_A -> sync_reload -> timer -> publish. Un reload che aveva letto il file prima della
    // scrittura pubblicava dopo che `committing` era già vuoto, e la voce eliminata tornava in lista
    @Test
    fun flush_keepsTheEntryHiddenUntilTheReloadAfterTheWriteHasPublished() {
        val state = MutableStateFlow(LibraryUiState())
        val deletion = pendingDeletion(state)
        deletion.request("a")

        deletion.flush()

        assertEquals(setOf("a"), deletion.hidden(state.value))
    }

    @Test
    fun flush_whenTheWriteFails_showsTheEntryAgainWithTheSameReload() {
        val state = MutableStateFlow(LibraryUiState())
        val deletion = pendingDeletion(state)
        deletion.request("sconosciuta")

        deletion.flush()

        assertEquals(emptySet<String>(), deletion.hidden(state.value))
        assertEquals(true, state.value.message?.startsWith("failure:"))
    }

    @Test
    fun flush_stopsHidingTheEntryOnceThatReloadIsDone() {
        val state = MutableStateFlow(LibraryUiState())
        val deletion = pendingDeletion(state)
        deletion.request("a")
        deletion.flush()

        reloadDone.complete(Unit)

        assertEquals(emptySet<String>(), deletion.hidden(state.value))
    }
}
