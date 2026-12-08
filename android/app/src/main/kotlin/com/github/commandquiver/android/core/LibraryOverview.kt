package com.github.commandquiver.android.core

import java.time.Duration
import java.time.Instant

/** Quanto tempo fa, già diviso nella scala che la UI mostra a parole. */
sealed interface Age {
    data object JustNow : Age
    data class Minutes(val count: Int) : Age
    data class Hours(val count: Int) : Age
    data class Days(val count: Int) : Age
}

/** Funzioni pure che organizzano la libreria per la schermata: conteggi, tag, ordine, anteprime. */
object LibraryOverview {

    private const val MINUTES_PER_HOUR = 60
    private const val HOURS_PER_DAY = 24

    /** Voci per sezione; una voce con sezione sconosciuta conta nella predefinita, come la mette il PC. */
    fun sectionCounts(library: Library): Map<String, Int> {
        val defaultUuid = library.sections.firstOrNull { it.isDefault }?.uuid
        val known = library.sections.map { it.uuid }.toSet()
        val bySection = library.entries.groupingBy { if (it.sectionUuid in known) it.sectionUuid else defaultUuid }.eachCount()
        return library.sections.associate { it.uuid to (bySection[it.uuid] ?: 0) }
    }

    /** Sezioni nell'ordine del PC, con quelle vuote in fondo: il filtro utile è il primo che si vede. */
    fun orderedSections(library: Library): List<Section> {
        val counts = sectionCounts(library)
        val sorted = library.sections.sortedBy { it.position }
        return sorted.filter { (counts[it.uuid] ?: 0) > 0 } + sorted.filter { (counts[it.uuid] ?: 0) == 0 }
    }

    /** Tag usati nella libreria, una volta sola (maiuscole ignorate, vince la prima grafia), in ordine alfabetico. */
    fun knownTags(library: Library): List<String> {
        val seen = linkedMapOf<String, String>()
        library.entries.flatMap { Presentation.splitTags(it.tags) }.forEach { seen.putIfAbsent(it.lowercase(), it) }
        return seen.values.sortedBy { it.lowercase() }
    }

    /** La voce appena creata in cima, il resto nell'ordine ricevuto. */
    fun pinnedFirst(entries: List<Entry>, pinned: String?): List<Entry> {
        val index = entries.indexOfFirst { it.uuid == pinned }
        if (index <= 0) return entries
        return listOf(entries[index]) + entries.filterIndexed { i, _ -> i != index }
    }

    /** Vero quando il nome è il contenuto stesso: mostrarli entrambi ripete la stessa riga. */
    fun contentRepeatsName(entry: Entry): Boolean = entry.content.trim() == entry.name.trim()

    /** Contenuto senza le righe vuote finali, che aperto lascerebbero uno spazio bianco nella card. */
    fun trimmedContent(content: String): String = content.trimEnd()

    fun ageOf(then: Instant, now: Instant): Age {
        val minutes = Duration.between(then, now).toMinutes()
        return when {
            minutes < 1 -> Age.JustNow
            minutes < MINUTES_PER_HOUR -> Age.Minutes(minutes.toInt())
            minutes < MINUTES_PER_HOUR * HOURS_PER_DAY -> Age.Hours((minutes / MINUTES_PER_HOUR).toInt())
            else -> Age.Days((minutes / (MINUTES_PER_HOUR * HOURS_PER_DAY)).toInt())
        }
    }
}
