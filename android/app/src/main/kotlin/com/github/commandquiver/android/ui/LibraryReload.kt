package com.github.commandquiver.android.ui

import com.github.commandquiver.android.core.LibrarySelection
import com.github.commandquiver.android.R
import com.github.commandquiver.android.core.DemoLibrary
import com.github.commandquiver.android.core.Library

/** Ciò che una lettura del vault restituisce: libreria, voci locali da inviare, collegamento e ultimo sync. */
internal data class Snapshot(val library: Library, val pending: Set<String>, val configured: Boolean, val lastSyncAt: String?)

/** Stato dopo un reload riuscito; [hidden] sono le voci eliminate ma non ancora scritte. */
internal fun LibraryUiState.withSnapshot(snap: Snapshot, hidden: Set<String>): LibraryUiState {
    // Gli esempi restano solo finché non c'è niente di vero da mostrare al loro posto
    val demo = showingDemo && !snap.configured && snap.library.entries.isEmpty()
    val library = if (demo) DemoLibrary.library else snap.library.without(hidden)
    // Una sezione cancellata sul PC non resta come filtro che svuota la lista
    val gone = selection is LibrarySelection.Section && library.sections.none { it.uuid == selection.uuid }
    return copy(
        loaded = true, library = library, pending = snap.pending, configured = snap.configured,
        lastSyncAt = snap.lastSyncAt, loadError = null, selection = if (gone) LibrarySelection.All else selection, showingDemo = demo,
    )
}

/** Avviso solo con un esito da dire: voci inviate, voci arrivate, o la conferma chiesta a mano. */
internal fun LibraryUiState.syncDoneMessage(texts: UiTexts, pushed: Int, local: Set<String>, manual: Boolean): String? {
    val arrived = library.entries.count { it.uuid !in local && it.uuid !in pending }
    return when {
        pushed > 0 -> texts.syncPushed(pushed)
        arrived > 0 -> texts.newFromPc(arrived)
        manual -> texts.string(R.string.sync_up_to_date)
        else -> null
    }
}
