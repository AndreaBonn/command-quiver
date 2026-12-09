package com.github.commandquiver.android.core

import org.junit.Assert.assertEquals
import org.junit.Assert.fail
import org.junit.Test

/** `JSONTokener` di org.json accetta una parola nuda come stringa; `json.loads` del PC no. */
class LibraryIoBareWordTest {

    private fun kindOf(text: String): ImportErrorKind =
        try {
            LibraryIo.parseImport(text)
            fail("atteso un errore per: $text")
            error("non raggiungibile")
        } catch (error: InvalidExportException) {
            error.kind
        }

    @Test
    fun parseImport_bareWord_isInvalidJson() {
        assertEquals(ImportErrorKind.INVALID_JSON, kindOf("questo non è json"))
        assertEquals(ImportErrorKind.INVALID_JSON, kindOf("1.5.2"))
    }

    @Test
    fun parseImport_quotedString_isValidJsonButNotAList() {
        assertEquals(ImportErrorKind.NOT_A_LIST, kindOf("\"testo\""))
        assertEquals(ImportErrorKind.NOT_A_LIST, kindOf("5"))
    }
}
