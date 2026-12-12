package com.github.commandquiver.android.core

/** Cosa chiede la lista: testo cercato, vista scelta e ordinamento (con le posizioni dell'ordine personale). */
data class ListRequest(
    val query: String,
    val selection: LibrarySelection,
    val sort: SortMode = SortMode.NAME_ASC,
    val positions: Map<String, Int> = emptyMap(),
)

/** Voci da mostrare in due gruppi, prima i preferiti; [headed] = ogni gruppo ha la sua intestazione. */
data class EntryGroups(val favorites: List<Entry>, val others: List<Entry>, val headed: Boolean) {
    val all: List<Entry> get() = favorites + others
}

/** Voci della lista divise fra preferiti e altre, sopra [LibraryFilter.apply], che resta la regola di ricerca. */
object LibraryView {

    fun groups(library: Library, request: ListRequest, favorites: Set<String>): EntryGroups {
        val found = LibraryFilter.apply(
            library = library, query = request.query, sectionUuid = request.selection.sectionUuid,
            sort = request.sort, positions = request.positions,
        )
        // partition conserva l'ordine: ogni gruppo resta ordinato come ha deciso LibraryFilter
        val (starred, rest) = found.partition { it.uuid in favorites }
        val searching = request.query.isNotBlank()
        return when {
            // Cercando dai Preferiti si cerca ovunque: prima i preferiti che combaciano, poi tutte le altre voci
            request.selection == LibrarySelection.Favorites && searching -> EntryGroups(favorites = starred, others = rest, headed = true)
            request.selection == LibrarySelection.Favorites -> EntryGroups(favorites = starred, others = emptyList(), headed = false)
            else -> EntryGroups(favorites = starred, others = rest, headed = false)
        }
    }

    /** Righe a schermo: la voce appena creata ([pinned]) sale in cima al suo gruppo, mai sopra i preferiti. */
    fun visible(groups: EntryGroups, pinned: String?): List<Entry> =
        LibraryOverview.pinnedFirst(groups.favorites, pinned) + LibraryOverview.pinnedFirst(groups.others, pinned)
}
