package com.github.commandquiver.android.core

import com.github.commandquiver.android.sync.FileStore
import java.io.File
import java.nio.file.Files
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Port dei test di `tests/core/test_ordering.py`, con uuid al posto degli id. */
class ReorderingTest {

    private val rows = listOf("a" to 0, "b" to 1, "c" to 2, "d" to 3)

    private fun move(list: List<Pair<String, Int>>, moved: String, target: String) =
        Reordering.reorderPositions(rows = list, movedUuid = moved, targetUuid = target)

    @Test
    fun moveDown_takesTargetPlace() {
        assertEquals(mapOf("b" to 0, "c" to 1, "a" to 2), move(rows, "a", "c"))
    }

    @Test
    fun moveUp_takesTargetPlace() {
        assertEquals(mapOf("d" to 1, "b" to 2, "c" to 3), move(rows, "d", "b"))
    }

    @Test
    fun dropOnItself_changesNothing() {
        assertEquals(emptyMap<String, Int>(), move(rows, "b", "b"))
    }

    @Test
    fun unknownUuids_changeNothing() {
        assertEquals(emptyMap<String, Int>(), move(rows, "zz", "b"))
        assertEquals(emptyMap<String, Int>(), move(rows, "b", "zz"))
    }

    @Test
    fun keepsExistingPositionValuesOfTheVisibleRows() {
        val filtered = listOf("x" to 5, "y" to 9, "z" to 12)
        assertEquals(mapOf("z" to 5, "x" to 9, "y" to 12), move(filtered, "z", "x"))
    }

    @Test
    fun duplicatePositions_areSpreadSoTheMoveSticks() {
        val dup = listOf("a" to 0, "b" to 0, "c" to 0)
        val final = dup.toMap() + move(dup, "c", "a")
        assertEquals(listOf("c", "a", "b"), final.entries.sortedBy { it.value }.map { it.key })
    }

    @Test
    fun duplicatePositions_becomeConsecutiveFromTheLowest() {
        val dup = listOf("a" to 5, "b" to 5, "c" to 5)
        assertEquals(mapOf("a" to 6, "b" to 7), move(dup, "c", "a"))
    }

    // --- FileStore: order.json fuori dal vault (I7) ---

    private val dir = Files.createTempDirectory("cq-order").toFile()
    private val store = FileStore(dir)

    @After
    fun tearDown() { dir.deleteRecursively() }

    @Test
    fun order_roundTripWithAtomicWrite() {
        assertEquals(emptyMap<String, Int>(), store.readOrder())
        store.writeOrder(mapOf("a" to 2, "b" to 0))
        assertEquals(mapOf("a" to 2, "b" to 0), store.readOrder())
        assertEquals(listOf("order.json"), dir.list()!!.sorted())
        assertFalse(File(dir, "order.json.tmp").exists())
    }

    @Test
    fun order_corruptFileReadsAsEmpty() {
        File(dir, "order.json").writeText("{non json")
        assertEquals(emptyMap<String, Int>(), store.readOrder())
    }

    @Test
    fun reorder_leavesWorkingByteIdenticalAndNothingChanged() {
        val working = VaultCodec.mergePending(remoteJson = null, pending = emptyList(), now = "2026-12-09T10:00:00.000000+00:00")
        store.writeVault(working)
        store.writeWorking(working)
        val before = File(dir, "working.json").readBytes()

        store.writeOrder(Reordering.reorderPositions(rows = rows, movedUuid = "a", targetUuid = "c"))

        assertArrayEquals(before, File(dir, "working.json").readBytes())
        val changed = VaultEdits.changedUuids(
            base = VaultCodec.parseVault(store.readVault()!!),
            working = VaultCodec.parseVault(store.readWorking()),
        )
        assertTrue(changed.isEmpty())
    }
}
