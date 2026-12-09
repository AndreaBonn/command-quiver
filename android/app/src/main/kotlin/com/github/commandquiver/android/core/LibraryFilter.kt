package com.github.commandquiver.android.core

/** Ricerca e filtro per sezione della lista, come la barra di ricerca del desktop. */
object LibraryFilter {

    /**
     * Voci che contengono [query] in nome, contenuto o tag, nella sezione [sectionUuid] (null = tutte),
     * ordinate per nome. Una query «#tag» cerca solo quel tag, esatto: è quella che scrive il tocco su un tag. Una voce con sezione sconosciuta sta nella predefinita, come la mette il PC.
     */
    fun apply(
        library: Library,
        query: String,
        sectionUuid: String?,
        sort: SortMode = SortMode.NAME_ASC,
        positions: Map<String, Int> = emptyMap(),
    ): List<Entry> {
        val needle = query.trim().lowercase()
        val found = library.entries
            .filter { sectionUuid == null || effectiveSection(library, it.sectionUuid) == sectionUuid }
            .filter { needle.isEmpty() || matches(entry = it, needle = needle) }
        return LocalOrder.sort(entries = found, mode = sort, positions = positions)
    }

    fun sectionName(library: Library, sectionUuid: String): String =
        library.sections.firstOrNull { it.uuid == effectiveSection(library, sectionUuid) }?.name.orEmpty()

    private fun effectiveSection(library: Library, sectionUuid: String): String? =
        if (library.sections.any { it.uuid == sectionUuid }) sectionUuid
        else library.sections.firstOrNull { it.isDefault }?.uuid

    private fun matches(entry: Entry, needle: String): Boolean {
        // «#tag» trova il tag esatto, ma anche il testo che inizia con # (#!/bin/bash, #include)
        val tag = needle.removePrefix(TAG_PREFIX).takeIf { needle.startsWith(TAG_PREFIX) && it.isNotEmpty() }
        if (tag != null && Presentation.splitTags(entry.tags).any { it.lowercase() == tag }) return true
        return listOf(entry.name, entry.content, entry.tags).any { it.lowercase().contains(needle) }
    }

    /** Prefisso della ricerca per tag, scritto dal tocco su un tag e letto da [apply]. */
    const val TAG_PREFIX = "#"
}
