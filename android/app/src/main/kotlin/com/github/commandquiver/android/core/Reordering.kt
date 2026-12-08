package com.github.commandquiver.android.core

/** Riordino personale delle voci, port di `command_quiver/core/ordering.py` con gli uuid al posto degli id. */
object Reordering {

    /**
     * Nuove posizioni dopo aver spostato [movedUuid] sulla riga [targetUuid]: la voce spostata prende il
     * posto della destinazione, le altre scorrono. Si riusano i valori di posizione delle righe visibili,
     * così in una sezione filtrata l'ordine rispetto alle voci non mostrate non cambia.
     *
     * [rows] sono le coppie (uuid, posizione) nell'ordine mostrato. Restituisce solo le voci la cui
     * posizione cambia (uuid -> nuova posizione).
     */
    fun reorderPositions(rows: List<Pair<String, Int>>, movedUuid: String, targetUuid: String): Map<String, Int> {
        val order = rows.map { it.first }
        if (movedUuid == targetUuid || movedUuid !in order || targetUuid !in order) return emptyMap()

        val reordered = order.filter { it != movedUuid }.toMutableList()
        reordered.add(order.indexOf(targetUuid), movedUuid)

        var slots = rows.map { it.second }.sorted()
        if (slots.toSet().size < slots.size) {
            // Posizioni duplicate: lo scambio non si vedrebbe, si rendono consecutive
            val first = slots.first()
            slots = List(slots.size) { first + it }
        }

        val current = rows.toMap()
        return reordered.zip(slots).filter { (uuid, position) -> current.getValue(uuid) != position }.toMap()
    }
}
