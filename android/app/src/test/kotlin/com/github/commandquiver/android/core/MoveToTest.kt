package com.github.commandquiver.android.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Trascinamento: una voce porta direttamente sulla riga di arrivo, non di un posto solo. */
class MoveToTest {

    private fun to(visible: List<String>, positions: Map<String, Int>, uuid: String, target: Int) =
        Reordering.moveTo(visible = visible, positions = positions, uuid = uuid, targetIndex = target)

    @Test
    fun thirdToTop_shiftsTheOthersDown() {
        val result = to(listOf("a", "b", "c"), mapOf("a" to 0, "b" to 1, "c" to 2), uuid = "c", target = 0)
        assertEquals(mapOf("c" to 0, "a" to 1, "b" to 2), result)
    }

    @Test
    fun firstToBottom_shiftsTheOthersUp() {
        val result = to(listOf("a", "b", "c"), mapOf("a" to 0, "b" to 1, "c" to 2), uuid = "a", target = 2)
        assertEquals(mapOf("b" to 0, "c" to 1, "a" to 2), result)
    }

    @Test
    fun sameRowOrBadIndexOrUnknownUuid_isNull() {
        val positions = mapOf("a" to 0, "b" to 1)
        assertNull(to(listOf("a", "b"), positions, uuid = "a", target = 0))
        assertNull(to(listOf("a", "b"), positions, uuid = "a", target = 5))
        assertNull(to(listOf("a", "b"), positions, uuid = "x", target = 1))
    }

    @Test
    fun withoutSavedOrder_materializesVisibleOrderThenMoves() {
        val result = to(listOf("a", "b", "c"), emptyMap(), uuid = "c", target = 0)!!
        assertEquals(listOf("c", "a", "b"), result.entries.sortedBy { it.value }.map { it.key })
    }
}
