package com.github.commandquiver.android.core

/** Regole pure dei preferiti del telefono: insiemi di uuid salvati solo in locale, mai nel vault. */
object Favorites {

    /** Gli uuid di [favorites] che appartengono a una voce di [library]; gli altri sono voci cancellate altrove. */
    fun present(favorites: Set<String>, library: Library): Set<String> {
        val existing = library.entries.mapTo(HashSet()) { it.uuid }
        return favorites.filterTo(LinkedHashSet()) { it in existing }
    }
}
