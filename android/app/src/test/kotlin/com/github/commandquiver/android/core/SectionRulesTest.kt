package com.github.commandquiver.android.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SectionRulesTest {

    private val general = Section(uuid = "s0", name = "Generale", position = 0, isDefault = true)
    private val git = Section(uuid = "s1", name = "git", position = 1, isDefault = false)
    private val sections = listOf(general, git)

    @Test
    fun validateName_blankAfterTrim_isEmpty() {
        assertEquals(SectionError.Empty, SectionRules.validateName(name = "   ", sections = sections, excludingUuid = null))
        assertEquals(SectionError.Empty, SectionRules.validateName(name = "", sections = sections, excludingUuid = null))
    }

    @Test
    fun validateName_sameNameDifferentCase_isDuplicate() {
        assertEquals(
            SectionError.Duplicate(name = "Git"),
            SectionRules.validateName(name = "Git", sections = sections, excludingUuid = null),
        )
    }

    @Test
    fun validateName_duplicateIgnoresSurroundingSpaces() {
        assertEquals(
            SectionError.Duplicate(name = "git"),
            SectionRules.validateName(name = "  git ", sections = sections, excludingUuid = null),
        )
    }

    @Test
    fun validateName_nonAsciiCaseInsensitive_isDuplicate() {
        val withAccent = sections + Section(uuid = "s2", name = "Città", position = 2, isDefault = false)
        assertEquals(
            SectionError.Duplicate(name = "CITTÀ"),
            SectionRules.validateName(name = "CITTÀ", sections = withAccent, excludingUuid = null),
        )
    }

    @Test
    fun validateName_renameToItself_isAllowed() {
        assertNull(SectionRules.validateName(name = "GIT", sections = sections, excludingUuid = "s1"))
    }

    @Test
    fun validateName_renameToAnotherExisting_isDuplicate() {
        assertEquals(
            SectionError.Duplicate(name = "generale"),
            SectionRules.validateName(name = "generale", sections = sections, excludingUuid = "s1"),
        )
    }

    @Test
    fun validateName_newUniqueName_isAccepted() {
        assertNull(SectionRules.validateName(name = "Docker", sections = sections, excludingUuid = null))
    }

    @Test
    fun validateDelete_defaultSection_isRejected() {
        assertEquals(SectionError.DefaultNotDeletable, SectionRules.validateDelete(section = general))
    }

    @Test
    fun validateDelete_regularSection_isAllowed() {
        assertNull(SectionRules.validateDelete(section = git))
    }

    @Test
    fun nextPosition_isMaxPlusOne_notCount() {
        val gap = listOf(general, git.copy(position = 7))
        assertEquals(8, SectionRules.nextPosition(sections = gap))
    }

    @Test
    fun nextPosition_noSections_isZero() {
        assertEquals(0, SectionRules.nextPosition(sections = emptyList()))
    }
}
