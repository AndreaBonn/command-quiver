package com.github.commandquiver.android.ui

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EditorSessionTest {

    @Test
    fun savedWithTheSameEditorStillOpen_closesIt() {
        assertTrue(closesEditorAfterSave(EditorSave.SAVED, savedSession = 3, openSession = 3))
    }

    // Review D1: Salva, Indietro subito, nuova voce aperta prima della fine della scrittura
    @Test
    fun savedAfterTheUserOpenedAnotherEditor_leavesTheNewEditorOpen() {
        assertFalse(closesEditorAfterSave(EditorSave.SAVED, savedSession = 3, openSession = 4))
    }

    @Test
    fun savedWithNoEditorOpen_closesNothing() {
        assertFalse(closesEditorAfterSave(EditorSave.SAVED, savedSession = 3, openSession = null))
    }

    @Test
    fun stillSaving_closesNothing() {
        assertFalse(closesEditorAfterSave(EditorSave.SAVING, savedSession = 3, openSession = 3))
    }
}
