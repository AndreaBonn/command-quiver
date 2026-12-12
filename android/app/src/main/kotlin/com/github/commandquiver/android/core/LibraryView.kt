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
        return when (request.selection) {
            LibrarySelection.Favorites -> EntryGroups(favorites = found.filter { it.uuid in favorites }, others = emptyList(), headed = false)
            else -> EntryGroups(favorites = emptyList(), others = found, headed = false)
        }
    }
}
