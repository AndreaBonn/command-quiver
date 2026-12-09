package com.github.commandquiver.android.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Spostamento di una posizione alla volta (alternativa al trascinamento) sopra `reorderPositions`. */
class MoveStepTest {

    private fun step(visible: List<String>, positions: Map<String, Int>, uuid: String, up: Boolean) =
        Reordering.moveStep(visible = visible, positions = positions, uuid = uuid, up = up)

    @Test
    fun moveDown_swapsWithNext() {
        val result = step(listOf("a", "b", "c"), mapOf("a" to 0, "b" to 1, "c" to 2), uuid = "a", up = false)
        assertEquals(mapOf("b" to 0, "a" to 1, "c" to 2), result)
    }

    @Test
    fun moveUp_swapsWithPrevious() {
        val result = step(listOf("a", "b", "c"), mapOf("a" to 0, "b" to 1, "c" to 2), uuid = "c", up = true)
        assertEquals(mapOf("a" to 0, "c" to 1, "b" to 2), result)
    }

    @Test
    fun firstCannotMoveUp_lastCannotMoveDown() {
        val positions = mapOf("a" to 0, "b" to 1)
        assertNull(step(listOf("a", "b"), positions, uuid = "a", up = true))
        assertNull(step(listOf("a", "b"), positions, uuid = "b", up = false))
    }

    @Test
    fun unknownUuid_isNull() {
        assertNull(step(listOf("a", "b"), emptyMap(), uuid = "x", up = true))
    }

    @Test
    fun withoutSavedOrder_materializesVisibleOrderThenSwaps() {
        // Nessuna posizione salvata: la lista mostrata (per nome) diventa l'ordine personale, poi si scambia
        val result = step(listOf("a", "b", "c"), emptyMap(), uuid = "a", up = false)!!
        val order = LocalOrder.sort(
            entries = listOf("a", "b", "c").map { Entry(uuid = it, name = it, content = "", type = EntryType.PROMPT, tags = "", sectionUuid = "s", createdAt = "", updatedAt = "") },
            mode = SortMode.PERSONAL,
            positions = result,
        )
        assertEquals(listOf("b", "a", "c"), order.map { it.uuid })
    }

    @Test
    fun hiddenEntriesKeepTheirPositions() {
        // Sezione filtrata: "h" non è visibile e non deve cambiare posto rispetto alle altre
        val positions = mapOf("a" to 0, "h" to 1, "b" to 2)
        val result = step(listOf("a", "b"), positions, uuid = "b", up = true)!!
        assertEquals(mapOf("b" to 0, "h" to 1, "a" to 2), result)
    }

    @Test
    fun newUnpositionedEntryAfterPositioned_movesUpPastThem() {
        val result = step(listOf("a", "n"), mapOf("a" to 0), uuid = "n", up = true)!!
        assertEquals(listOf("n", "a"), result.entries.sortedBy { it.value }.map { it.key })
    }
}
