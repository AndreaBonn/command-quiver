package com.github.commandquiver.android.core

/** Ricerca e filtro per sezione della lista, come la barra di ricerca del desktop. */
object LibraryFilter {

    /**
     * Voci che contengono [query] in nome, contenuto o tag, nella sezione [sectionUuid] (null = tutte),
     * ordinate per nome. Una voce con sezione sconosciuta sta nella predefinita, come la mette il PC.
     */
    fun apply(library: Library, query: String, sectionUuid: String?): List<Entry> {
        val needle = query.trim().lowercase()
        return library.entries
            .filter { sectionUuid == null || effectiveSection(library, it.sectionUuid) == sectionUuid }
            .filter { needle.isEmpty() || matches(entry = it, needle = needle) }
            .sortedBy { it.name.lowercase() }
    }

    fun sectionName(library: Library, sectionUuid: String): String =
        library.sections.firstOrNull { it.uuid == effectiveSection(library, sectionUuid) }?.name.orEmpty()

    private fun effectiveSection(library: Library, sectionUuid: String): String? =
        if (library.sections.any { it.uuid == sectionUuid }) sectionUuid
        else library.sections.firstOrNull { it.isDefault }?.uuid

    private fun matches(entry: Entry, needle: String): Boolean =
        listOf(entry.name, entry.content, entry.tags).any { it.lowercase().contains(needle) }
}
