package com.github.commandquiver.android.core

import java.util.Locale

/** Motivo per cui un'operazione sulle sezioni è rifiutata; la UI lo traduce (it/en). */
sealed class SectionError {
    /** Nome vuoto dopo il trim. */
    data object Empty : SectionError()

    /** Esiste già una sezione con lo stesso nome, senza distinguere maiuscole. */
    data class Duplicate(val name: String) : SectionError()

    /** La sezione predefinita raccoglie le voci orfane e non si elimina. */
    data object DefaultNotDeletable : SectionError()
}

/** Regole di creazione, rinomina ed eliminazione delle sezioni, come sul desktop. */
object SectionRules {

    /**
     * Valida [name] contro le sezioni esistenti. [excludingUuid] è la sezione che si sta rinominando:
     * può mantenere il proprio nome (anche cambiando le maiuscole).
     *
     * @return null se il nome è accettabile
     */
    fun validateName(name: String, sections: List<Section>, excludingUuid: String?): SectionError? {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return SectionError.Empty
        val key = foldCase(trimmed)
        val clash = sections.any { it.uuid != excludingUuid && foldCase(it.name.trim()) == key }
        return if (clash) SectionError.Duplicate(name = trimmed) else null
    }

    fun validateDelete(section: Section): SectionError? =
        if (section.isDefault) SectionError.DefaultNotDeletable else null

    /** Posizione di una sezione nuova: dopo la più alta esistente. */
    fun nextPosition(sections: List<Section>): Int = (sections.maxOfOrNull { it.position } ?: -1) + 1

    // Stesso confronto di UNICODE_LOWER del desktop
    private fun foldCase(text: String): String = text.lowercase(Locale.ROOT)
}
