package com.github.commandquiver.android.ui

import com.github.commandquiver.android.R
import com.github.commandquiver.android.core.ImportErrorKind
import com.github.commandquiver.android.core.InvalidExportException
import com.github.commandquiver.android.core.LibraryIo
import com.github.commandquiver.android.sync.VaultRepository
import java.io.IOException

/** Esito di un import o di un export: il messaggio per l'utente e se la libreria è cambiata. */
data class TransferResult(val message: String, val changedLibrary: Boolean)

/**
 * Import ed export della libreria da file. Le funzioni sono bloccanti: il chiamante le esegue su IO.
 * [import] legge dal flusso `read`, [export] scrive sul flusso `write`, così i test usano stream finti.
 */
class LibraryTransfer(private val repository: VaultRepository, private val texts: UiTexts) {

    /** Legge il file con [read] e ne aggiunge le voci; con un file illeggibile non scrive niente. */
    fun import(read: () -> String): TransferResult = try {
        val count = repository.importEntries(LibraryIo.parseImport(read()))
        TransferResult(message = texts.plural(R.plurals.import_done, count), changedLibrary = count > 0)
    } catch (error: InvalidExportException) {
        failed(texts.string(importErrorText(error.kind)))
    } catch (error: IOException) {
        failed(texts.string(R.string.import_error_read))
    } catch (error: Exception) {
        failed(texts.failure(error))
    }

    /**
     * Passa a [write] il testo dell'export della libreria; un errore di scrittura è un messaggio, non un crash.
     * Le voci in [excluding] (eliminazione ancora annullabile) restano fuori dal file: per l'utente non esistono più.
     */
    fun export(excluding: Set<String> = emptySet(), write: (String) -> Unit): TransferResult = try {
        val library = repository.library().without(excluding)
        write(LibraryIo.serializeExport(library))
        TransferResult(message = texts.plural(R.plurals.export_done, library.entries.size), changedLibrary = false)
    } catch (error: IOException) {
        failed(texts.string(R.string.export_error))
    } catch (error: Exception) {
        failed(texts.failure(error))
    }

    private fun failed(message: String) = TransferResult(message = message, changedLibrary = false)

    private fun importErrorText(kind: ImportErrorKind): Int = when (kind) {
        ImportErrorKind.INVALID_JSON -> R.string.import_error_invalid_json
        ImportErrorKind.UNKNOWN_FORMAT -> R.string.import_error_unknown_format
        ImportErrorKind.NOT_A_LIST -> R.string.import_error_not_a_list
        ImportErrorKind.NO_VALID_ENTRIES -> R.string.import_error_no_entries
    }
}
