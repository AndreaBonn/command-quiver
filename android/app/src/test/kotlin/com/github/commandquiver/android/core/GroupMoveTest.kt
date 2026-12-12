package com.github.commandquiver.android.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GroupMoveTest {

    // Righe a schermo: i preferiti f1, f2 in testa, poi le altre o1, o2, o3
    private val visible = listOf("f1", "f2", "o1", "o2", "o3")
    private val favorites = setOf("f1", "f2")

    @Test
    fun groupOf_isTheRowsWithTheSameStar() {
        assertEquals(listOf("f1", "f2"), GroupMove.groupOf(visible, favorites, uuid = "f2"))
        assertEquals(listOf("o1", "o2", "o3"), GroupMove.groupOf(visible, favorites, uuid = "o1"))
    }

    @Test
    fun canMove_lastFavoriteCannotGoDown_firstOtherCannotGoUp() {
        assertFalse(GroupMove.canMove(visible, favorites, uuid = "f2", up = false))
        assertFalse(GroupMove.canMove(visible, favorites, uuid = "o1", up = true))
    }

    @Test
    fun canMove_insideTheGroup() {
        assertTrue(GroupMove.canMove(visible, favorites, uuid = "f2", up = true))
        assertTrue(GroupMove.canMove(visible, favorites, uuid = "o1", up = false))
        assertFalse(GroupMove.canMove(visible, favorites, uuid = "f1", up = true))
        assertFalse(GroupMove.canMove(visible, favorites, uuid = "o3", up = false))
    }

    @Test
    fun targetInGroup_acrossTheBoundaryIsNull() {
        assertNull(GroupMove.targetInGroup(visible, favorites, uuid = "o2", targetIndex = 1))
        assertNull(GroupMove.targetInGroup(visible, favorites, uuid = "f1", targetIndex = 2))
    }

    @Test
    fun targetInGroup_insideTheGroupIsTranslated() {
        assertEquals(0, GroupMove.targetInGroup(visible, favorites, uuid = "o3", targetIndex = 2))
        assertEquals(1, GroupMove.targetInGroup(visible, favorites, uuid = "f1", targetIndex = 1))
    }

    @Test
    fun noFavorites_theWholeListIsOneGroup() {
        val plain = listOf("a", "b", "c")

        assertEquals(plain, GroupMove.groupOf(plain, emptySet(), uuid = "b"))
        assertEquals(2, GroupMove.targetInGroup(plain, emptySet(), uuid = "a", targetIndex = 2))
        assertTrue(GroupMove.canMove(plain, emptySet(), uuid = "a", up = false))
    }

    @Test
    fun outOfRangeTarget_isNull() {
        assertNull(GroupMove.targetInGroup(visible, favorites, uuid = "o1", targetIndex = 9))
    }
}
