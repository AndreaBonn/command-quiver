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

    /**
     * Equivalente di `str.casefold` del desktop (UNICODE_LOWER): il maiuscolo scioglie "ß" in "SS" e "ſ" in "S",
     * poi ogni punto di codice si abbassa da solo, perché `lowercase` sulla stringa intera rende "Σ" finale come "ς".
     * Due maiuscole restano a parte perché il maiuscolo non le cambia: "ẞ" vale "ss", "İ" vale "i" più U+0307.
     */
    fun foldCase(text: String): String {
        val folded = StringBuilder()
        text.uppercase(Locale.ROOT).codePoints().forEach {
            when (it) {
                CAPITAL_SHARP_S -> folded.append("ss")
                DOTTED_CAPITAL_I -> folded.append("i\u0307")
                else -> folded.appendCodePoint(Character.toLowerCase(it))
            }
        }
        return folded.toString()
    }

    private const val CAPITAL_SHARP_S = 0x1E9E
    private const val DOTTED_CAPITAL_I = 0x0130
}
