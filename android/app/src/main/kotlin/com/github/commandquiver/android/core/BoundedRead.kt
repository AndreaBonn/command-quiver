package com.github.commandquiver.android.core

import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream

/**
 * Tetto di un file di import. Un export reale pesa circa mezzo kB a voce (10.000 voci sono ~5 MB):
 * 16 MB lascia margine per contenuti lunghi e ferma un file enorme prima che esaurisca la memoria.
 */
const val MAX_IMPORT_BYTES: Int = 16 * 1024 * 1024

private const val READ_CHUNK_BYTES = 8192

/** Legge il flusso come UTF-8; oltre [maxBytes] smette di leggere e lancia [IOException]. */
fun InputStream.readUtf8Bounded(maxBytes: Int = MAX_IMPORT_BYTES): String {
    val buffer = ByteArray(READ_CHUNK_BYTES)
    val out = ByteArrayOutputStream()
    while (true) {
        val read = read(buffer)
        if (read < 0) break
        if (out.size() + read > maxBytes) throw IOException("file oltre $maxBytes byte")
        out.write(buffer, 0, read)
    }
    return out.toString(Charsets.UTF_8.name())
}
