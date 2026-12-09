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

    /**
     * Ordine personale dopo aver spostato [uuid] di un posto (su o giù) nella lista mostrata [visible],
     * o null se è già al bordo o non c'è. Alle voci mostrate senza posizione se ne assegna una, nell'ordine
     * in cui si vedono, dopo tutte le altre: lo scambio parte da ciò che l'utente ha davanti. Restituisce
     * le posizioni complete ([positions] più le novità), pronte da salvare.
     */
    fun moveStep(visible: List<String>, positions: Map<String, Int>, uuid: String, up: Boolean): Map<String, Int>? {
        val index = visible.indexOf(uuid)
        val targetIndex = if (up) index - 1 else index + 1
        if (index < 0 || targetIndex !in visible.indices) return null
        return moveTo(visible = visible, positions = positions, uuid = uuid, targetIndex = targetIndex)
    }

    /**
     * Ordine personale dopo aver portato [uuid] sulla riga [targetIndex] della lista mostrata [visible] (il
     * trascinamento), o null se non si muove o gli indici non tornano. Stesse regole di [moveStep] per le voci
     * senza posizione; restituisce le posizioni complete, pronte da salvare.
     */
    fun moveTo(visible: List<String>, positions: Map<String, Int>, uuid: String, targetIndex: Int): Map<String, Int>? {
        val index = visible.indexOf(uuid)
        if (index < 0 || targetIndex !in visible.indices || targetIndex == index) return null
        var next = (positions.values.maxOrNull() ?: -1) + 1
        val rows = visible.map { it to (positions[it] ?: next++) }
        return positions + rows.toMap() + reorderPositions(rows = rows, movedUuid = uuid, targetUuid = visible[targetIndex])
    }
}
