package com.github.commandquiver.android.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PresentationTest {

    @Test
    fun nameFromContent_firstNonBlankLineTrimmed() {
        assertEquals("git status", Presentation.nameFromContent("\n   \n  git status  \nls"))
    }

    @Test
    fun nameFromContent_blankContentGivesEmpty() {
        assertEquals("", Presentation.nameFromContent("  \n "))
    }

    @Test
    fun nameFromContent_truncatesWithEllipsis() {
        val name = Presentation.nameFromContent("a".repeat(150))
        assertEquals(100, name.length)
        assertEquals('…', name.last())
    }

    @Test
    fun nameFromContent_truncatesOnlyBeyondOneHundredCharacters() {
        assertEquals("a".repeat(100), Presentation.nameFromContent("a".repeat(100)))
        assertEquals("a".repeat(99) + "…", Presentation.nameFromContent("a".repeat(101)))
    }

    @Test
    fun preview_truncatesOnlyBeyondNinetyCharacters() {
        assertEquals("a".repeat(90), Presentation.preview("a".repeat(90)))
        assertEquals("a".repeat(89) + "…", Presentation.preview("a".repeat(91)))
    }

    @Test
    fun parseRepoRef_rejectsIncompleteGithubAndOwnerWithDot() {
        assertEquals("bonn" to "repo", Presentation.parseRepoRef("bonn/repo"))
        assertNull(Presentation.parseRepoRef("github.com/bonn"))
        assertNull(Presentation.parseRepoRef("a.b/repo"))
    }

    @Test
    fun nameFromContent_countsEmojiAsOneCharacterLikePython() {
        val name = Presentation.nameFromContent("😀".repeat(150))
        assertEquals(100, name.codePointCount(0, name.length))
        assertEquals("😀".repeat(99) + "…", name)
    }

    @Test
    fun preview_joinsLinesWithBreakMark() {
        assertEquals("uno ↵ due", Presentation.preview(" uno \n\n due "))
    }

    @Test
    fun splitTags_dropsBlanksAndCaseInsensitiveDuplicates() {
        assertEquals(listOf("Git", "rete"), Presentation.splitTags(" Git, ,git, rete ,"))
    }

    @Test
    fun joinTags_usesPcFormat() {
        assertEquals("a, b", Presentation.joinTags(listOf("a", "b")))
    }

    @Test
    fun parseRepoRef_acceptsShortFormHttpsAndSsh() {
        assertEquals("bonn" to "vault", Presentation.parseRepoRef(" bonn/vault "))
        assertEquals("bonn" to "vault", Presentation.parseRepoRef("https://github.com/bonn/vault.git"))
        assertEquals("bonn" to "vault", Presentation.parseRepoRef("git@github.com:bonn/vault.git"))
        assertEquals("bonn" to "vault", Presentation.parseRepoRef("github.com/bonn/vault/tree/main"))
    }

    @Test
    fun parseRepoRef_rejectsIncompleteInput() {
        assertNull(Presentation.parseRepoRef("bonn"))
        assertNull(Presentation.parseRepoRef("https://github.com/bonn"))
        assertNull(Presentation.parseRepoRef(""))
    }
}
