package com.github.commandquiver.android.core

/** Cosa mostra la lista: tutte le voci, i preferiti del telefono (vista locale, non una sezione) o una sezione. */
sealed interface LibrarySelection {
    data object All : LibrarySelection

    data object Favorites : LibrarySelection

    data class Section(val uuid: String) : LibrarySelection
}

/** L'uuid della sezione scelta; null per Tutte e Preferiti, che non filtrano per sezione. */
val LibrarySelection.sectionUuid: String?
    get() = (this as? LibrarySelection.Section)?.uuid
