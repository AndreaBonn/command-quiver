package com.github.commandquiver.android.settings

import org.junit.Assert.assertEquals
import org.junit.Test

class UiPrefsTest {

    @Test
    fun resolveLanguage_noSavedItalianSystem_isItalian() {
        assertEquals("it", resolveLanguage(saved = null, systemTag = "it-IT"))
    }

    @Test
    fun resolveLanguage_noSavedOtherSystem_isEnglish() {
        assertEquals("en", resolveLanguage(saved = null, systemTag = "de-DE"))
    }

    @Test
    fun resolveLanguage_savedWinsOverSystem() {
        assertEquals("it", resolveLanguage(saved = "it", systemTag = "en-US"))
        assertEquals("en", resolveLanguage(saved = "en", systemTag = "it-IT"))
    }

    @Test
    fun resolveLanguage_bareItalianTag_isItalian() {
        assertEquals("it", resolveLanguage(saved = null, systemTag = "it"))
    }

    @Test
    fun resolveLanguage_emptySystemTag_isEnglish() {
        assertEquals("en", resolveLanguage(saved = null, systemTag = ""))
    }

    @Test
    fun resolveLanguage_unknownSavedValue_fallsBackToSystem() {
        assertEquals("it", resolveLanguage(saved = "fr", systemTag = "it-IT"))
        assertEquals("en", resolveLanguage(saved = "fr", systemTag = "de-DE"))
    }
}
