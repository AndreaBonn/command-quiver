package com.github.commandquiver.android.ui

import com.github.commandquiver.android.core.Favorites
import com.github.commandquiver.android.core.LibrarySelection

/** Vista con cui aprire la lista e uuid delle voci esistenti per ripulire le stelle; [existing] null = non ripulire. */
internal data class StartChoice(val selection: LibrarySelection, val existing: Set<String>?)

/**
 * Scelta di avvio sullo stato appena caricato. Con un errore di lettura o sugli esempi la libreria non è quella
 * vera: si resta su Tutte e le stelle non si toccano. Una voce eliminata ma ancora annullabile è già fuori da
 * [LibraryUiState.library], e la sua stella non è orfana.
 */
internal fun LibraryUiState.startChoice(favorites: Set<String>): StartChoice {
    if (loadError != null || showingDemo) return StartChoice(selection = LibrarySelection.All, existing = null)
    val existing = library.entries.mapTo(HashSet()) { it.uuid } + setOfNotNull(pendingDeleteUuid)
    val present = Favorites.present(favorites = favorites, library = library)
    return StartChoice(selection = Favorites.startSelection(present), existing = existing)
}
