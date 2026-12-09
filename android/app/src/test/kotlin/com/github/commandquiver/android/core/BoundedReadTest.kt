package com.github.commandquiver.android.core

import java.io.ByteArrayInputStream
import java.io.IOException
import java.io.InputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/** Flusso finito di [size] byte che conta quanti ne sono stati letti. */
private class CountingStream(private val size: Long) : InputStream() {
    var produced = 0L
    override fun read(): Int = if (produced >= size) -1 else { produced++; 'a'.code }

    override fun read(b: ByteArray, off: Int, len: Int): Int {
        if (produced >= size) return -1
        val n = minOf(len.toLong(), size - produced).toInt()
        b.fill('a'.code.toByte(), off, off + n)
        produced += n
        return n
    }
}

class BoundedReadTest {

    @Test
    fun readUtf8Bounded_fileWithinTheLimit_returnsTheTextIncludingAccents() {
        val text = "voce è più lunga ".repeat(1000)
        assertEquals(text, ByteArrayInputStream(text.toByteArray(Charsets.UTF_8)).readUtf8Bounded(maxBytes = 100_000))
    }

    @Test
    fun readUtf8Bounded_fileExactlyAtTheLimit_isAccepted() {
        assertEquals(1000, CountingStream(1000).readUtf8Bounded(maxBytes = 1000).length)
    }

    @Test
    fun readUtf8Bounded_oneByteOverTheLimit_throwsIoException() {
        try {
            CountingStream(1001).readUtf8Bounded(maxBytes = 1000)
            fail("atteso IOException")
        } catch (expected: IOException) {
            // il file supera il tetto
        }
    }

    @Test
    fun readUtf8Bounded_hugeStream_stopsReadingNearTheLimit() {
        val stream = CountingStream(50_000_000)
        try {
            stream.readUtf8Bounded(maxBytes = 1_000_000)
            fail("atteso IOException")
        } catch (expected: IOException) {
            assertTrue("letti ${stream.produced} byte", stream.produced <= 1_000_000 + 8192)
        }
    }

    @Test
    fun maxImportBytes_isFarAboveARealisticExport() {
        // ~500 byte a voce x 10.000 voci
        assertTrue(MAX_IMPORT_BYTES > 3 * 500 * 10_000)
    }
}
