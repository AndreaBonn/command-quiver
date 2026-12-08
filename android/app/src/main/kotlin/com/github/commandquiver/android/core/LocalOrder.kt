package com.github.commandquiver.android.core

/** Ordinamenti della lista, gli stessi del desktop (A-Z predefinito); l'ordine personale resta locale. */
enum class SortMode {
    NAME_ASC, NAME_DESC, RECENT, OLDEST, PERSONAL;

    companion object {
        /** Il modo salvato con [name]; assente o sconosciuto = A-Z, il predefinito. */
        fun fromName(name: String?): SortMode = entries.firstOrNull { it.name == name } ?: NAME_ASC
    }
}

/** Ordinamento puro delle voci: non muta l'elenco ricevuto. */
object LocalOrder {

    private val byName = compareBy<Entry> { it.name.lowercase() }

    /**
     * [entries] ordinate secondo [mode]. Le date sono quelle di `created_at`, lette con [Timestamps.parse]
     * (una data mancante è la più vecchia); a parità si ordina per nome. In [SortMode.PERSONAL] vengono
     * prima le voci con una posizione in [positions] (uuid -> posizione), poi le altre per nome.
     */
    fun sort(entries: List<Entry>, mode: SortMode, positions: Map<String, Int> = emptyMap()): List<Entry> =
        when (mode) {
            SortMode.NAME_ASC -> entries.sortedWith(byName)
            SortMode.NAME_DESC -> entries.sortedWith(byName.reversed())
            SortMode.RECENT -> entries.sortedWith(compareByDescending<Entry> { Timestamps.parse(it.createdAt) }.then(byName))
            SortMode.OLDEST -> entries.sortedWith(compareBy<Entry> { Timestamps.parse(it.createdAt) }.then(byName))
            SortMode.PERSONAL -> entries.sortedWith(
                compareBy<Entry> { positions[it.uuid] ?: Int.MAX_VALUE }.then(byName),
            )
        }
}
