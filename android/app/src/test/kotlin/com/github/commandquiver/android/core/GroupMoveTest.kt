package com.github.commandquiver.android.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
    fun noFavorites_theWholeListIsOneGroup() {
        val plain = listOf("a", "b", "c")

        assertEquals(plain, GroupMove.groupOf(plain, emptySet(), uuid = "b"))
        assertTrue(GroupMove.canMove(plain, emptySet(), uuid = "a", up = false))
        assertEquals(0, GroupMove.clampToGroup(plain, emptySet(), uuid = "c", targetIndex = 0))
    }

    @Test
    fun clampToGroup_beyondTheBoundaryStopsAtTheGroupEdge() {
        assertEquals(2, GroupMove.clampToGroup(visible, favorites, uuid = "o3", targetIndex = 0))
        assertEquals(1, GroupMove.clampToGroup(visible, favorites, uuid = "f1", targetIndex = 4))
    }

    @Test
    fun clampToGroup_insideTheGroupIsUnchanged() {
        assertEquals(3, GroupMove.clampToGroup(visible, favorites, uuid = "o1", targetIndex = 3))
        assertEquals(0, GroupMove.clampToGroup(visible, favorites, uuid = "f2", targetIndex = 0))
    }
}
